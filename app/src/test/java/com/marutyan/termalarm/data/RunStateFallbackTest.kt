package com.marutyan.termalarm.data

import com.marutyan.termalarm.domain.StopwatchRunState
import com.marutyan.termalarm.domain.TimerRunState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 保存された状態の文字列を読み戻すときの扱いを確かめるテスト。
 * 知らない値で例外を出すと一覧や画面ごと開けなくなるため、鳴り出さない状態へ倒すことを固定する。
 */
class RunStateFallbackTest {

    @Test
    fun `タイマーの既知の状態はそのまま読む`() {
        assertEquals(TimerRunState.RUNNING, timerRunStateOf("RUNNING"))
        assertEquals(TimerRunState.PAUSED, timerRunStateOf("PAUSED"))
        assertEquals(TimerRunState.FINISHED, timerRunStateOf("FINISHED"))
    }

    @Test
    fun `タイマーの知らない状態は一時停止中として読む`() {
        assertEquals(TimerRunState.PAUSED, timerRunStateOf("SNOOZED"))
        assertEquals(TimerRunState.PAUSED, timerRunStateOf(""))
    }

    @Test
    fun `ストップウォッチの既知の状態はそのまま読む`() {
        assertEquals(StopwatchRunState.IDLE, stopwatchRunStateOf("IDLE"))
        assertEquals(StopwatchRunState.RUNNING, stopwatchRunStateOf("RUNNING"))
        assertEquals(StopwatchRunState.PAUSED, stopwatchRunStateOf("PAUSED"))
    }

    @Test
    fun `ストップウォッチの知らない状態は一時停止中として読む`() {
        assertEquals(StopwatchRunState.PAUSED, stopwatchRunStateOf("LAPPING"))
    }
}
