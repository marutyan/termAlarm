package com.marutyan.termalarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.marutyan.termalarm.notification.runAsync
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * AlarmSchedulerが登録したPendingIntentの受け口
 * （マニフェストでexported=falseにしているため他アプリからは起動できない）。
 * actionの無い予約が鳴動、ACTION_UPCOMINGが事前通知の掲示、ACTION_WAKE_CHECKが二度寝チェックの鳴動に対応する。
 * 鳴動そのものはRingingServiceへ委ね、ここでは端末を起こしてサービスを起動するだけに留める。
 */
class AlarmTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
        if (id == -1L) return

        // Receiverが受け取るContextは短命なので、アプリ全体のものへ持ち替える
        val appContext = context.applicationContext
        when (intent.action) {
            // 鳴動の2時間前。予約し直せば事前通知の掲示までAlarmSchedulerが面倒を見る
            ACTION_UPCOMING -> {
                runAsync { AlarmScheduler.reschedule(appContext, id) }
                return
            }
            // actionの無い鳴動と二度寝チェックは、この下で鳴らす
            null, ACTION_WAKE_CHECK -> Unit
            // 知らないactionは捨てる。以前の版の予約や通知から届いたものを鳴動と取り違えて鳴らさないため
            else -> return
        }

        // 二度寝チェックは通常の鳴動と同じ流れで鳴らす。止めたときに
        // もう一度チェックを入れないよう、目印だけ持たせて渡す
        val isWakeCheck = intent.action == ACTION_WAKE_CHECK
        // 鳴った二度寝チェックは、再起動の後に戻す対象から外す
        if (isWakeCheck) {
            runAsync { AlarmScheduler.onWakeCheckFired(appContext, id) }
        }

        val triggerAtMillis = intent.getLongExtra(EXTRA_TRIGGER_AT_MILLIS, System.currentTimeMillis())

        // Doze中でもRingingServiceがstartForeground()するまでCPUを維持するための短時間ウェイクロック。
        // タイムアウト付きacquireのため明示的なreleaseは不要
        val wakeLock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "termalarm:trigger")
        wakeLock.acquire(15_000L)

        // 次の1回を、鳴らす前にここで予約しておく。
        // 停止したときに予約していると、記録の書き込みで失敗した・鳴動中にプロセスが落ちた・
        // 強制停止された、といったときに鎖が切れ、そのタームが二度と鳴らなくなる。
        // 二度寝チェックは範囲の外の1回なので、ここでは次を予約しない
        if (!isWakeCheck) {
            // 端末の時計が少し戻っても同じ回を二重に予約しないよう、発火した回の予定時刻も基準に渡す
            val firedAt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(triggerAtMillis), ZoneId.systemDefault())
            runAsync { AlarmScheduler.scheduleNextBeforeRinging(appContext, id, firedAt) }
        }

        val serviceIntent = Intent(context, RingingService::class.java).apply {
            putExtra(EXTRA_ALARM_ID, id)
            putExtra(EXTRA_TRIGGER_AT_MILLIS, triggerAtMillis)
            putExtra(EXTRA_IS_WAKE_CHECK, isWakeCheck)
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }
}
