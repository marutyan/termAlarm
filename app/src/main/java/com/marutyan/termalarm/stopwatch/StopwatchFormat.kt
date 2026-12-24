package com.marutyan.termalarm.stopwatch

/**
 * ストップウォッチの経過時間(ミリ秒)を表示用の文字へ変える。Android非依存の純粋な整形処理。
 *
 * 通知と画面で書式が違う（今の仕様）。
 * - 通知: 秒まで。1時間未満は分を2桁にする（"00:42"）。1秒ごとの更新で足りるため1/100秒は出さない
 * - 画面: 1/100秒まで。1時間未満は分を1桁から出す（"0:42" と ".18"）。design/Stopwatch.dc.html に合わせる
 *
 * 時・分・秒への分け方と、1時間以上の形（"1:02:34"）は共通なので、ここにまとめて食い違いを防ぐ。
 */

// 経過時間を時・分・秒・1/100秒へ分けたもの。どの書式もこの分け方を使う
private data class StopwatchClockParts(
    val hours: Long,
    val minutes: Long,
    val seconds: Long,
    val centiseconds: Long,
)

// 負の値は0として扱う。1/100秒は切り捨てる
private fun clockPartsOf(millis: Long): StopwatchClockParts {
    val clamped = millis.coerceAtLeast(0L)
    return StopwatchClockParts(
        hours = clamped / 3_600_000L,
        minutes = (clamped % 3_600_000L) / 60_000L,
        seconds = (clamped % 60_000L) / 1000L,
        centiseconds = (clamped % 1000L) / 10L,
    )
}

// 時・分・秒の部分。1時間以上は "1:02:34"。1時間未満で分を2桁にするかは呼び出し側が決める
private fun StopwatchClockParts.clockText(padMinutes: Boolean): String = when {
    hours > 0 -> "%d:%02d:%02d".format(hours, minutes, seconds)
    padMinutes -> "%02d:%02d".format(minutes, seconds)
    else -> "%d:%02d".format(minutes, seconds)
}

/**
 * 通知に出す経過時間。秒までで、1時間未満は "00:42"、1時間以上は "1:02:34"。
 * 純正の通知に合わせ、1時間未満でも分を2桁で出す（桁数が変わると数字の位置が動いて読みにくい）。
 */
fun formatStopwatchNotificationTime(millis: Long): String =
    clockPartsOf(millis).clockText(padMinutes = true)

/**
 * 画面の大きな経過時間を、時分秒と1/100秒に分けて返す。分けるのは、文字の大きさと色を変えて描くため。
 * 1時間未満は「0:42」と「.18」、1時間以上は「1:23:45」と「.18」。
 */
fun formatStopwatchMain(millis: Long): Pair<String, String> {
    val parts = clockPartsOf(millis)
    return parts.clockText(padMinutes = false) to ".%02d".format(parts.centiseconds)
}

/**
 * ラップ一覧の各行に出す時間。大きな経過時間と同じ文字を1つにつなげた形
 * （1時間未満は「0:09.42」、1時間以上は「1:23:45.67」）。
 */
fun formatStopwatchLap(millis: Long): String {
    val (clock, centis) = formatStopwatchMain(millis)
    return clock + centis
}
