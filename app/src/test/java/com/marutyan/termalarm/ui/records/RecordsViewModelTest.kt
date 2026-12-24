package com.marutyan.termalarm.ui.records

import com.marutyan.termalarm.alarm.RingingOccurrence
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.FakeAlarmDao
import com.marutyan.termalarm.data.FakeRingRecordDao
import com.marutyan.termalarm.data.WakeRecordRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.RingingSession
import com.marutyan.termalarm.domain.StopMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
 * 週グラフ、日別一覧、平均と前の期間との差の表示と、進行中のセッション、同じ日の複数のターム、
 * 画面を開いたまま日付や時刻が進んだときの作り直しを検証する。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecordsViewModelTest {

    private val zone: ZoneId = ZoneId.systemDefault()

    // 金曜日。今週は 09-07（月）〜09-13（日）、先週は 08-31〜09-06
    private val friday = LocalDate.of(2026, 9, 11)

    private lateinit var wakeRecordRepository: WakeRecordRepository
    private lateinit var alarmRepository: AlarmRepository
    private lateinit var ringingOccurrence: MutableStateFlow<RingingOccurrence?>
    private lateinit var currentTime: MutableStateFlow<ZonedDateTime>
    private lateinit var viewModel: RecordsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        wakeRecordRepository = WakeRecordRepository(FakeRingRecordDao())
        alarmRepository = AlarmRepository(FakeAlarmDao())
        ringingOccurrence = MutableStateFlow(null)
        currentTime = MutableStateFlow(at(friday, 12, 0))
        viewModel = RecordsViewModel(
            wakeRecordRepository = wakeRecordRepository,
            alarmRepository = alarmRepository,
            ringingOccurrence = ringingOccurrence,
            currentTime = currentTime,
        ) { "H:mm" }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun at(date: LocalDate, hour: Int, minute: Int): ZonedDateTime =
        ZonedDateTime.of(date, LocalTime.of(hour, minute), zone)

    /**
     * startから5分おきに鳴ったセッションを1つ保存する。
     * patternの1文字が1回分で、Tは鳴動の1分後に押して止めた回、Aは放置した回を表す。
     */
    private suspend fun recordSession(
        date: LocalDate,
        pattern: String,
        alarmId: Long = 1L,
        start: LocalTime = LocalTime.of(7, 0),
    ) {
        val first = ZonedDateTime.of(date, start, zone)
        pattern.forEachIndexed { index, mark ->
            val scheduled = first.plusMinutes(5L * index)
            val stopped = mark == 'T'
            wakeRecordRepository.record(
                alarmId = alarmId,
                sessionStart = date.toEpochDay(),
                scheduledAt = scheduled.toInstant().toEpochMilli(),
                stoppedAt = if (stopped) scheduled.plusMinutes(1).toInstant().toEpochMilli() else null,
                stopMethod = if (stopped) StopMethod.TAP.name else StopMethod.AUTO_SILENCED.name,
                occurrenceIndex = index,
            )
        }
    }

    // 範囲とラベルだけを指定したタームを保存し、採番されたIDを返す
    private suspend fun addTerm(startMinutes: Int, endMinutes: Int, label: String = ""): Long =
        alarmRepository.add(
            AlarmSchedule(
                id = 0L,
                startMinutes = startMinutes,
                endMinutes = endMinutes,
                startIntervalMinutes = 5,
                endIntervalMinutes = 5,
                repeatDays = emptySet(),
                label = label,
                enabled = true,
            ),
        )

    // タームalarmIdの、ringingAtに鳴る予定だった回
    private fun occurrence(alarmId: Long, ringingAt: ZonedDateTime, isWakeCheck: Boolean = false) =
        RingingOccurrence(alarmId, ringingAt.toInstant().toEpochMilli(), isWakeCheck)

    // uiStateを購読し続け、最新の値をすぐ読めるようにする。購読は即時に進むディスパッチャで動かす
    private fun TestScope.startCollecting() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    @Test
    fun `今週の棒は起床した日を回数で、放置した日を警告色の放置で描き、鳴らなかった日と未来の日を分ける`() = runTest {
        recordSession(LocalDate.of(2026, 9, 7), "AAAAAAAAT") // 月: 9回目
        recordSession(LocalDate.of(2026, 9, 8), "AT") // 火: 2回目
        recordSession(LocalDate.of(2026, 9, 9), "TA") // 水: 止めた後に放置したので起床なし
        // 木: 鳴らなかった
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

        // 鳴ったのに起床とみなせなかった日は、警告色で最大の高さの「放置」
        val wednesday = bars[2]
        assertEquals("放置", wednesday.valueText)
        assertEquals(1f, wednesday.heightRatio, 0.0001f)
        assertTrue(wednesday.isDone)
        assertTrue(wednesday.isWarningColor)
        assertFalse(wednesday.isFuture)

        // 鳴らなかった過去の日は細線で、未来の日とは区別する
        val thursday = bars[3]
        assertEquals("", thursday.valueText)
        assertEquals(0.02f, thursday.heightRatio, 0.0001f)
        assertFalse(thursday.isDone)
        assertFalse(thursday.isFuture)
        assertFalse(thursday.isWarningColor)

        // 今日でまだ記録が無い日は点線
        val today = bars[4]
        assertEquals("…", today.valueText)
        assertEquals(0.3f, today.heightRatio, 0.0001f)
        assertTrue(today.isToday)
        assertFalse(today.isDone)
        assertFalse(today.isFuture)

        for (future in bars.subList(5, 7)) {
            assertEquals("", future.valueText)
            assertEquals(0.02f, future.heightRatio, 0.0001f)
            assertTrue(future.isFuture)
            assertFalse(future.isToday)
        }
    }

    @Test
    fun `日別一覧は新しい日から並び放置の日と9回目以上を見分ける`() = runTest {
        recordSession(LocalDate.of(2026, 9, 7), "AAAAAAAAT")
        recordSession(LocalDate.of(2026, 9, 8), "AT")
        recordSession(LocalDate.of(2026, 9, 9), "TA")
        startCollecting()

        val rows = viewModel.uiState.value.dailyRows
        assertEquals(listOf("09.09 水", "09.08 火", "09.07 月"), rows.map { it.dateText })
        assertEquals(listOf("放置", "2回目", "9回目"), rows.map { it.occurrenceText })
        // 所要時間は1回目の鳴動から止めた時刻まで。2回目なら5分後に鳴って1分後に止めたので6分
        assertEquals(listOf("—", "6分", "41分"), rows.map { it.durationText })
        assertEquals(listOf(false, false, true), rows.map { it.isWarningOccurrence })
        assertFalse(rows.any { it.isOngoing })
        // タームが見つからない記録には名前を出さない
        assertEquals(listOf(null, null, null), rows.map { it.termName })
    }

    @Test
    fun `平均と前の週との差は起床した日だけで求める`() = runTest {
        recordSession(LocalDate.of(2026, 9, 7), "AAAAAAAAT") // 9回目、41分
        recordSession(LocalDate.of(2026, 9, 8), "AT") // 2回目、6分
        recordSession(LocalDate.of(2026, 9, 9), "TA") // 起床なし。平均から除く
        recordSession(LocalDate.of(2026, 9, 4), "AAAT") // 先週: 4回目
        startCollecting()

        val state = viewModel.uiState.value
        assertFalse(state.isEmpty)
        assertEquals(5.5, state.averageOccurrence!!, 0.0001)
        assertEquals(23.5, state.averageDurationMinutes!!, 0.0001)
        assertEquals(1.5, state.averageOccurrenceDiff!!, 0.0001)
    }

    @Test
    fun `前の期間に実績が無ければ差を出さない`() = runTest {
        recordSession(LocalDate.of(2026, 9, 8), "AT")
        startCollecting()

        val state = viewModel.uiState.value
        assertEquals(2.0, state.averageOccurrence!!, 0.0001)
        assertNull(state.averageOccurrenceDiff)
    }

    @Test
    fun `直近30日では今日を含む30日分を集計し週の棒は今週のまま`() = runTest {
        recordSession(LocalDate.of(2026, 8, 12), "AAT") // 30日前。範囲の外で、前の30日の最終日
        recordSession(LocalDate.of(2026, 8, 13), "AAT") // 29日前。範囲の初日
        recordSession(LocalDate.of(2026, 9, 8), "AT")
        startCollecting()

        viewModel.selectPeriod(RecordsPeriod.LAST_30_DAYS)

        val state = viewModel.uiState.value
        assertEquals(RecordsPeriod.LAST_30_DAYS, state.selectedPeriod)
        assertEquals(listOf("09.08 火", "08.13 木"), state.dailyRows.map { it.dateText })
        assertEquals("09.07 – 09.13", state.weekDateRangeText)
        assertEquals("2", state.weeklyBars[1].valueText)
        // 前の30日（07-14〜08-12）には08-12の3回目がある。今の30日の平均は (3 + 2) / 2 = 2.5
        assertEquals(2.5, state.averageOccurrence!!, 0.0001)
        assertEquals(-0.5, state.averageOccurrenceDiff!!, 0.0001)
    }

    @Test
    fun `結果が決まっていないセッションは進行中と出し、平均から除き、鳴り止めば集計に入る`() = runTest {
        val termId = addTerm(startMinutes = 7 * 60, endMinutes = 9 * 60)
        recordSession(LocalDate.of(2026, 9, 7), "AAAT", alarmId = termId) // 月: 4回目
        recordSession(friday, "AT", alarmId = termId) // 今日: 2回目まで鳴った
        currentTime.value = at(friday, 8, 59)
        startCollecting()

        val during = viewModel.uiState.value
        val ongoingRow = during.dailyRows.first()
        assertEquals("09.11 金", ongoingRow.dateText)
        assertTrue(ongoingRow.isOngoing)
        assertEquals("進行中", ongoingRow.occurrenceText)
        assertEquals("—", ongoingRow.durationText)
        assertFalse(ongoingRow.isWarningOccurrence)
        assertEquals("7:00 – 9:00", ongoingRow.termName)
        // 今日の棒は結果が決まるまで点線
        assertEquals("…", during.weeklyBars[4].valueText)
        assertFalse(during.weeklyBars[4].isDone)
        assertTrue(during.weeklyBars[4].isOngoing)
        // 平均は月曜の4回目だけ
        assertEquals(4.0, during.averageOccurrence!!, 0.0001)

        // 範囲の終了時刻を過ぎても、このセッションの最後の回（9:00）が鳴っている間は進行中のまま
        currentTime.value = at(friday, 9, 30)
        ringingOccurrence.value = occurrence(termId, at(friday, 9, 0))
        assertTrue(viewModel.uiState.value.dailyRows.first().isOngoing)

        // 鳴り止んだら、最後の回の記録がまだ無くても結果が決まったものとして集計に入る
        ringingOccurrence.value = null

        val after = viewModel.uiState.value
        assertFalse(after.dailyRows.first().isOngoing)
        assertEquals("2回目", after.dailyRows.first().occurrenceText)
        assertEquals("2", after.weeklyBars[4].valueText)
        assertTrue(after.weeklyBars[4].isDone)
        assertEquals(3.0, after.averageOccurrence!!, 0.0001)
    }

    @Test
    fun `日をまたぐタームの前日のセッションが進行中なら、その日の棒に進行中の印を付ける`() = runTest {
        val termId = addTerm(startMinutes = 23 * 60, endMinutes = 60)
        val thursday = friday.minusDays(1)
        recordSession(thursday, "A", alarmId = termId, start = LocalTime.of(23, 0))
        currentTime.value = at(friday, 0, 30)
        startCollecting()

        val bars = viewModel.uiState.value.weeklyBars
        val thursdayBar = bars[3]
        assertTrue(thursdayBar.isOngoing)
        assertFalse(thursdayBar.isToday)
        assertFalse(thursdayBar.isDone)
        assertEquals("…", thursdayBar.valueText)
        // 今日はまだ記録が無いだけなので、進行中の印は付けない
        assertTrue(bars[4].isToday)
        assertFalse(bars[4].isOngoing)
        assertTrue(bars.filterIndexed { index, _ -> index != 3 }.none { it.isOngoing })
    }

    @Test
    fun `日をまたぐタームで翌日の0時30分に鳴っている回は前日のセッションを進行中にする`() = runTest {
        val termId = addTerm(startMinutes = 23 * 60, endMinutes = 60)
        val thursday = friday.minusDays(1)
        recordSession(thursday, "A", alarmId = termId, start = LocalTime.of(23, 0))
        // 範囲（木曜23:00〜金曜1:00）の後の1:30。0:30の回がまだ鳴り続けている
        currentTime.value = at(friday, 1, 30)
        ringingOccurrence.value = occurrence(termId, at(friday, 0, 30))
        startCollecting()

        assertTrue(viewModel.uiState.value.weeklyBars[3].isOngoing)
        assertEquals(
            RingingSession(termId, thursday),
            ringingSessionOf(ringingOccurrence.value, alarmRepository.observeAll().first().associateBy { it.id }, zone),
        )

        ringingOccurrence.value = null
        assertFalse(viewModel.uiState.value.weeklyBars[3].isOngoing)
    }

    @Test
    fun `二度寝チェックが鳴っているときは元のセッションを進行中にする`() = runTest {
        // 23:00〜23:50のターム。木曜のセッションの後、金曜0:05に二度寝チェックが鳴る
        val termId = addTerm(startMinutes = 23 * 60, endMinutes = 23 * 60 + 50)
        val thursday = friday.minusDays(1)
        recordSession(thursday, "AT", alarmId = termId, start = LocalTime.of(23, 0))
        currentTime.value = at(friday, 0, 5)
        ringingOccurrence.value = occurrence(termId, at(friday, 0, 5), isWakeCheck = true)
        startCollecting()

        assertTrue(viewModel.uiState.value.dailyRows.single().isOngoing)

        // 同じ時刻でも通常の回なら金曜のセッションの回なので、木曜のセッションは進行中にならない
        ringingOccurrence.value = occurrence(termId, at(friday, 0, 5), isWakeCheck = false)
        assertFalse(viewModel.uiState.value.dailyRows.single().isOngoing)
    }

    @Test
    fun `同じ日の複数のタームは両方数え、棒は開始が早いタームを出し、一覧にタームの名前を出す`() = runTest {
        val morningId = addTerm(startMinutes = 7 * 60, endMinutes = 9 * 60, label = "朝")
        val earlyId = addTerm(startMinutes = 6 * 60, endMinutes = 6 * 60 + 30)
        val tuesday = LocalDate.of(2026, 9, 8)
        recordSession(tuesday, "AAAT", alarmId = morningId, start = LocalTime.of(7, 0)) // 4回目
        recordSession(tuesday, "AT", alarmId = earlyId, start = LocalTime.of(6, 0)) // 2回目
        recordSession(LocalDate.of(2026, 9, 9), "AAAAAAT", alarmId = 99L) // 削除されたターム: 7回目
        startCollecting()

        val state = viewModel.uiState.value
        // 棒は範囲の開始が早い6:00のターム
        assertEquals("2", state.weeklyBars[1].valueText)
        // 平均は3つのセッションすべてが母数。(4 + 2 + 7) / 3
        assertEquals(13.0 / 3.0, state.averageOccurrence!!, 0.0001)

        val rows = state.dailyRows
        assertEquals(listOf("09.09 水", "09.08 火", "09.08 火"), rows.map { it.dateText })
        // 同じ日の中では開始が早いタームを先に置く。ラベルが空なら時刻の範囲、削除されたタームは名前なし
        assertEquals(listOf(null, "6:00 – 6:30", "朝"), rows.map { it.termName })
        assertEquals(listOf("7回目", "2回目", "4回目"), rows.map { it.occurrenceText })
    }

    @Test
    fun `画面を開いたまま日付が変わると今日と週の範囲を作り直す`() = runTest {
        val sunday = LocalDate.of(2026, 9, 13)
        currentTime.value = at(sunday, 12, 0)
        recordSession(sunday, "AAAAAAAAAAAAAAT") // 15回目。棒の高さは上限で止まる
        startCollecting()

        val before = viewModel.uiState.value
        assertEquals("09.07 – 09.13", before.weekDateRangeText)
        val sundayBar = before.weeklyBars[6]
        assertTrue(sundayBar.isToday)
        assertTrue(sundayBar.isDone)
        assertEquals("15", sundayBar.valueText)
        assertEquals(1f, sundayBar.heightRatio, 0.0001f)

        currentTime.value = at(sunday.plusDays(1), 0, 0)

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
    fun `currentTimeFlowは分が変わったときだけ秒を切り捨てた時刻を流す`() = runTest {
        val start = ZonedDateTime.of(LocalDate.of(2026, 9, 13), LocalTime.of(23, 59, 30), ZoneId.of("Asia/Tokyo"))
        // 仮想時間の経過分だけ進む時刻
        val now = { start.plus(Duration.ofMillis(testScheduler.currentTime)) }
        val emitted = mutableListOf<ZonedDateTime>()
        backgroundScope.launch { currentTimeFlow(now).collect { emitted.add(it) } }

        val minute2359 = start.withSecond(0)
        runCurrent()
        assertEquals(listOf(minute2359), emitted)

        advanceTimeBy(29_999)
        runCurrent()
        assertEquals(listOf(minute2359), emitted)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(minute2359, minute2359.plusMinutes(1)), emitted)
        assertEquals(LocalDate.of(2026, 9, 14), emitted.last().toLocalDate())

        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(listOf(minute2359, minute2359.plusMinutes(1), minute2359.plusMinutes(2)), emitted)
    }
}
