package com.marutyan.termalarm.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.marutyan.termalarm.notification.runAsync

/**
 * 端末再起動後・アプリ更新後にタイマーを復元する
 * （docs/SPEC.md「端末を再起動した場合は、経過時間を復元して続ける」）。
 *
 * 再起動やアプリの入れ替えでAlarmManagerの予約もサービスも消えるため、そのままでは鳴らなくなる。
 * 動作中のタイマーの残り時間を今のelapsedRealtimeへ張り直し、予約を引き直す（手順はTimerActions.rebaseAfterReboot）。
 * 鳴動中(FINISHED)だったタイマーは状態を変えず、サービスの通常の見回りが鳴動を再開する。
 *
 * ロック解除前に届くLOCKED_BOOT_COMPLETEDも受ける。データベースは端末保護ストレージにあるため解除前でも読め、
 * 解除を待たずに鳴らせる。解除後にBOOT_COMPLETEDも届くが、張り直しは何度行っても結果が変わらない。
 * アラームの受け口(alarm/AlarmRescheduleReceiver)とは別の受け口にして、タイマーの手順をこのパッケージに閉じる。
 */
class TimerRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // 外部アプリから偽のIntentが送られた場合に意図しない復元処理が走るのを防ぐため、
        // AndroidManifest.xmlのintent-filterで定義した想定どおりのactionかを検証する。
        if (intent.action !in HANDLED_ACTIONS) return

        // Receiverが受け取るContextは短命なので、アプリ全体のものへ持ち替える
        val appContext = context.applicationContext
        runAsync { TimerActions.rebaseAfterReboot(appContext) }
    }

    private companion object {
        // AndroidManifest.xmlのintent-filterと同じ並び。ここに無いactionは無視する
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
