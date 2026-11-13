package com.marutyan.termalarm.ui.records

import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.FakeAlarmDao
import com.marutyan.termalarm.data.FakeRingRecordDao
import com.marutyan.termalarm.data.WakeRecordRepository
import com.marutyan.termalarm.domain.StopMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * RecordsViewModelの単体テスト。
 * 週グラフ、日別一覧、平均の差の今の表示を固定し、画面を開いたまま日付が変わったときに作り直されることを検証する。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecordsViewModelTest {

    private lateinit var wakeRecordRepository: WakeRecordRepository
    private lateinit var currentDate: MutableStateFlow<LocalDate>
    private lateinit var viewModel: RecordsViewModel

    // 木曜日。今週は 09-07（月）〜09-13（日）、先週は 08-31〜09-06
    private val thursday = LocalDate.of(2026, 9, 10)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        wakeRecordRepository = WakeRecordRepository(FakeRingRecordDao())
        currentDate = MutableStateFlow(thursday)
        viewModel = RecordsViewModel(wakeRecordRepository, AlarmRepository(FakeAlarmDao()), currentDate)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * 07:00から5分おきに鳴ったセッションを1つ保存する。
     * wakeIndexの回だけを鳴動の1分後に押して止め、それより前の回は放置したことにする。
     * wakeIndexがnullなら、ringCount回すべて放置したことにする。
     */
    private suspend fun recordSession(date: LocalDate, wakeIndex: Int?, ringCount: Int = (wakeIndex ?: 0) + 1) {
        val start = ZonedDateTime.of(date, LocalTime.of(7, 0), ZoneId.systemDefault())
        for (index in 0 until ringCount) {
            val scheduled = start.plusMinutes(5L * index)
            val woke = index == wakeIndex
            wakeRecordRepository.record(
                alarmId = 1L,
                sessionStart = date.toEpochDay(),
                scheduledAt = scheduled.toInstant().toEpochMilli(),
                stoppedAt = if (woke) scheduled.plusMinutes(1).toInstant().toEpochMilli() else null,
                stopMethod = if (woke) StopMethod.TAP.name else StopMethod.AUTO_SILENCED.name,
                occurrenceIndex = index,
            )
        }
    }

    // uiStateを購読し続け、最新の値をすぐ読めるようにする。購読は即時に進むディスパッチャで動かす
    private fun TestScope.startCollecting() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    @Test
    fun `今週の棒は記録のある過去の日を回数で描き9回目以上を警告色にする`() = runTest {
        recordSession(LocalDate.of(2026, 9, 7), wakeIndex = 8) // 月: 9回目
        recordSession(LocalDate.of(2026, 9, 8), wakeIndex = 1) // 火: 2回目
        recordSession(LocalDate.of(2026, 9, 9), wakeIndex = null, ringCount = 3) // 水: 全部放置
        startCollecting()

        val state = viewModel.uiState.value
        assertEquals("09.07 – 09.13", state.weekDateRangeText)
        val bars = state.weeklyBars
        assertEquals(listOf("月", "火", "水", "木", "金", "土", "日"), bars.map { it.dayOfWeekText })

        val monday = bars[0]
        assertEquals("9", monday.valueText)
        assertEquals(0.75f, monday.heightRatio, 0.0001f)
        assertTrue(monday.isDone)
        assertTrue(monday.isWarningColor)
        assertFalse(monday.isToday)

        val tuesday = bars[1]
        assertEquals("2", tuesday.valueText)
        assertEquals(2f / 12f, tuesday.heightRatio, 0.0001f)
        assertFalse(tuesday.isWarningColor)

        // 全部放置した過去の日は、未来の日と同じ細線
        val wednesday = bars[2]
        assertEquals("", wednesday.valueText)
        assertEquals(0.02f, wednesday.heightRatio, 0.0001f)
        assertFalse(wednesday.isDone)
        assertTrue(wednesday.isFuture)

        // 今日でまだ記録が無い日は点線
        val today = bars[3]
        assertEquals("…", today.valueText)
        assertEquals(0.3f, today.heightRatio, 0.0001f)
        assertTrue(today.isToday)
        assertFalse(today.isDone)
        assertFalse(today.isFuture)

        for (future in bars.subList(4, 7)) {
            assertEquals("", future.valueText)
            assertEquals(0.02f, future.heightRatio, 0.0001f)
            assertTrue(future.isFuture)
            assertFalse(future.isToday)
        }
    }

    @Test
    fun `日別一覧は新しい日から並び放置の日と9回目以上を見分ける`() = runTest {
        recordSession(LocalDate.of(2026, 9, 7), wakeIndex = 8)
        recordSession(LocalDate.of(2026, 9, 8), wakeIndex = 1)
        recordSession(LocalDate.of(2026, 9, 9), wakeIndex = null, ringCount = 3)
        startCollecting()

        val rows = viewModel.uiState.value.dailyRows
        assertEquals(listOf("09.09 水", "09.08 火", "09.07 月"), rows.map { it.dateText })
        assertEquals(listOf("放置", "2回目", "9回目"), rows.map { it.occurrenceText })
        // 所要時間は1回目の鳴動から止めた時刻まで。2回目なら5分後に鳴って1分後に止めたので6分
        assertEquals(listOf("—", "6分", "41分"), rows.map { it.durationText })
        assertEquals(listOf(false, false, true), rows.map { it.isWarningOccurrence })
        assertFalse(rows.any { it.isOngoing })
    }

    @Test
    fun `平均と前の週との差は起床した日だけで求める`() = runTest {
        recordSession(LocalDate.of(2026, 9, 7), wakeIndex = 8) // 9回目、41分
        recordSession(LocalDate.of(2026, 9, 8), wakeIndex = 1) // 2回目、6分
        recordSession(LocalDate.of(2026, 9, 9), wakeIndex = null, ringCount = 3) // 平均から除く
        recordSession(LocalDate.of(2026, 9, 4), wakeIndex = 3) // 先週: 4回目
        startCollecting()

        val state = viewModel.uiState.value
        assertFalse(state.isEmpty)
        assertEquals(5.5, state.averageOccurrence!!, 0.0001)
        assertEquals(23.5, state.averageDurationMinutes!!, 0.0001)
        assertEquals(1.5, state.averageOccurrenceDiff!!, 0.0001)
    }

    @Test
    fun `前の期間に実績が無ければ差を出さない`() = runTest {
        recordSession(LocalDate.of(2026, 9, 8), wakeIndex = 1)
        startCollecting()

        val state = viewModel.uiState.value
        assertEquals(2.0, state.averageOccurrence!!, 0.0001)
        assertNull(state.averageOccurrenceDiff)
    }

    @Test
    fun `直近30日では今日を含む30日分を集計し週の棒は今週のまま`() = runTest {
        recordSession(LocalDate.of(2026, 8, 11), wakeIndex = 2) // 30日前。範囲の外で、前の30日の最終日
        recordSession(LocalDate.of(2026, 8, 12), wakeIndex = 2) // 29日前。範囲の初日
        recordSession(LocalDate.of(2026, 9, 8), wakeIndex = 1)
        startCollecting()

        viewModel.selectPeriod(RecordsPeriod.LAST_30_DAYS)

        val state = viewModel.uiState.value
        assertEquals(RecordsPeriod.LAST_30_DAYS, state.selectedPeriod)
        assertEquals(listOf("09.08 火", "08.12 水"), state.dailyRows.map { it.dateText })
        assertEquals("09.07 – 09.13", state.weekDateRangeText)
        assertEquals("2", state.weeklyBars[1].valueText)
        // 前の30日（07-13〜08-11）には08-11の3回目がある。今の30日の平均は (3 + 2) / 2 = 2.5
        assertEquals(2.5, state.averageOccurrence!!, 0.0001)
        assertEquals(-0.5, state.averageOccurrenceDiff!!, 0.0001)
    }

    @Test
    fun `画面を開いたまま日付が変わると今日と週の範囲を作り直す`() = runTest {
        val sunday = LocalDate.of(2026, 9, 13)
        currentDate.value = sunday
        recordSession(sunday, wakeIndex = 14) // 15回目。棒の高さは上限で止まる
        startCollecting()

        val before = viewModel.uiState.value
        assertEquals("09.07 – 09.13", before.weekDateRangeText)
        val sundayBar = before.weeklyBars[6]
        assertTrue(sundayBar.isToday)
        assertTrue(sundayBar.isDone)
        assertEquals("15", sundayBar.valueText)
        assertEquals(1f, sundayBar.heightRatio, 0.0001f)

        currentDate.value = sunday.plusDays(1)

        val after = viewModel.uiState.value
        assertEquals("09.14 – 09.20", after.weekDateRangeText)
        assertTrue(after.weeklyBars[0].isToday)
        assertEquals("…", after.weeklyBars[0].valueText)
        assertTrue(after.weeklyBars.none { it.isDone })
        // 前の日曜は今週の集計から外れる
        assertTrue(after.isEmpty)
        assertNull(after.averageOccurrence)
    }

    @Test
    fun `currentDateFlowは0時を越えたときだけ新しい日付を流す`() = runTest {
        val start = ZonedDateTime.of(LocalDate.of(2026, 9, 13), LocalTime.of(23, 59), ZoneId.of("Asia/Tokyo"))
        // 仮想時間の経過分だけ進む時刻
        val now = { start.plus(Duration.ofMillis(testScheduler.currentTime)) }
        val emitted = mutableListOf<LocalDate>()
        backgroundScope.launch { currentDateFlow(now).collect { emitted.add(it) } }

        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 9, 13)), emitted)

        advanceTimeBy(59_999)
        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 9, 13)), emitted)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 9, 13), LocalDate.of(2026, 9, 14)), emitted)

        advanceTimeBy(Duration.ofDays(1).toMillis())
        runCurrent()
        assertEquals(
            listOf(LocalDate.of(2026, 9, 13), LocalDate.of(2026, 9, 14), LocalDate.of(2026, 9, 15)),
            emitted,
        )
    }
}
