package com.marutyan.termalarm.ui.navigation

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.saveable.Saver
import androidx.navigation.NavController
import com.marutyan.termalarm.MainActivity
import com.marutyan.termalarm.alarm.RingingOccurrence

/**
 * 下の帯のタブへ移る。どのタブから押しても同じ動きにするため、移り方をここへまとめる。
 * ホームより上を積み上げず、離れたタブの状態は残して戻ったときに復元する。
 */
internal fun NavController.navigateToTab(item: NavItem) {
    navigate(item.route) {
        popUpTo(NavItem.TERMS.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** 起動時のディープリンクで開く先。設定はタブではないため分けて持つ。 */
internal sealed interface DeepLinkTab {
    /** 下の帯のタブ。 */
    data class Tab(val item: NavItem) : DeepLinkTab

    /** 設定画面。 */
    data object Settings : DeepLinkTab
}

/**
 * [EXTRA_DEEPLINK_TAB]の値を開く先へ変える。知らない値はnullを返す。
 * タイマーとストップウォッチの通知は、開くタブの[NavItem]の名前を付ける。
 * "ALARM"は以前の版でホームを指していた値で、そのまま受け付ける。
 */
internal fun parseDeepLinkTab(name: String): DeepLinkTab? = when (name) {
    NavItem.TIMER.name -> DeepLinkTab.Tab(NavItem.TIMER)
    NavItem.STOPWATCH.name -> DeepLinkTab.Tab(NavItem.STOPWATCH)
    "ALARM", NavItem.TERMS.name -> DeepLinkTab.Tab(NavItem.TERMS)
    "SETTINGS" -> DeepLinkTab.Settings
    else -> null
}

/**
 * 起動時に開く先を、タブ名と、通常アラームの編集シートを開くかどうかから決める。
 * 通常アラームの編集シートはそのタブの上に開くため、タブ名より優先して通常アラームのタブへ移る。
 * 保存後にシートを閉じたとき、作ったアラームが並ぶ一覧に戻れるようにするため。
 */
internal fun deepLinkStartTab(tabName: String?, opensStandardAlarmEdit: Boolean): DeepLinkTab? = when {
    opensStandardAlarmEdit -> DeepLinkTab.Tab(NavItem.STANDARD_ALARM)
    tabName != null -> parseDeepLinkTab(tabName)
    else -> null
}

/**
 * 起動時のディープリンクで移る先を、まだ処理していないときだけ読む。処理済みなら[readTab]を呼ばずにnullを返す。
 * プロセスが作り直されると起動Intentはextraを含んだまま戻るため、extraを消すだけでは、
 * Activityを作り直すたびに同じタブへ移し直してしまう。処理したかどうかは呼び出し側が作り直しをまたいで残す。
 */
internal fun startDeepLinkTabOnce(alreadyHandled: Boolean, readTab: () -> DeepLinkTab?): DeepLinkTab? =
    if (alreadyHandled) null else readTab()

/**
 * 起動Intentから開くタブを読み、読んだら消す。
 * 消さないと、画面を回転してActivityが作り直されるたびに同じタブへ移し直してしまう。
 * 通常アラームの編集シートの指定は、開いた先のタブが[consumeDeepLinkEditTarget]で読んで消すため、ここでは消さない。
 */
internal fun consumeDeepLinkTab(activity: Activity?): DeepLinkTab? {
    val intent = activity?.intent ?: return null
    val name = intent.getStringExtra(EXTRA_DEEPLINK_TAB)
    intent.removeExtra(EXTRA_DEEPLINK_TAB)
    return deepLinkStartTab(name, opensStandardAlarmEdit = intent.hasExtra(EXTRA_DEEPLINK_STANDARD_ALARM_ID))
}

// 鳴動画面の「タームを終了」から来たときに、そのとき鳴っていた回の時刻と二度寝チェックかを渡すextra。
// 終えるセッションをその回から決めるため、また流れの途中でその回の鳴動画面を開かないために使う
private const val EXTRA_DEEPLINK_END_TERM_TRIGGER_AT_MILLIS =
    "com.marutyan.termalarm.ui.EXTRA_DEEPLINK_END_TERM_TRIGGER_AT_MILLIS"
private const val EXTRA_DEEPLINK_END_TERM_IS_WAKE_CHECK =
    "com.marutyan.termalarm.ui.EXTRA_DEEPLINK_END_TERM_IS_WAKE_CHECK"

/**
 * 鳴動画面の「タームを終了」から、アプリを開いて確認画面を出すIntentを組み立てる。
 * 鳴っている回も載せ、確認画面とミッションが、その回のセッションを終えられるようにする。
 */
internal fun endTermFlowIntent(context: Context, occurrence: RingingOccurrence): Intent =
    Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_DEEPLINK_END_TERM_ID, occurrence.alarmId)
        putExtra(EXTRA_DEEPLINK_END_TERM_TRIGGER_AT_MILLIS, occurrence.triggerAtMillis)
        putExtra(EXTRA_DEEPLINK_END_TERM_IS_WAKE_CHECK, occurrence.isWakeCheck)
    }

/**
 * 起動Intentから、タームを終了する流れを始めたときに鳴っていた回を読む。消さない。
 * 鳴動画面から来ていなければ(ホームのカードなど、回が載っていなければ)nullを返す。
 */
internal fun readEndTermFlowOccurrence(intent: Intent?): RingingOccurrence? {
    val id = intent?.getLongExtra(EXTRA_DEEPLINK_END_TERM_ID, -1L)?.takeIf { it >= 0 } ?: return null
    if (!intent.hasExtra(EXTRA_DEEPLINK_END_TERM_TRIGGER_AT_MILLIS)) return null
    return RingingOccurrence(
        alarmId = id,
        triggerAtMillis = intent.getLongExtra(EXTRA_DEEPLINK_END_TERM_TRIGGER_AT_MILLIS, 0L),
        isWakeCheck = intent.getBooleanExtra(EXTRA_DEEPLINK_END_TERM_IS_WAKE_CHECK, false),
    )
}

/**
 * [RingingOccurrence]を、回転をまたいで残せる数の並び(alarmId、時刻、二度寝チェックなら1)にする。
 * 確認画面とミッションへ渡す回と、MainActivityの目印を、作り直しで失わないために用いる。
 */
internal fun RingingOccurrence.toSavedState(): LongArray =
    longArrayOf(alarmId, triggerAtMillis, if (isWakeCheck) 1L else 0L)

/** [toSavedState]で残した数の並びから[RingingOccurrence]へ戻す。並びが足りなければnull */
internal fun ringingOccurrenceFromSavedState(saved: LongArray): RingingOccurrence? {
    if (saved.size < 3) return null
    return RingingOccurrence(alarmId = saved[0], triggerAtMillis = saved[1], isWakeCheck = saved[2] == 1L)
}

/** 画面の状態として[RingingOccurrence]を回転をまたいで残すための変換 */
internal val RingingOccurrenceSaver: Saver<RingingOccurrence?, LongArray> = Saver(
    save = { it?.toSavedState() },
    restore = { ringingOccurrenceFromSavedState(it) },
)

/**
 * 起動Intentから、ターム終了の確認を開く対象のidを読み、読んだら消す。指定が無ければnull。
 */
internal fun consumeDeepLinkEndTermId(activity: Activity?): Long? {
    val intent = activity?.intent ?: return null
    val id = intent.getLongExtra(EXTRA_DEEPLINK_END_TERM_ID, -1L)
    intent.removeExtra(EXTRA_DEEPLINK_END_TERM_ID)
    return id.takeIf { it >= 0 }
}

/**
 * 起動Intentから、通常アラームのタブで開く編集シートの対象を読み、読んだら消す。
 * 値が-1なら新規作成、0以上ならそのidの編集。指定が無ければnull。
 */
internal fun consumeDeepLinkEditTarget(activity: Activity?): EditTarget? {
    val intent = activity?.intent ?: return null
    if (!intent.hasExtra(EXTRA_DEEPLINK_STANDARD_ALARM_ID)) return null
    val id = intent.getLongExtra(EXTRA_DEEPLINK_STANDARD_ALARM_ID, -1L)
    intent.removeExtra(EXTRA_DEEPLINK_STANDARD_ALARM_ID)
    return EditTarget(alarmId = id.takeIf { it >= 0 })
}
