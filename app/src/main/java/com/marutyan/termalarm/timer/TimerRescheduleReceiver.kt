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
 * 予約を引き直し、再起動の後は動作中のタイマーの残り時間を今のelapsedRealtimeへ張り直す
 * （手順はTimerActions.restoreAfterRestart）。
 * 鳴動中(FINISHED)だったタイマーは状態を変えず、サービスの通常の見回りが鳴動を再開する。
 *
 * ロック解除前に届くLOCKED_BOOT_COMPLETEDも受ける。データベースは端末保護ストレージにあるため解除前でも読め、
 * 解除を待たずに鳴らせる。解除後にBOOT_COMPLETEDも届き、もう一度張り直す。2回目は1回目からの壁時計の差分で
 * 測るので、その間に時計が直されなければ結果は変わらない。起動直後の時計がずれていてネットワーク時刻で
 * 直された場合は、2回目の差分にその補正が入り、1回目で生じたずれが打ち消される。
 * アラームの受け口(alarm/AlarmRescheduleReceiver)とは別の受け口にして、タイマーの手順をこのパッケージに閉じる。
 */
class TimerRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // 外部アプリから偽のIntentが送られた場合に意図しない復元処理が走るのを防ぐため、
        // AndroidManifest.xmlのintent-filterで定義した想定どおりのactionかを検証する。
        if (intent.action !in HANDLED_ACTIONS) return

        // Receiverが受け取るContextは短命なので、アプリ全体のものへ持ち替える
        val appContext = context.applicationContext
        // 起動完了の2つだけが再起動を表す。アプリの更新では壁時計で張り直さない
        val rebooted = intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        runAsync { TimerActions.restoreAfterRestart(appContext, rebooted) }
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
