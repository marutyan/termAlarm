package com.marutyan.termalarm.timer

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.Vibrator
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.marutyan.termalarm.alarm.AlarmVibration
import com.marutyan.termalarm.alarm.SoundFadeIn
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.data.TimerRepository
import com.marutyan.termalarm.domain.AppSettings
import com.marutyan.termalarm.domain.TimerRunState
import com.marutyan.termalarm.domain.TimerState
import com.marutyan.termalarm.domain.hasTickingTimer
import com.marutyan.termalarm.domain.millisUntilNextTimerEvent
import com.marutyan.termalarm.domain.remainingMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * タイマーの数字が進んでいる間だけ生きるフォアグラウンドサービス。
 *
 * 役目は2つある。
 *
 * 1つ目は、秒が変わるたびに通知を出し直すこと。残り時間を端末に数えさせていたときは、
 * 丸め方も秒が切り替わる位置も端末任せになり、画面の数字と1秒ずれて見えていた。
 * いまは画面と同じ計算で文字を作って書き込むため、誰かが出し直さないと数字が止まる。
 * これで画面・通知・ステータスバーのチップが必ず同じ数字になる。
 *
 * 2つ目は、0になったタイマーを鳴らすこと。音はアラームと同じUSAGE_ALARMで鳴らし、
 * マナーモードでも聞こえるようにする（docs/SPEC.md「タイマー」）。
 * 予約(TimerScheduler)が遅れて届いた場合の取りこぼしも、ここの見回りで拾う。
 *
 * 一時停止中のタイマーしか無いときは数字が動かないので、このサービスは止まる。
 */
class TimerForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null

    // 見回りは「秒が変わったとき」と「状態が保存されたとき」の2つから呼ばれる。同時に走らせない
    private val tickMutex = Mutex()

    // 鳴動中のタイマーidごとの再生。複数同時に鳴る場合があるためidで持つ
    private val ringingPlayers = mutableMapOf<Long, MediaPlayer>()

    // 0になる少し前に開いておく音。開くのに時間がかかるため、鳴らす直前に開くと出遅れる
    private var preparedPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    // 音とバイブの設定。読み込みが終わるまではnull。動いている間に変えられても反映できるよう、見張り続ける
    private lateinit var settings: StateFlow<AppSettings?>

    // 最後に出した通知。開始の依頼が重なったとき、中身の無い通知へ戻さずに同じものを出し直すために持つ
    @Volatile
    private var lastNotification: Notification? = null

    // いまフォアグラウンドとして名乗っている種別。鳴動の種別へ移れなかったときは、この種別のまま立ち続ける
    @Volatile
    private var foregroundType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE

    // 最後に受け取った開始の依頼の番号。止めるときに渡し、止める判断の後に届いた依頼ごと消さないようにする
    @Volatile
    private var latestStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = Repositories.settings(this).observe()
            .stateIn(scope, SharingStarted.Eagerly, null)
        tickJob = scope.launch {
            // 保存された内容が変わったら、秒を待たずに見回る。
            // 「停止」を押したときに通知を消すのはこの経路。次の秒まで待つと、
            // 止めたはずの通知が1秒近く残って見える
            launch { repository().observeAll().collect { runTick() } }
            while (isActive) {
                val timers = runTick() ?: break
                delay(nextTickDelay(timers))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForegroundService()からは数秒以内にstartForeground()を呼ぶ必要がある。
        // 中身を作るにはDBを読むため、待っていると間に合わないことがある。
        // 最初だけ中身の無い通知で立ち、2回目からは直前の通知で立つ（毎回空にすると通知が一瞬消えて見える）
        tryStartForeground(lastNotification ?: TimerNotifications.buildStarting(this), foregroundType)
        // 番号はstartForeground()の後で更新する。先に更新すると、見回りがこの番号で自分を止め、
        // startForeground()を呼ぶ前にサービスが消えて落ちることがある
        latestStartId = startId
        // 予約で起こされたときは、受け口のwakeLockがここまでしか守らない。
        // DBの読み込みと音の用意が終わるまで眠らないよう、最初の見回りの間だけ自分で持つ
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
        wakeLock.acquire(START_WAKE_LOCK_TIMEOUT_MILLIS)
        scope.launch {
            try {
                runTick()
            } finally {
                runCatching { wakeLock.release() }
            }
        }
        return START_NOT_STICKY
    }

    // 次の見回りまで待つ時間。数え方はdomainのmillisUntilNextTimerEventにある。
    // 少し過ぎてから起きないと、同じ瞬間のまま起きて空振りする
    private fun nextTickDelay(timers: List<TimerState>): Long =
        millisUntilNextTimerEvent(
            timers = timers,
            nowElapsedRealtime = SystemClock.elapsedRealtime(),
            nowWallClockMillis = System.currentTimeMillis(),
            displayLeadMillis = TimerNotifications.DISPLAY_LEAD_MILLIS,
        ) + TICK_OVERSHOOT_MILLIS

    /** 見回りを1つずつ順番に行う。秒の更新と保存の通知が重なっても、二重に走らせない */
    private suspend fun runTick(): List<TimerState>? = tickMutex.withLock { tickOnce() }

    /**
     * 見回りの1周。通知を出し直し、鳴らすものを鳴らす。
     * 数字が進むタイマーが無くなったら自分を止め、nullを返す。
     */
    private suspend fun tickOnce(): List<TimerState>? {
        // 読む前に番号を取っておく。読んだ後に届いた開始の依頼は、この番号より新しい
        val startIdBeforeRead = latestStartId
        // 1回目から設定どおりの音とバイブで鳴らすため、設定の読み込みを待つ
        val currentSettings = settings.filterNotNull().first()
        // 予約が遅れて届いても、ここで0を過ぎたものを鳴動中へ移す
        TimerActions.markDueTimersFinished(this)
        val timers = repository().observeAll().first()
        if (!hasTickingTimer(timers)) {
            stopRingingAll()
            // フォアグラウンドの通知は、サービスが手放すまで消せない。
            // 切り離すだけでは消えなかったので、いったん確実に消してから、
            // 残すべきもの（途中で一時停止しているタイマー）があれば出し直す
            stopForeground(STOP_FOREGROUND_REMOVE)
            TimerNotifications.refresh(this, timers)
            // 読んだ後に新しい開始の依頼が届いていれば止まらない。その依頼の見回りで決め直す
            return if (stopSelfResult(startIdBeforeRead)) null else timers
        }
        syncRinging(timers, currentSettings)
        prepareSoundIfSoon(timers, currentSettings)
        promote(TimerNotifications.activeTimers(timers).ifEmpty { timers })
        return timers
    }

    /**
     * いまの一覧で通知を出し、フォアグラウンドとして立ち続ける。
     * 音を鳴らしている間だけメディア再生として名乗り、それ以外はタイマー用途として名乗る。
     *
     * 種別の切り替えは断られることがある。例えばAndroid 15以降、起動完了の通知から立ち上げたサービスは
     * メディア再生を名乗れない。そのときは今の種別のまま通知だけを出し直し、音はそのまま鳴らす。
     */
    private fun promote(timers: List<TimerState>) {
        val notification = TimerNotifications.build(this, timers)
        lastNotification = notification
        val wantedType = if (ringingPlayers.isEmpty()) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        }
        if (wantedType != foregroundType && tryStartForeground(notification, wantedType)) {
            foregroundType = wantedType
            return
        }
        tryStartForeground(notification, foregroundType)
    }

    /**
     * フォアグラウンドとして立つ。断られたら記録だけ残してfalseを返す。
     * ここで例外を外へ出すと見回りのコルーチンごと止まり、鳴っている音も止められなくなるため。
     * 断られたときの例外(ForegroundServiceStartNotAllowedException)はIllegalStateExceptionの一種。
     */
    private fun tryStartForeground(notification: Notification, type: Int): Boolean =
        try {
            ServiceCompat.startForeground(this, TIMER_FOREGROUND_NOTIFICATION_ID, notification, type)
            true
        } catch (e: IllegalStateException) {
            Log.w(LOG_TAG, "フォアグラウンドの種別 $type で立てなかった", e)
            false
        } catch (e: SecurityException) {
            Log.w(LOG_TAG, "フォアグラウンドの種別 $type の権限が無い", e)
            false
        }

    // 鳴っているタイマーの集合と、いま再生中の集合を突き合わせる
    private fun syncRinging(timers: List<TimerState>, settings: AppSettings) {
        val finishedIds = timers.filter { it.runState == TimerRunState.FINISHED }
            .map { it.id }
            .toSet()
        (finishedIds - ringingPlayers.keys).forEach { startRingingFor(it, settings) }
        (ringingPlayers.keys - finishedIds).toList().forEach { stopRingingFor(it) }
    }

    /**
     * 0になる少し前に音源を開いておく。
     *
     * 音源を開く処理は読み込みを伴い、数百ミリ秒かかることがある。
     * 0になってから開くと、そのぶん鳴り始めが遅れて、表示とずれて聞こえる。
     */
    private fun prepareSoundIfSoon(timers: List<TimerState>, settings: AppSettings) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val soonest = timers
            .filter { it.runState == TimerRunState.RUNNING }
            .minOfOrNull { remainingMillis(it, nowElapsed, nowWall) }
        if (soonest == null || soonest > PREPARE_SOUND_BEFORE_MILLIS) {
            // もうすぐ鳴るものが無くなったら手放す。一時停止や停止で予定が消えることがある
            releasePreparedPlayer()
            return
        }
        if (preparedPlayer != null) return
        preparedPlayer = SoundFadeIn.prepareRinging(this, timerSoundUri(settings))
    }

    /**
     * タイマーが鳴るときの音。
     * 選んでいなければアラームと同じ音へ落とす。純正の時計アプリと同じく別々に選べるが、
     * わざわざ選ばない利用者には、これまでどおりアラームの音で鳴らす。
     */
    private fun timerSoundUri(settings: AppSettings): String? = settings.timerSoundUri ?: settings.alarmSoundUri

    // 先に開いておいた音源を手放す。使わないまま予定が消えたときと、サービスを畳むときに呼ぶ
    private fun releasePreparedPlayer() {
        preparedPlayer?.let { runCatching { it.release() } }
        preparedPlayer = null
    }

    // 指定idのタイマーの音を鳴らし始め、設定に応じてバイブも始める。止めるまで鳴り続ける
    private fun startRingingFor(id: Long, settings: AppSettings) {
        // 開いてあるものがあればそれを使う。無ければここで開く
        val player = preparedPlayer?.also { preparedPlayer = null }
            ?: SoundFadeIn.prepareRinging(this, timerSoundUri(settings))
            ?: return
        // タイマーは0になった瞬間に鳴らす。「徐々に音量を上げる」はアラームの設定で、
        // これをタイマーへ効かせると、鳴っているのに数秒間ほとんど聞こえず、
        // 「マイナス数秒で鳴り始めた」ように感じられる
        SoundFadeIn.beginRinging(scope, player, fadeInSeconds = 0)
        ringingPlayers[id] = player
        if (settings.vibration) startVibrationIfNeeded()
    }

    // 鳴動中のタイマーが1つも無い状態からバイブを始める。既に鳴動中のタイマーがあれば重ねて始めない
    private fun startVibrationIfNeeded() {
        if (vibrator != null) return
        vibrator = AlarmVibration.start(this)
    }

    // 指定idのタイマーの音を止める。鳴っていなければ音には何もしない
    private fun stopRingingFor(id: Long) {
        ringingPlayers.remove(id)?.let { player ->
            runCatching { player.stop() }
            player.release()
        }
        // 鳴動中のタイマーが無くなったらバイブも止める(複数タイマーが同時に鳴っている間は止めない)
        if (ringingPlayers.isEmpty()) {
            vibrator?.cancel()
            vibrator = null
        }
    }

    // 鳴っているタイマーの音をすべて止める
    private fun stopRingingAll() {
        ringingPlayers.keys.toList().forEach { stopRingingFor(it) }
    }

    // 状態の読み出し口
    private fun repository(): TimerRepository = Repositories.timer(this)

    override fun onDestroy() {
        super.onDestroy()
        tickJob?.cancel()
        releasePreparedPlayer()
        ringingPlayers.values.forEach { player -> runCatching { player.stop() }; player.release() }
        ringingPlayers.clear()
        vibrator?.cancel()
        vibrator = null
        scope.cancel()
    }

    companion object {
        // 次の秒へ変わる瞬間より、このぶんだけ後に起きる。ちょうどに起きると同じ秒のままになる
        private const val TICK_OVERSHOOT_MILLIS = 20L

        // 鳴る何ミリ秒前から音源を開いておくか。開くのに数百ミリ秒かかることがある
        private const val PREPARE_SOUND_BEFORE_MILLIS = 3_000L

        // 開始の依頼ごとに持つwakeLockの上限。最初の見回りが終われば放すが、詰まっても電池を使い続けないようにする
        private const val START_WAKE_LOCK_TIMEOUT_MILLIS = 10_000L

        // 電池の使用状況で、どこが端末を起こしていたかを見分けるための名前
        private const val WAKE_LOCK_TAG = "termalarm:timer-service-start"

        private const val LOG_TAG = "TimerForegroundService"

        /** 数字が進むタイマーがあるときに呼ぶ。既に動いていれば何も起きない */
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TimerForegroundService::class.java))
        }
    }
}
