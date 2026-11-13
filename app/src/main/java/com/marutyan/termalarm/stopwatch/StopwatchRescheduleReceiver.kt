package com.marutyan.termalarm.stopwatch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.notification.runAsync
import com.marutyan.termalarm.domain.StopwatchRunState
import com.marutyan.termalarm.domain.rebaseStopwatchAfterReboot

/**
 * 端末再起動後・アプリ更新後にストップウォッチを復元する
 * （docs/SPEC.md「端末を再起動しても計測を続ける」）。
 *
 * アプリを入れ替えるとサービスも通知も消えるため、計測中でも経過が見えなくなる。
 * どちらの契機でも、計測中なら通知のサービスを起こし直す。
 * アラームの受け口(alarm/AlarmRescheduleReceiver)とは別の受け口にして、ストップウォッチの手順を
 * このパッケージに閉じる(timer機能のTimerRescheduleReceiverと同じ方針)。
 * 再起動の後(BOOT_COMPLETED)だけ、RUNNING中の基準を壁時計の差分で現在のelapsedRealtimeへ張り直す
 * (起動直後はelapsedRealtimeが0から数え直されるため)。
 */
class StopwatchRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // 外部アプリから偽のIntentが送られた場合に意図しない復元処理が走るのを防ぐため、
        // AndroidManifest.xmlのintent-filterで定義した想定どおりのactionかを検証する。
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        // Receiverが受け取るContextは短命なので、アプリ全体のものへ持ち替える
        val appContext = context.applicationContext
        // 再起動したときだけ壁時計の差分で張り直す。アプリの更新では、時計の変更の影響を受けないよう張り直さない
        val rebooted = intent.action == Intent.ACTION_BOOT_COMPLETED
        runAsync {
            val repository = Repositories.stopwatch(appContext)
            if (rebooted) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val nowWall = System.currentTimeMillis()
                // 読みと書きの間に画面の操作が入っても、その結果を古い値で上書きしない
                repository.updateStateAtomically { rebaseStopwatchAfterReboot(it, nowElapsed, nowWall) }
            }
            if (repository.getStateOnce().runState == StopwatchRunState.RUNNING) {
                StopwatchForegroundService.ensureRunning(appContext)
            }
        }
    }
}
