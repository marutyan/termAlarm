package com.marutyan.termalarm.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.os.IBinder
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.marutyan.termalarm.R
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.data.SettingsRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.AppSettings
import com.marutyan.termalarm.domain.StopMethod
import com.marutyan.termalarm.notification.NotificationChannels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * アラーム鳴動中だけ生存するフォアグラウンドサービス。音とバイブを鳴らし、全画面通知で
 * RingingActivityを起動する。停止の操作はここで受け取り、記録を書いてAlarmSchedulerへ次回の予約を
 * 委譲する（docs/SPEC.md「鳴動画面の操作」）。RingingActivityはボタン操作をIntentでこのサービスへ送るだけにする。
 * 問題を出す回は、ミッションに正解したときの停止要求でだけ止める（docs/SPEC.md「解除チャレンジ」）。
 *
 * どの回が鳴っているかは[RingingSessionTracker]が持ち、その状態はメインスレッドからだけ書き換える。
 * タームと設定の読み込み、音源を開く処理、記録の書き込みはメインスレッドの外で行う。
 */
class RingingService : Service() {

    // 読み込み・音源の準備・記録の書き込みを動かす。想定外の例外でアプリごと落ちて鳴動が止まらないよう、ログを残して受け止める
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error ->
            Log.e(TAG, "鳴動の処理で想定外の例外が起きた", error)
        },
    )

    private val tracker = RingingSessionTracker(ringingState)

    // 鳴り始めの準備（タームと設定の読み込み、音源を開く）をしている処理。次の回が届いたら打ち切る
    private var startupJob: Job? = null

    // 無操作のまま一定時間が過ぎたら自動で止めるための予約
    private var timeoutJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null

    // 音量を徐々に上げている処理。プレーヤーを解放する前に止める
    private var fadeJob: Job? = null
    private var vibrator: Vibrator? = null

    // いま前面に出している通知。同じ回が2度届いたときに、前面で立つ応答として出し直す
    private var foregroundNotification: Notification? = null

    // 最後に受け取った開始要求の番号。畳むときに渡し、後から届いた鳴動の要求ごと止めないようにする
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        when (intent?.action) {
            ACTION_STOP -> stopOnRequest(
                stopMethodFrom(intent),
                // 載っていなければnull。どの回でも止めてよい要求(通知の「停止」や外部アプリ)として扱う
                alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L).takeIf { it != -1L },
                triggerAtMillis = intent.takeIf { it.hasExtra(EXTRA_TRIGGER_AT_MILLIS) }
                    ?.getLongExtra(EXTRA_TRIGGER_AT_MILLIS, -1L),
            )
            else -> startRinging(intent)
        }
        return START_NOT_STICKY
    }

    /**
     * 利用者からの停止要求を処理する。問題を出す回への正解以外の要求や、指定と別のタームへの要求は受け付けず、鳴らし続ける。
     * 停止方法の指定が無い要求(通知の「停止」や外部アプリ)は、問題を解かずに止めたものとしてTAPで記録する。
     */
    private fun stopOnRequest(method: StopMethod?, alarmId: Long?, triggerAtMillis: Long?) {
        val stopped = tracker.stopOnRequest(method, alarmId, triggerAtMillis)
        if (stopped == null) {
            // 鳴っていないときに止める要求が届いても、サービスを残さない。鳴っていればfinishIfIdleは何もしない
            finishIfIdle()
            return
        }
        finishStoppedOccurrence(stopped, method ?: StopMethod.TAP)
    }

    /**
     * 届いた回を鳴らし始める。いま別の回が鳴っていれば、同じタームでも別のタームでも先に畳む。
     * 畳まずに上書きすると、前のMediaPlayerを掴む手段が無くなって鳴り続け、その回の記録も残らない。
     */
    private fun startRinging(intent: Intent?) {
        val occurrence = occurrenceFrom(intent)
        if (occurrence == null) {
            finishIfIdle()
            return
        }
        val started = tracker.start(occurrence)
        if (started == null) {
            // いま鳴っている回と同じ回が2度届いた。鳴らし直さず、記録も増やさない。
            // startForegroundService()で届いた要求には前面で立つ応答が要るため、いまの通知を出し直す
            startForegroundWith(foregroundNotification ?: placeholderNotification())
            return
        }
        // 前の回の準備がまだ終わっていなければ打ち切る。終わった後に、この回の音や振動を上書きさせないため
        startupJob?.cancel()
        startupJob = null
        releaseRingingResources()
        // 押し出された回は利用者が止めたわけではないので、放置として記録する。
        // 鳴ったこと自体は事実であり、記録から落とすと実績が実態とずれる（docs/SPEC.md「見せ方」）
        started.replaced?.let { replaced -> recordAndReschedule(replaced, StopMethod.AUTO_SILENCED) }

        // startForegroundService()からは数秒以内にstartForeground()を呼ぶ必要がある。
        // タームを読み終えるのを待つと間に合わないことがあるため、まず中身の無い通知で立つ
        startForegroundWith(placeholderNotification())
        startupJob = scope.launch { prepareAndRing(occurrence, started.token) }
    }

    /**
     * タームと設定を読み、音源を開いてから鳴らし始める。
     * 読み込みに失敗しても起こすことを優先し、既定の設定（端末の既定の音と振動）で鳴らす。通知の「停止」で止められる。
     */
    private suspend fun prepareAndRing(occurrence: RingingOccurrence, token: Long) {
        val schedule: AlarmSchedule?
        val settings: AppSettings
        try {
            schedule = repository().getById(occurrence.alarmId)
            // 鳴動を始める時点で一度だけ設定を読み、この回が終わるまで使い続ける。鳴動中に設定が変わることは想定しない
            settings = settingsRepository().observe().first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "タームか設定を読めなかったため、既定の設定で鳴らす", e)
            ringWith(occurrence, token, schedule = null, settings = AppSettings())
            return
        }
        if (schedule == null) {
            // 消されたタームは鳴らさない。記録する相手もいないので、記録せずに畳む
            withContext(Dispatchers.Main) {
                if (tracker.stop(token) != null) {
                    sendRingingFinished()
                    finishIfIdle()
                }
            }
            return
        }
        ringWith(occurrence, token, schedule, settings)
    }

    /**
     * 音源を開き、この回がまだ鳴らすべき回なら音・振動・通知・自動消音の予約を始める。
     * scheduleがnullなのは読み込みに失敗したときで、通知にはタームの名前と残り回数を出さない。
     */
    private suspend fun ringWith(
        occurrence: RingingOccurrence,
        token: Long,
        schedule: AlarmSchedule?,
        settings: AppSettings,
    ) {
        // 音源を開く処理は数百ミリ秒かかることがあるため、メインスレッドの外で行う
        val player = SoundFadeIn.prepareRinging(this, settings.alarmSoundUri)
        // 準備の途中で打ち切られていても、結果は必ずメインスレッドで受け取る。
        // 受け取らずに捨てると、開いた音源を解放する手段が無くなる
        withContext(NonCancellable + Dispatchers.Main) {
            if (!tracker.isCurrent(token)) {
                // 準備の間に別の回が始まったか、止められた。この回の音は鳴らさない
                player?.release()
                return@withContext
            }
            // タームを読めなかったときは問題を出す回か分からない。止める手段を無くさないよう、正解なしで止められる回として扱う
            val requiresChallenge = schedule != null && ringingRequiresChallenge(schedule, occurrence)
            tracker.markRequiresChallenge(token, requiresChallenge)
            // 通知を出せなくても音と振動は止めない。起こすことを優先し、止める経路はアプリの入口に任せる
            runCatching { startForegroundNotification(occurrence, schedule, requiresChallenge) }
                .onFailure { Log.e(TAG, "鳴動中の通知を出せなかった", it) }
            // 鳴り始めた時点で「次のアラーム」の予告は役目を終える。次回分は停止後に出し直される
            AlarmNotifications.cancelUpcoming(this@RingingService, occurrence.alarmId)
            mediaPlayer = player
            fadeJob = player?.let { SoundFadeIn.beginRinging(scope, it, settings.fadeInSeconds) }
            // 音を開けなかったときは、振動の設定がオフでも振動させる。何も鳴らないと寝ている人は気づけない
            if (settings.vibration || player == null) {
                vibrator = AlarmVibration.start(this@RingingService)
            }
            settings.silenceAfterMinutes?.let { scheduleAutoStop(it, token) }
        }
    }

    // 一定時間(設定「消音までの時間」)操作が無ければ、放置されたものとして止める（docs/SPEC.md「記録する内容」）。
    // 鳴動の状態を書き換えるため、メインスレッドで動かす
    private fun scheduleAutoStop(silenceMinutes: Int, token: Long) {
        timeoutJob = scope.launch(Dispatchers.Main) {
            delay(silenceMinutes * 60_000L)
            // 前の回の予約が後から始まった回を止めないよう、この回がまだ鳴っているときだけ止める
            tracker.stop(token)?.let { finishStoppedOccurrence(it, StopMethod.AUTO_SILENCED) }
        }
    }

    /** 音・振動・音量の上げ下げ・自動消音の予約を片付ける。停止のときと、次の回へ切り替えるときの両方から使う */
    private fun releaseRingingResources() {
        timeoutJob?.cancel()
        timeoutJob = null
        fadeJob?.cancel()
        fadeJob = null
        mediaPlayer?.let { player -> runCatching { player.stop() }; player.release() }
        mediaPlayer = null
        vibrator?.cancel()
        vibrator = null
    }

    /**
     * [tracker]が止めた回の後片付けをする。音と振動を止め、鳴動画面を閉じさせ、記録と次回の予約を書く。
     * 止める判断は[tracker]が1度だけ回を返すことで済んでいるため、画面と通知から同時に届いても記録は二重にならない。
     */
    private fun finishStoppedOccurrence(stopped: RingingOccurrence, stopMethod: StopMethod) {
        startupJob?.cancel()
        startupJob = null
        releaseRingingResources()
        sendRingingFinished()
        recordAndReschedule(stopped, stopMethod)
    }

    /**
     * 止まった回の記録を書き、次回の予約を入れ直す。書き終えたら、鳴っている回が無ければサービスを畳む。
     * 書き込みの途中で畳むと書き込みが打ち切られるため、件数を[tracker]へ数えさせる。
     */
    private fun recordAndReschedule(occurrence: RingingOccurrence, stopMethod: StopMethod) {
        tracker.beginRecord()
        scope.launch {
            // 記録の失敗で予約の入れ直しまで巻き添えにしない。記録が残らなくても、次の回が鳴る方が大事
            runCatching { recordRingSession(occurrence, stopMethod) }
                .onFailure { Log.e(TAG, "鳴動の記録を書けなかった", it) }
            runCatching {
                AlarmScheduler.onStopped(
                    this@RingingService,
                    occurrence.alarmId,
                    occurrence.occurrenceAt(),
                    occurrence.isWakeCheck,
                )
            }.onFailure { Log.e(TAG, "次回の予約を入れ直せなかった", it) }
            withContext(Dispatchers.Main) {
                tracker.finishRecord()
                finishIfIdle()
            }
        }
    }

    // 鳴っている回も書き込み中の記録も無ければ、前面サービスを畳む。
    // 開始要求の番号を渡すのは、畳む直前に届いた次の鳴動の要求ごと止めないため
    private fun finishIfIdle() {
        if (!tracker.canFinish) return
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(lastStartId)
    }

    // 鳴動画面へ閉じてよいと伝える。通知の操作ボタンや自動消音で止めたとき、ロック画面に鳴動画面が取り残されないようにする
    private fun sendRingingFinished() {
        sendBroadcast(Intent(ACTION_RINGING_FINISHED).setPackage(packageName))
    }

    /** 止まった回の実績を1件保存する。値の求め方は[ringRecordValues]にまとめてある */
    private suspend fun recordRingSession(occurrence: RingingOccurrence, stopMethod: StopMethod) {
        val schedule = repository().getById(occurrence.alarmId) ?: return
        val values = ringRecordValues(
            schedule = schedule,
            occurrence = occurrence,
            stopMethod = stopMethod,
            nowMillis = System.currentTimeMillis(),
        )
        Repositories.wakeRecord(this).record(
            alarmId = values.alarmId,
            sessionStart = values.sessionStartEpochDay,
            scheduledAt = values.scheduledAt,
            stoppedAt = values.stoppedAt,
            stopMethod = values.stopMethod,
            occurrenceIndex = values.occurrenceIndex,
            isWakeCheck = values.isWakeCheck,
        )
    }

    /**
     * 鳴っているタームを読み終える前に、フォアグラウンドとして立つためだけに出す通知。
     * 中身は[startForegroundNotification]がすぐ上書きする。
     */
    private fun placeholderNotification(): Notification =
        NotificationCompat.Builder(this, ensureChannel())
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(getString(R.string.ringing_notification_title))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setLocalOnly(true)
            .setShowWhen(false)
            .build()

    // 鳴動中の通知を前面サービスとして出し、同じ回が重ねて届いたときに出し直せるよう覚えておく
    private fun startForegroundWith(notification: Notification) {
        foregroundNotification = notification
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
    }

    /**
     * 鳴動中に出す通知。純正の時計アプリと同じく、タイトルにアラームの名前、本文に鳴っている時刻を出し、
     * 展開すると停止を押せるようにする。scheduleを読めなかったときは、既定のタイトルと時刻だけを出す。
     * 問題を出す回では、通知から止めるとミッションを飛ばせてしまうため、操作ボタンを「鳴動画面を開く」に替える。
     */
    private fun startForegroundNotification(
        occurrence: RingingOccurrence,
        schedule: AlarmSchedule?,
        requiresChallenge: Boolean,
    ) {
        val fullScreenIntent = RingingActivity.fullScreenPendingIntent(this, occurrence)
        val at = occurrence.occurrenceAt()
        val text = if (schedule != null) {
            alarmNotificationText(this, schedule, at, R.string.ringing_notification_text_with_remaining)
        } else {
            at.format(alarmNotificationTimeFormatter())
        }
        val notification = NotificationCompat.Builder(this, ensureChannel())
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(schedule?.label?.takeIf { it.isNotBlank() } ?: getString(R.string.ringing_notification_title))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setLocalOnly(true)
            // 5分間隔のタームでは通知が何度も出し直されるため、音や振動の合図は最初の1回だけにする
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setFullScreenIntent(fullScreenIntent, true)
            .setContentIntent(fullScreenIntent)
            .apply {
                if (requiresChallenge) {
                    addAction(0, getString(R.string.ringing_open_screen), fullScreenIntent)
                } else {
                    addAction(0, getString(R.string.ringing_stop), servicePendingIntent(REQUEST_STOP, stopIntent(this@RingingService)))
                }
            }
            .build()
        startForegroundWith(notification)
    }

    // 通知の操作ボタンから、このサービス自身へIntentを送り返すためのPendingIntent。
    // 押したボタンと違う操作が走らないよう、操作ごとに別のrequestCodeを与えて確実に別物として扱わせる
    private fun servicePendingIntent(requestCode: Int, intent: Intent): PendingIntent =
        PendingIntent.getService(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    // 通知チャンネルは一度だけ作成すればよい。音はサービス側のMediaPlayerが鳴らすため、
    // チャンネル自体の音源はnullにする（docs/SPEC.md「チャンネル側では音を鳴らさない」）
    private fun ensureChannel(): String = NotificationChannels.ensure(
        this,
        RINGING_CHANNEL_ID,
        R.string.ringing_channel_name,
        NotificationManager.IMPORTANCE_HIGH,
    )

    private fun repository(): AlarmRepository = Repositories.alarm(this)

    private fun settingsRepository(): SettingsRepository = Repositories.settings(this)

    override fun onDestroy() {
        super.onDestroy()
        startupJob?.cancel()
        releaseRingingResources()
        // サービスが無くなったら鳴っている回も無い。消さないと、アプリの入口が鳴っていない回の鳴動画面を開く
        tracker.reset()
        scope.cancel()
    }

    companion object {
        private const val TAG = "RingingService"
        private const val NOTIFICATION_ID = 1001

        // 通知の操作ボタンごとに割り当てるrequestCode
        private const val REQUEST_STOP = 2

        // 鳴動画面(RingingActivity)へ「もう鳴っていないので閉じてよい」と伝えるための合図。
        // 自アプリ内でのみ送受信する（受け取り側はRECEIVER_NOT_EXPORTEDで登録する）
        const val ACTION_RINGING_FINISHED = "com.marutyan.termalarm.alarm.action.RINGING_FINISHED"

        const val ACTION_STOP = "com.marutyan.termalarm.alarm.action.STOP"
        const val EXTRA_STOP_METHOD = "com.marutyan.termalarm.alarm.extra.STOP_METHOD"

        // 鳴動の状態の置き場所。サービスより長く生きるため、サービスが破棄されるときに[RingingSessionTracker.reset]で空にする
        private val ringingState = MutableStateFlow<RingingStatus?>(null)

        /**
         * いま鳴っている回と、止めるのに問題の正解が要るか。鳴っていなければnull。同じプロセスの中から読む。
         * 通知が届かない端末でも鳴動画面へ入れるよう、アプリの入口がこれを見て鳴動画面を開く。
         */
        val currentRinging: StateFlow<RingingStatus?> = ringingState.asStateFlow()

        // 停止要求に載った停止方法を読む。載っていない、または知らない名前ならnull(問題を解かずに止めた扱い)にする
        private fun stopMethodFrom(intent: Intent): StopMethod? =
            intent.getStringExtra(EXTRA_STOP_METHOD)?.let { name -> StopMethod.entries.firstOrNull { it.name == name } }

        /**
         * 指定のタームが鳴っていれば、その回を止める。別のタームが鳴っている、または何も鳴っていなければ何もしない。
         * タームの終了を確かめたときに、そのタームの鳴動を止めるために用いる。
         * stopMethodは止めた経路を表す。ミッションに正解して終了したならCHALLENGE、問題を出さないタームならTAPを渡す。
         * 問題を出す回は、CHALLENGEのときだけ止まる。
         */
        fun stopTermIfRinging(context: Context, alarmId: Long, stopMethod: StopMethod) {
            // 鳴っていないのにサービスを起こすと、起動してすぐ畳むだけの無駄な往復になる
            if (currentRinging.value?.occurrence?.alarmId != alarmId) return
            context.startService(stopIntent(context, stopMethod).putExtra(EXTRA_ALARM_ID, alarmId))
        }

        /**
         * 鳴動画面で止めるときのIntentを生成する。画面に出している回を載せ、サービスはその回が鳴っているときだけ止める。
         * 正解した直後に別の回へ切り替わっていたとき、切り替わった後の回をミッションなしで止めないため。
         */
        fun stopOccurrenceIntent(context: Context, occurrence: RingingOccurrence, stopMethod: StopMethod): Intent =
            stopIntent(context, stopMethod)
                .putExtra(EXTRA_ALARM_ID, occurrence.alarmId)
                .putExtra(EXTRA_TRIGGER_AT_MILLIS, occurrence.triggerAtMillis)

        /**
         * 鳴動の予約や鳴動画面のIntentから、どの回かを読み取る。alarmIdが無ければnullを返す。
         * 鳴動時刻が無いときは、受け取った時刻を鳴動時刻とみなす。
         */
        fun occurrenceFrom(intent: Intent?): RingingOccurrence? {
            val id = intent?.getLongExtra(EXTRA_ALARM_ID, -1L) ?: return null
            if (id == -1L) return null
            return RingingOccurrence(
                alarmId = id,
                triggerAtMillis = intent.getLongExtra(EXTRA_TRIGGER_AT_MILLIS, System.currentTimeMillis()),
                isWakeCheck = intent.getBooleanExtra(EXTRA_IS_WAKE_CHECK, false),
            )
        }

        /**
         * 鳴動停止用のIntentを生成する。
         * 停止方法(CHALLENGE / TAP)を指定してサービスへ渡すために用いる。指定しなければTAPとして記録する。
         * 問題を出す回は、CHALLENGEを指定したときだけ止まる。
         */
        fun stopIntent(context: Context, stopMethod: StopMethod? = null): Intent =
            Intent(context, RingingService::class.java).apply {
                action = ACTION_STOP
                if (stopMethod != null) {
                    putExtra(EXTRA_STOP_METHOD, stopMethod.name)
                }
            }
    }
}

/**
 * 鳴動中の通知を出すチャンネルのID。権限の案内で、このチャンネルが切られていないかを確かめるためにも使う。
 * 一度作ったチャンネルは重要度を変えられないため、値を変えると利用者の設定が引き継がれない。変えないこと。
 */
internal const val RINGING_CHANNEL_ID = "ringing"

/**
 * 鳴動の通知チャンネルが使える状態かを返す。まだ作っていない(最初の鳴動で既定の重要度で作られる)ならtrue、
 * 利用者が通知設定でオフにしている(重要度がNONE)ならfalse。
 * オフだと全画面通知が出ず、ロック画面に鳴動画面が出ないため、権限の案内で知らせるために用いる。
 * アプリ全体の通知の許可はここでは見ない。
 */
fun isRingingChannelUsable(context: Context): Boolean {
    val channel = context.getSystemService(NotificationManager::class.java)
        ?.getNotificationChannel(RINGING_CHANNEL_ID)
        ?: return true
    return channel.importance != NotificationManager.IMPORTANCE_NONE
}
