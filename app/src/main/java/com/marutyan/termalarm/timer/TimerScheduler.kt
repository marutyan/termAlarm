package com.marutyan.termalarm.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.marutyan.termalarm.alarm.ExactAlarmPermission
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.data.TimerRepository
import com.marutyan.termalarm.domain.TimerRunState
import com.marutyan.termalarm.domain.remainingMillis

/**
 * タイマーの完了時刻をAlarmManagerへ予約する。
 *
 * 動作中はTimerForegroundServiceが秒ごとに見回り、0を過ぎたものを鳴動へ移す。
 * ただしサービスの見回りは、端末が深く眠っている間は遅れることがある。この予約は完了時刻ちょうどに
 * 端末を起こし、TimerTriggerReceiverが鳴動へ移す。どちらが先に気づいても結果は同じになる。
 *
 * setAlarmClock()ではなくsetExactAndAllowWhileIdle()を使う。setAlarmClock()はステータスバーの
 * 「次のアラーム」表示や画面ロック解除の扱いなど“ユーザーが次に起こされる時刻”を表す特別な予約枠で、
 * キッチンタイマーのような一時的な完了通知に使うと、本来のアラーム機能の次回予定と紛らわしくなる。
 * setExactAndAllowWhileIdle()もDoze中に確実に起床でき、既存のUSE_EXACT_ALARM権限だけで動くため、
 * 複数同時に動くタイマーにはこちらが適切と判断した。
 *
 * Android 12/12L(API 31/32)では利用者が正確なアラームの権限を取り消せる。取り消された状態で予約すると
 * SecurityExceptionで落ちるため、そのときは予約を飛ばし、サービスの見回りだけで鳴らす。
 */
object TimerScheduler {

    // 指定idのタイマーをRepositoryから読み直し、RUNNINGなら残り時間ちょうどに再予約、そうでなければ予約を取り消す
    suspend fun reschedule(context: Context, id: Long) {
        val state = repository(context).getById(id)
        if (state == null || state.runState != TimerRunState.RUNNING) {
            cancel(context, id)
            return
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        val remaining = remainingMillis(state, nowElapsed, System.currentTimeMillis())
        registerExact(context, id, nowElapsed + remaining)
    }

    // 指定idのタイマーの完了予約を取り消す。予約が無ければ何も起きない
    fun cancel(context: Context, id: Long) {
        alarmManager(context).cancel(pendingIntent(context, id))
    }

    // ELAPSED_REALTIME_WAKEUPで、完了予定のelapsedRealtime時刻ちょうどに1回だけ起こす。
    // 正確なアラームの権限が無ければ予約しない（理由はクラスの説明を参照）
    private fun registerExact(context: Context, id: Long, triggerAtElapsedRealtime: Long) {
        if (!ExactAlarmPermission.isGranted(context)) return
        alarmManager(context).setExactAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            triggerAtElapsedRealtime,
            pendingIntent(context, id),
        )
    }

    // 予約と取り消しの両方で使うAlarmManagerの取得口
    private fun alarmManager(context: Context): AlarmManager =
        context.getSystemService(AlarmManager::class.java)

    // 予約する時刻を決めるための、状態の読み出し口
    private fun repository(context: Context): TimerRepository =
        Repositories.timer(context)

    // 完了時に送るPendingIntent。requestCodeをidにして、タイマーごとに別々の予約として扱う
    private fun pendingIntent(context: Context, id: Long): PendingIntent {
        val intent = Intent(context, TimerTriggerReceiver::class.java).putExtra(EXTRA_TIMER_ID, id)
        return PendingIntent.getBroadcast(
            context,
            id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
