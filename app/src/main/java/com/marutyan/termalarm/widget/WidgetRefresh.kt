package com.marutyan.termalarm.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * ウィジェットの処理がログへ書くときのタグ。失敗の記録をまとめて探せるよう、パッケージ内で共有する。
 */
internal const val WIDGET_LOG_TAG = "TermAlarmWidget"

/**
 * 失敗しても続けてよい処理を実行し、失敗したらログへ残してnullを返す関数。
 * 描き直しや予約の失敗でアプリを落とさず、後から原因を追えるようにするために用いる。
 * 取り消し（CancellationException）は呼び出し元のコルーチンを止めるために必要なので、握り潰さずに投げ直す。
 */
internal inline fun <T> runLoggingFailure(action: String, block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w(WIDGET_LOG_TAG, "${action}に失敗した", e)
    null
}

/**
 * 動いている描画のセッションへ、月日と次の鳴動を計算し直すよう知らせる合図。
 *
 * Glance 1.2.0 では、セッションが動いている間に update()/updateAll() を呼んでも provideGlance は呼ばれない。
 * 保存した見た目の設定が変わっていなければ再構成もされないため、0:00 や鳴動の直後に描き直しても古い月日が残る。
 * 描き直す経路でこの値を進め、構成の中で読むことで、設定が同じでも計算し直させる。
 * 同じプロセスの中だけで使う一時的な値で、保存はしない。
 */
internal object WidgetRefreshSignal {
    private val mutableCount = MutableStateFlow(0L)

    /** 描き直しを求められた回数。値そのものに意味は無く、変わったことだけを使う */
    val count: StateFlow<Long> = mutableCount.asStateFlow()

    /** 動いているセッションへ計算し直しを求める */
    fun notifyRefresh() {
        mutableCount.update { it + 1 }
    }
}

/**
 * ホーム画面に置かれたウィジェットがあるかを返す関数。
 * 1枚も無いときは描き直しも予約も要らないため、各経路の最初に確かめる。
 */
private suspend fun hasWidgets(context: Context): Boolean =
    GlanceAppWidgetManager(context).getGlanceIds(TermAlarmWidget::class.java).isNotEmpty()

/**
 * 全てのウィジェットを描き直し、次の描き直し（次の 0:00 か次の鳴動の直後）を予約する関数。
 * 日付の切り替わり、鳴動の終了、端末の時刻の変更、タームの変更など、表示が変わりうる契機から呼ぶ。
 * ウィジェットが1枚も無ければ、残った予約を取り消すだけにする。
 */
internal suspend fun refreshAllWidgets(context: Context) {
    if (!hasWidgets(context)) {
        WidgetUpdateScheduler.cancelRefresh(context)
        return
    }
    // 予約に失敗しても、今の描き直しは行う
    runLoggingFailure("次の描き直しの予約") { WidgetUpdateScheduler.scheduleNextRefresh(context) }
    WidgetRefreshSignal.notifyRefresh()
    runLoggingFailure("ウィジェットの描き直し") { TermAlarmWidget().updateAll(context) }
}

/**
 * 描き直しはせず、次の描き直しの予約だけをやり直す関数。
 * システムの定期更新では GlanceAppWidgetReceiver がすでに描き直しているため、二重に描かないように分けている。
 * ウィジェットが1枚も無ければ、残った予約を取り消す。
 */
internal suspend fun rescheduleWidgetRefresh(context: Context) {
    if (!hasWidgets(context)) {
        WidgetUpdateScheduler.cancelRefresh(context)
        return
    }
    WidgetUpdateScheduler.scheduleNextRefresh(context)
}
