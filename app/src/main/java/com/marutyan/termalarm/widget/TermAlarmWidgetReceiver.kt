package com.marutyan.termalarm.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * 時計ウィジェットをシステムへ登録するための受け口。
 * ウィジェットの追加・更新・削除はシステムがこの受け口へ知らせるため、マニフェストへ宣言する。
 *
 * 初回の描画と予約は onUpdate で行う。システムはウィジェットが置かれると、最初の1枚のときの ENABLED に続けて
 * 必ずそのウィジェットの UPDATE を送るため、onEnabled では何もしない。設定画面で決定したときも、設定画面が描き直しと予約を行う。
 */
class TermAlarmWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TermAlarmWidget()

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetUpdateScheduler.cancelRefresh(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // 描画のセッションが動いていると、親クラスの描き直しだけでは月日と次の鳴動が計算し直されないため、合図を先に送る
        WidgetRefreshSignal.notifyRefresh()
        // 親クラスがここで描き直す
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        // 親クラスが goAsync() を使い終えており、ここでは非同期の処理を待たせられない。
        // そのため自前の寿命を持つ WidgetUpdateReceiver へ明示的な Intent を送り、次回の予約だけを任せる
        context.sendBroadcast(
            Intent(context, WidgetUpdateReceiver::class.java).setAction(ACTION_WIDGET_RESCHEDULE)
        )
    }
}
