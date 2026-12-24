package com.marutyan.termalarm.ui.timer

/**
 * タイマーの追加画面で、テンキーの押下に応じて入力中の数字列を変える規則。
 *
 * 数字列は電子レンジと同じく右から詰まり、6桁を「時・分・秒」の2桁ずつとして読む。
 * 画面(TimerAddScreen)から切り離し、押し方ごとの結果を単体テストで確かめられるようにする。
 */

/** 入力できる桁数。時・分・秒の2桁ずつ。 */
internal const val TIMER_INPUT_MAX_DIGITS = 6

/** 1〜9のキー。6桁に達していれば何もしない。 */
internal fun appendTimerDigit(input: String, digit: Char): String =
    if (input.length < TIMER_INPUT_MAX_DIGITS) input + digit else input

/**
 * 「0」のキー。まだ何も入れていないときは何もしない。先頭の0は値を変えず、桁だけを使ってしまうため。
 * 6桁に達していても何もしない。
 */
internal fun appendTimerZero(input: String): String =
    if (input.isNotEmpty() && input.length < TIMER_INPUT_MAX_DIGITS) input + '0' else input

/** 「00」のキー。「0」を2回押したのと同じ。5桁のときは0を1つだけ足す。 */
internal fun appendTimerDoubleZero(input: String): String =
    appendTimerZero(appendTimerZero(input))

/** 消すキー。最後の1桁を消す。空なら何もしない。 */
internal fun deleteLastTimerDigit(input: String): String = input.dropLast(1)
