package com.marutyan.termalarm.ui.navigation

import android.app.Activity
import androidx.navigation.NavController
import com.marutyan.termalarm.ui.alarmlist.TermAlarmTab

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
 * タイマーの通知が付ける値は[TermAlarmTab.TIMER]の名前なので、それに合わせる。
 * "ALARM"は以前の版でホームを指していた値で、そのまま受け付ける。
 */
internal fun parseDeepLinkTab(name: String): DeepLinkTab? = when (name) {
    TermAlarmTab.TIMER.name -> DeepLinkTab.Tab(NavItem.TIMER)
    NavItem.STOPWATCH.name -> DeepLinkTab.Tab(NavItem.STOPWATCH)
    "ALARM", NavItem.TERMS.name -> DeepLinkTab.Tab(NavItem.TERMS)
    "SETTINGS" -> DeepLinkTab.Settings
    else -> null
}

/**
 * 起動Intentから開くタブを読み、読んだら消す。
 * 消さないと、画面を回転してActivityが作り直されるたびに同じタブへ移し直してしまう。
 * 編集シートを開くディープリンクがある場合は、ホームの上にシートを重ねるためタブは移らない。
 */
internal fun consumeDeepLinkTab(activity: Activity?): DeepLinkTab? {
    val intent = activity?.intent ?: return null
    val name = intent.getStringExtra(EXTRA_DEEPLINK_TAB) ?: return null
    intent.removeExtra(EXTRA_DEEPLINK_TAB)
    if (intent.hasExtra(EXTRA_DEEPLINK_ALARM_ID)) return null
    return parseDeepLinkTab(name)
}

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
 * 起動Intentから、開く編集シートの対象を読み、読んだら消す。
 * 値が-1なら新規作成、0以上ならそのidの編集。指定が無ければnull。
 */
internal fun consumeDeepLinkEditTarget(activity: Activity?): EditTarget? {
    val intent = activity?.intent ?: return null
    if (!intent.hasExtra(EXTRA_DEEPLINK_ALARM_ID)) return null
    val id = intent.getLongExtra(EXTRA_DEEPLINK_ALARM_ID, -1L)
    intent.removeExtra(EXTRA_DEEPLINK_ALARM_ID)
    return EditTarget(alarmId = id.takeIf { it >= 0 })
}
