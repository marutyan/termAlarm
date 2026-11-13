package com.marutyan.termalarm.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.marutyan.termalarm.alarm.RingingService
import com.marutyan.termalarm.notification.runAsync

/**
 * ウィジェットを描き直して次の描き直しを予約する契機。
 * 次の 0:00 か次の鳴動の直後の予約、鳴動の終了、端末の再起動、時刻やタイムゾーンの変更、アプリの更新を受ける。
 */
private val REFRESH_ACTIONS = setOf(
    ACTION_WIDGET_REFRESH,
    // 以前の版の旧Action。取り消し処理の前に発火した1回分でも月日が古いまま残らないよう、新Actionと同様に描き直して次回を予約する
    ACTION_WIDGET_TICK,
    RingingService.ACTION_RINGING_FINISHED,
    Intent.ACTION_BOOT_COMPLETED,
    Intent.ACTION_TIME_CHANGED,
    Intent.ACTION_TIMEZONE_CHANGED,
    Intent.ACTION_MY_PACKAGE_REPLACED,
)

/**
 * ウィジェットの再描画やシステムイベントを受信するブロードキャストレシーバー。
 * REFRESH_ACTIONSの契機では描き直して次回を予約し、ACTION_WIDGET_RESCHEDULEでは予約だけをやり直す。
 */
class WidgetUpdateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val reschedulesOnly = action == ACTION_WIDGET_RESCHEDULE
        if (!reschedulesOnly && action !in REFRESH_ACTIONS) return
        val appContext = context.applicationContext

        runAsync {
            // 失敗しても受け口を落とさず、ログへ残す
            runLoggingFailure("ウィジェットの更新（$action）") {
                if (reschedulesOnly) {
                    rescheduleWidgetRefresh(appContext)
                } else {
                    refreshAllWidgets(appContext)
                }
            }
        }
    }
}
