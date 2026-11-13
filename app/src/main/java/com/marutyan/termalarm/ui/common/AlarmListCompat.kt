package com.marutyan.termalarm.ui.alarmlist

/**
 * 起動時に開くタブの名前。タイマーの通知が[TIMER]の名前をIntentへ付け、ナビゲーションがそれを読む。
 * 通知の側がこのパッケージ名で参照しているため、置き場所と違うパッケージ名のまま残している。
 */
enum class TermAlarmTab {
    TIMER,
}
