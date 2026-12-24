package com.marutyan.termalarm.ui.intent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 外部アプリから届くSET_ALARMの時刻を、範囲を確かめてから使うことを固定するテスト。
 */
class SetAlarmTimeTest {

    @Test
    fun `範囲内の時刻は0時からの経過分になる`() {
        assertEquals(0, setAlarmMinutesOfDay(0, 0))
        assertEquals(7 * 60 + 30, setAlarmMinutesOfDay(7, 30))
        assertEquals(23 * 60 + 59, setAlarmMinutesOfDay(23, 59))
    }

    @Test
    fun `範囲外の時刻は受け付けない`() {
        assertNull(setAlarmMinutesOfDay(24, 0))
        assertNull(setAlarmMinutesOfDay(-1, 0))
        assertNull(setAlarmMinutesOfDay(7, 60))
        assertNull(setAlarmMinutesOfDay(7, -1))
    }
}
