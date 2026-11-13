package com.marutyan.termalarm.ui.common

import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 画面に並べる曜日の順(DAYS_MONDAY_FIRST)の単体テスト。
 */
class DayLabelsTest {

    @Test
    fun `月曜から日曜の順に並ぶ`() {
        val expected = listOf(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
            DayOfWeek.SATURDAY,
            DayOfWeek.SUNDAY,
        )
        assertEquals(expected, DAYS_MONDAY_FIRST)
    }

    @Test
    fun `7曜日を過不足なく含む`() {
        assertEquals(DayOfWeek.entries.toSet(), DAYS_MONDAY_FIRST.toSet())
        assertEquals(7, DAYS_MONDAY_FIRST.size)
    }
}
