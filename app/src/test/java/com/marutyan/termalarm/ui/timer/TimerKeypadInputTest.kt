package com.marutyan.termalarm.ui.timer

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * タイマーの追加画面で、テンキーを押したときの入力の変わり方を確かめるテスト。
 * 画面から規則を切り出したときに、押し方ごとの結果が変わっていないことを固定する。
 */
class TimerKeypadInputTest {

    @Test
    fun `数字は右へ足していく`() {
        assertEquals("5", appendTimerDigit("", '5'))
        assertEquals("53", appendTimerDigit("5", '3'))
    }

    @Test
    fun `6桁に達したら数字を足さない`() {
        assertEquals("123456", appendTimerDigit("123456", '7'))
    }

    @Test
    fun `何も入れていないときの0は足さない`() {
        assertEquals("", appendTimerZero(""))
        assertEquals("", appendTimerDoubleZero(""))
    }

    @Test
    fun `数字の後の0と00は足す`() {
        assertEquals("50", appendTimerZero("5"))
        assertEquals("500", appendTimerDoubleZero("5"))
    }

    @Test
    fun `5桁のときの00は0を1つだけ足す`() {
        assertEquals("123450", appendTimerDoubleZero("12345"))
    }

    @Test
    fun `6桁に達したら0も足さない`() {
        assertEquals("123456", appendTimerZero("123456"))
        assertEquals("123456", appendTimerDoubleZero("123456"))
    }

    @Test
    fun `消すキーは最後の1桁を消し空なら何もしない`() {
        assertEquals("12", deleteLastTimerDigit("123"))
        assertEquals("", deleteLastTimerDigit(""))
    }
}
