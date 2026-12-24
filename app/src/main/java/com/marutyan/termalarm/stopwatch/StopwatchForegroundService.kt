package com.marutyan.termalarm.stopwatch

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.marutyan.termalarm.MainActivity
import com.marutyan.termalarm.R
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.notification.NotificationChannels
import com.marutyan.termalarm.data.StopwatchRepository
import com.marutyan.termalarm.domain.StopwatchRunState
import com.marutyan.termalarm.domain.elapsedMillis
import com.marutyan.termalarm.domain.millisUntilNextStopwatchSecond
import com.marutyan.termalarm.ui.navigation.NavItem
import com.marutyan.termalarm.ui.navigation.EXTRA_DEEPLINK_TAB
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 動作中(RUNNING)の間だけ生存するフォアグラウンドサービス。秒が変わるたびにRepositoryを読み直して
 * 通知の経過時間を更新し、RUNNINGでなくなったら(一時停止・リセット)自分を止める。
 * 画面を閉じても計測を続ける要件(docs/SPEC.md「ストップウォッチ」)のうち、
 * 「通知に経過時間を出す」部分をこのループが担う。計測自体はDBに保存されたanchor値から
 * いつでも再計算できるため、一時停止中はサービスを止めても経過時間の正しさに影響しない。
 *
 * 通知は秒単位の更新に留める(1/100秒までは出さない)。画面表示と違って常時見えるものではなく、
 * 1秒ごとの更新で実用上十分な一方、更新頻度を上げても電池を消費するだけでほぼ意味が無いため。
 *
 * media再生や位置情報など既存のforegroundServiceTypeのどれにも当てはまらないため、
 * Android 14+のポリシーに従いspecialUseとして宣言する(AndroidManifest.xml)。
 */
class StopwatchForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null

    // 最後に出した通知。開始の依頼が重なったとき、中身の無い通知へ戻さずに同じものを出し直すために持つ
    @Volatile
    private var lastNotification: Notification? = null

    // 最後に受け取った開始の依頼の番号。止めるときに渡し、止める判断の後に届いた依頼ごと消さないようにする
    @Volatile
    private var latestStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        loopJob = scope.launch {
            while (isActive) {
                delay(tick() ?: break)
            }
        }
    }

    /**
     * startForegroundService()で起こされるたびに、数秒以内にstartForeground()を呼ぶ決まりがある。
     * 既に動いているときも呼ぶ。最初は経過時間を読む前なので0で出し、以降は直前の通知を使う。
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this,
            STOPWATCH_FOREGROUND_NOTIFICATION_ID,
            lastNotification ?: buildNotification(0L),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        // 番号はstartForeground()の後で更新する。先に更新すると、見回りがこの番号で自分を止め、
        // startForeground()を呼ぶ前にサービスが消えて落ちることがある
        latestStartId = startId
        return START_NOT_STICKY
    }

    /**
     * 見回りの1回。動作中なら通知を出し直し、次に見回るまでのミリ秒を返す。
     * 動作中でなければ自分を止めてnullを返す。止める判断の後に新しい開始の依頼が届いていれば、
     * 止めずにすぐ見回り直す（保存された状態を読み直して決め直す）。
     */
    private suspend fun tick(): Long? {
        // 読む前に番号を取っておく。読んだ後に届いた依頼は、この番号より新しい
        val startIdBeforeRead = latestStartId
        val state = repository().getStateOnce()
        if (state.runState != StopwatchRunState.RUNNING) {
            if (!stopSelfResult(startIdBeforeRead)) return 0L
            stopForeground(STOP_FOREGROUND_REMOVE)
            return null
        }
        val elapsed = elapsedMillis(state, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        updateNotification(elapsed)
        // 次に通知の秒が変わる瞬間の少し後に起きる。ちょうどに起きると同じ秒のままになる
        return millisUntilNextStopwatchSecond(elapsed) + TICK_OVERSHOOT_MILLIS
    }

    // 経過時間を入れた通知を作り、サービスの通知として出し直す
    private fun updateNotification(elapsedMillis: Long) {
        val notification = buildNotification(elapsedMillis)
        lastNotification = notification
        ServiceCompat.startForeground(
            this,
            STOPWATCH_FOREGROUND_NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
    }

    // 通知の中身を組み立てる。更新のたびに音や振動を出さないようsetOnlyAlertOnceにする
    private fun buildNotification(elapsedMillis: Long): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            STOPWATCH_CONTENT_REQUEST_CODE,
            // 通知を押したらストップウォッチの画面を開く
            Intent(this, MainActivity::class.java)
                .putExtra(EXTRA_DEEPLINK_TAB, NavItem.STOPWATCH.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, ensureChannel())
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(getString(R.string.stopwatch_notification_title))
            .setContentText(getString(R.string.stopwatch_notification_text, formatStopwatchNotificationTime(elapsedMillis)))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(contentIntent)
            .build()
    }

    // 通知チャンネルは一度だけ作成すればよい。1秒ごとの更新で毎回鳴らさないようIMPORTANCE_LOWにする
    private fun ensureChannel(): String = NotificationChannels.ensure(
        this,
        STOPWATCH_NOTIFICATION_CHANNEL_ID,
        R.string.stopwatch_notification_channel_name,
        NotificationManager.IMPORTANCE_LOW,
    )

    // 状態の読み出し口
    private fun repository(): StopwatchRepository = Repositories.stopwatch(this)

    override fun onDestroy() {
        super.onDestroy()
        loopJob?.cancel()
        scope.cancel()
    }

    companion object {
        // 次の秒へ変わる瞬間より、このぶんだけ後に起きる。ちょうどに起きると同じ秒のままになる
        private const val TICK_OVERSHOOT_MILLIS = 20L

        /**
         * RUNNINGになったかもしれないタイミングで呼ぶ。サービス自身が不要になったら自分で止まる設計なので、
         * 呼び出し側(ui/stopwatch, StopwatchRescheduleReceiver)は「開始・再開・再起動直後」など
         * 複数箇所から重複して呼んでも安全。
         */
        fun ensureRunning(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, StopwatchForegroundService::class.java))
        }
    }
}
