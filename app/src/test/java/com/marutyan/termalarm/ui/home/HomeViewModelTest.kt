package com.marutyan.termalarm.ui.home

import com.marutyan.termalarm.alarm.FakeScheduleStore
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.FakeAlarmDao
import com.marutyan.termalarm.domain.AlarmSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * HomeViewModelの単体テスト。
 * ターム一覧の購読と、有効/無効の切り替え操作を検証する。
 */
class HomeViewModelTest {

    private lateinit var dao: FakeAlarmDao
    private lateinit var repository: AlarmRepository
    private lateinit var store: FakeScheduleStore
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setUp() {
        dao = FakeAlarmDao()
        repository = AlarmRepository(dao)
        store = FakeScheduleStore(repository)
        viewModel = HomeViewModel(repository, store)
    }

    @Test
    fun `初期状態ではターム一覧が正しく取得できる`() = runTest {
        val schedule = AlarmSchedule(
            id = 1L,
            startMinutes = 7 * 60,
            endMinutes = 9 * 60,
            startIntervalMinutes = 5,
            endIntervalMinutes = 5,
            repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
            label = "朝のターム",
            enabled = true,
        )
        repository.add(schedule)

        val terms = viewModel.terms.first { it.isNotEmpty() }
        assertEquals(1, terms.size)
        assertEquals(schedule.label, terms[0].label)
        assertTrue(terms[0].enabled)
    }

    @Test
    fun `toggleEnabledで有効無効が更新される`() = runTest {
        val id = repository.add(
            AlarmSchedule(
                id = 0L,
                startMinutes = 7 * 60,
                endMinutes = 9 * 60,
                startIntervalMinutes = 5,
                endIntervalMinutes = 5,
                repeatDays = setOf(DayOfWeek.MONDAY),
                label = "",
                enabled = true,
            ),
        )
        val schedule = repository.getById(id)!!

        viewModel.toggleEnabled(schedule, false)

        val updated = repository.observeAll().first { list -> list.any { it.id == id && !it.enabled } }
        assertFalse(updated.first { it.id == id }.enabled)
    }

    @Test
    fun `通常アラームはターム一覧から除外される`() = runTest {
        val termSchedule = AlarmSchedule(
            id = 1L,
            startMinutes = 7 * 60,
            endMinutes = 9 * 60,
            startIntervalMinutes = 5,
            endIntervalMinutes = 5,
            repeatDays = setOf(DayOfWeek.MONDAY),
            label = "ターム",
            enabled = true,
        )
        val singleAlarmSchedule = AlarmSchedule(
            id = 2L,
            startMinutes = 8 * 60,
            endMinutes = 8 * 60,
            startIntervalMinutes = 5,
            endIntervalMinutes = 5,
            repeatDays = emptySet(),
            label = "通常アラーム",
            enabled = true,
        )
        repository.add(termSchedule)
        repository.add(singleAlarmSchedule)

        val terms = viewModel.terms.first { it.isNotEmpty() }
        assertEquals(1, terms.size)
        assertEquals(termSchedule.id, terms[0].id)
    }
    @Test
    fun `切り替えると保存だけでなく予約も入れ直される`() = runTest {
        val id = repository.add(
            AlarmSchedule(
                id = 0L,
                startMinutes = 7 * 60,
                endMinutes = 9 * 60,
                startIntervalMinutes = 5,
                endIntervalMinutes = 5,
                repeatDays = setOf(DayOfWeek.MONDAY),
                label = "",
                enabled = true,
            ),
        )
        val schedule = repository.getById(id)!!

        viewModel.toggleEnabled(schedule, false)
        repository.observeAll().first { list -> list.any { it.id == id && !it.enabled } }
        assertEquals(listOf(id), store.cancelled)
        assertEquals(emptyList<Long>(), store.rescheduled)

        viewModel.toggleEnabled(repository.getById(id)!!, true)
        repository.observeAll().first { list -> list.any { it.id == id && it.enabled } }
        assertEquals(listOf(id), store.rescheduled)
    }

    @Test
    fun `曜日を押すと保存され予約も入れ直される`() = runTest {
        val id = repository.add(
            AlarmSchedule(
                id = 0L,
                startMinutes = 7 * 60,
                endMinutes = 9 * 60,
                startIntervalMinutes = 5,
                endIntervalMinutes = 5,
                repeatDays = setOf(DayOfWeek.MONDAY),
                label = "",
                enabled = true,
            ),
        )

        viewModel.toggleDay(id, DayOfWeek.TUESDAY)
        repository.observeAll().first { list ->
            list.any { it.id == id && it.repeatDays == setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY) }
        }
        assertEquals(listOf(id), store.rescheduled)

        // 同じ曜日をもう一度押すと外れる（続けて操作したときの往復）
        viewModel.toggleDay(id, DayOfWeek.TUESDAY)
        repository.observeAll().first { list ->
            list.any { it.id == id && it.repeatDays == setOf(DayOfWeek.MONDAY) }
        }
        assertEquals(listOf(id, id), store.rescheduled)
    }

    @Test
    fun `曜日を押すと画面の古い行ではなく最新の行の曜日だけを書き換える`() = runTest {
        val id = repository.add(
            AlarmSchedule(
                id = 0L,
                startMinutes = 7 * 60,
                endMinutes = 9 * 60,
                startIntervalMinutes = 5,
                endIntervalMinutes = 5,
                repeatDays = setOf(DayOfWeek.MONDAY),
                label = "",
                enabled = true,
            ),
        )
        // 画面に出ている行より後に、自動オフと「タームを終了」が起きた
        val skipped = LocalDate.of(2026, 11, 16)
        repository.update(repository.getById(id)!!.copy(enabled = false, skippedSessionStart = skipped))

        viewModel.toggleDay(id, DayOfWeek.TUESDAY)
        val updated = repository.observeAll().first { list ->
            list.any { it.id == id && DayOfWeek.TUESDAY in it.repeatDays }
        }.first { it.id == id }

        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY), updated.repeatDays)
        assertFalse(updated.enabled)
        assertEquals(skipped, updated.skippedSessionStart)
    }

    @Test
    fun `曜日を続けて押しても両方が残る`() = runTest {
        val id = repository.add(
            AlarmSchedule(
                id = 0L,
                startMinutes = 7 * 60,
                endMinutes = 9 * 60,
                startIntervalMinutes = 5,
                endIntervalMinutes = 5,
                repeatDays = emptySet(),
                label = "",
                enabled = true,
            ),
        )

        viewModel.toggleDay(id, DayOfWeek.TUESDAY)
        viewModel.toggleDay(id, DayOfWeek.WEDNESDAY)
        repository.observeAll().first { list ->
            list.any { it.id == id && it.repeatDays == setOf(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY) }
        }
    }
}
