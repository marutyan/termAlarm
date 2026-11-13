package com.marutyan.termalarm.stopwatch

/**
 * ストップウォッチまわりのコンポーネント間で共有する通知チャンネルID・通知IDの置き場所。
 * 同じ意味の値を複数箇所に書かないための共通契約(timer/TimerConstants.ktと同じ方針)。
 */

// 通知チャンネルID
const val STOPWATCH_NOTIFICATION_CHANNEL_ID = "stopwatch"

// 動作中(RUNNING)の間だけ表示し続けるフォアグラウンド通知のID。
// timer機能のTIMER_FOREGROUND_NOTIFICATION_ID(2001)と重複しない値にする
const val STOPWATCH_FOREGROUND_NOTIFICATION_ID = 2002

// 通知を押したときに画面を開くPendingIntentの番号。タイマーの通知(TIMER_CONTENT_REQUEST_CODE)と
// 同じ番号にすると、FLAG_UPDATE_CURRENTでextraを上書きし合い、開くタブが入れ替わるため分ける。
// アラームのid(1以上)とも重ならないよう負の値にする
const val STOPWATCH_CONTENT_REQUEST_CODE = -2002
