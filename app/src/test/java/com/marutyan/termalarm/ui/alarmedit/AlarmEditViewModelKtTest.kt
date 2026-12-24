package com.marutyan.termalarm.ui.alarmedit

import com.marutyan.termalarm.alarm.FakeScheduleStore
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.FakeAlarmDao
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.ChallengeLevel
import com.marutyan.termalarm.domain.ChallengeTiming
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AlarmEditViewModelKtTest {

    private lateinit var repository: AlarmRepository
    private lateinit var store: FakeScheduleStore

    @Before
    fun setUp() {
        repository = AlarmRepository(FakeAlarmDao())
        store = FakeScheduleStore(repository)
    }

    // ViewModelの処理は別のスレッドで進むため、条件が満たされるまで実時間で待つ
    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "5秒待っても条件を満たさなかった" }
            Thread.sleep(10)
        }
    }

    // 7:00〜9:00・5分間隔・月曜のターム
    private fun term(): AlarmSchedule = AlarmSchedule(
        id = 0L,
        startMinutes = 7 * 60,
        endMinutes = 9 * 60,
        startIntervalMinutes = 5,
        endIntervalMinutes = 5,
        repeatDays = setOf(DayOfWeek.MONDAY),
        label = "",
        enabled = true,
    )

    private fun openLoaded(id: Long): AlarmEditViewModel {
        val viewModel = AlarmEditViewModel(repository, store, alarmId = id)
        waitUntil { !viewModel.uiState.isLoading }
        return viewModel
    }

    @Test
    fun `鳴動が1回になる間隔はエラーになり保存されない`() = runBlocking {
        val viewModel = AlarmEditViewModel(repository, store, alarmId = null)
        // 7:00〜8:00を90分間隔にすると、7:00の1回しか鳴らない
        viewModel.setEndMinutes(8 * 60)
        viewModel.setInterval(isVariable = false, startInterval = 90, endInterval = 90)
        assertEquals(AlarmEditValidationError.INTERVAL_TOO_LARGE, viewModel.uiState.validationError)

        viewModel.save()
        Thread.sleep(100)
        assertFalse(viewModel.uiState.isSaved)
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `保存を素早く2回押しても新規のタームは1件だけできる`() = runBlocking {
        val viewModel = AlarmEditViewModel(repository, store, alarmId = null)
        viewModel.save()
        viewModel.save()
        waitUntil { viewModel.uiState.isSaved }
        // 2回目の保存が遅れて走っていないことを確かめるため、少し待ってから数える
        Thread.sleep(100)

        val saved = repository.observeAll().first()
        assertEquals(1, saved.size)
        // 保存と一緒に予約も入る
        assertEquals(listOf(saved.single().id), store.rescheduled)
    }

    @Test
    fun `タームの開始と終了を同じ時刻にするとエラーになり通常アラームへ変わらない`() = runBlocking {
        val id = repository.add(term())
        val viewModel = openLoaded(id)

        viewModel.setEndMinutes(7 * 60)
        assertEquals(AlarmEditValidationError.SAME_START_AND_END, viewModel.uiState.validationError)

        viewModel.save()
        Thread.sleep(100)
        assertFalse(viewModel.uiState.isSaved)
        assertEquals(9 * 60, repository.getById(id)!!.endMinutes)
        assertTrue(store.rescheduled.isEmpty())
    }

    @Test
    fun `編集中に起きた自動オフとタームの終了を保存で元に戻さない`() = runBlocking {
        val id = repository.add(term())
        val viewModel = openLoaded(id)

        // シートを開いている間に、別の場所でオフになり、今日のタームも終了された
        val skipped = LocalDate.of(2026, 11, 16)
        repository.update(repository.getById(id)!!.copy(enabled = false, skippedSessionStart = skipped))

        viewModel.setLabel("朝")
        viewModel.save()
        waitUntil { viewModel.uiState.isSaved }

        val saved = repository.getById(id)!!
        assertEquals("朝", saved.label)
        assertFalse(saved.enabled)
        assertEquals(skipped, saved.skippedSessionStart)
        // オフのまま保存したので予約は取り消される
        assertEquals(listOf(id), store.cancelled)
    }

    @Test
    fun `シートで切り替えた有効無効は保存される`() = runBlocking {
        val id = repository.add(term())
        val viewModel = openLoaded(id)

        viewModel.setEnabled(false)
        viewModel.save()
        waitUntil { viewModel.uiState.isSaved }

        assertFalse(repository.getById(id)!!.enabled)
    }

    @Test
    fun `新規のシートは初期値から変えたときだけ変更ありになる`() {
        val viewModel = AlarmEditViewModel(repository, store, alarmId = null)
        assertFalse(viewModel.hasUnsavedChanges)

        viewModel.setLabel("朝")
        assertTrue(viewModel.hasUnsavedChanges)

        // 元の値へ戻せば、閉じても失うものが無いので確認は要らない
        viewModel.setLabel("")
        assertFalse(viewModel.hasUnsavedChanges)
    }

    @Test
    fun `保存しても結果が変わらない操作は変更に数えない`() {
        val viewModel = AlarmEditViewModel(repository, store, alarmId = null)
        // 等間隔5分から、はじめもおわりも5分の加速へ変えても、保存される間隔は同じ
        viewModel.setInterval(isVariable = true, startInterval = 5, endInterval = 5)
        assertFalse(viewModel.hasUnsavedChanges)

        viewModel.setInterval(isVariable = true, startInterval = 10, endInterval = 3)
        assertTrue(viewModel.hasUnsavedChanges)
    }

    @Test
    fun `既存のタームは保存済みの内容と比べて変更を判断する`() = runBlocking {
        val id = repository.add(term().copy(label = "朝", wakeCheck = true))
        val viewModel = openLoaded(id)
        // 読み込んだ値は新規の初期値と違うが、保存済みの内容と同じなので変更なし
        assertFalse(viewModel.hasUnsavedChanges)

        viewModel.toggleDay(DayOfWeek.TUESDAY)
        assertTrue(viewModel.hasUnsavedChanges)
        viewModel.toggleDay(DayOfWeek.TUESDAY)
        assertFalse(viewModel.hasUnsavedChanges)

        viewModel.setEnabled(false)
        assertTrue(viewModel.hasUnsavedChanges)
    }

    @Test
    fun `保存の後は変更なしとして扱う`() = runBlocking {
        val id = repository.add(term())
        val viewModel = openLoaded(id)
        viewModel.setLabel("朝")
        viewModel.save()
        waitUntil { viewModel.uiState.isSaved }
        assertFalse(viewModel.hasUnsavedChanges)
    }

    @Test
    fun `開いたタームが削除されていたらシートを閉じる`() {
        val viewModel = AlarmEditViewModel(repository, store, alarmId = 999L)
        waitUntil { !viewModel.uiState.isLoading }
        assertTrue(viewModel.uiState.isDeleted)
    }

    @Test
    fun `削除すると予約も取り消される`() = runBlocking {
        val id = repository.add(term())
        val viewModel = openLoaded(id)

        viewModel.delete()
        waitUntil { viewModel.uiState.isDeleted }

        assertNull(repository.getById(id))
        assertEquals(listOf(id), store.cancelled)
        assertEquals(listOf(id), store.deleted)
    }

    @Test
    fun `他の間隔は1から120分だけを受け付け範囲外を別の値へ置き換えない`() {
        assertNull(parseCustomIntervalMinutes(""))
        assertNull(parseCustomIntervalMinutes("0"))
        assertNull(parseCustomIntervalMinutes("121"))
        assertNull(parseCustomIntervalMinutes("500"))
        // Intに収まらない値
        assertNull(parseCustomIntervalMinutes("99999999999"))
        assertEquals(1, parseCustomIntervalMinutes("1"))
        assertEquals(120, parseCustomIntervalMinutes("120"))
    }

    @Test
    fun `AlarmEditUiStateからAlarmScheduleへの変換が正しく値を受け渡す`() {
        val state = AlarmEditUiState(
            id = 42L,
            startMinutes = 420,
            endMinutes = 480,
            startIntervalMinutes = 10,
            endIntervalMinutes = 10,
            repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
            label = "起床",
            enabled = true,
            challengeTiming = ChallengeTiming.END_ONLY,
            challenge = ChallengeLevel.HARD,
            wakeCheck = true,
        )
        val schedule = state.toSchedule(existingSkippedSessionStart = null)

        assertEquals(42L, schedule.id)
        assertEquals(420, schedule.startMinutes)
        assertEquals(480, schedule.endMinutes)
        assertEquals(10, schedule.startIntervalMinutes)
        assertEquals(10, schedule.endIntervalMinutes)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), schedule.repeatDays)
        assertEquals("起床", schedule.label)
        assertTrue(schedule.enabled)
        assertEquals(ChallengeTiming.END_ONLY, schedule.challengeTiming)
        assertEquals(ChallengeLevel.HARD, schedule.challenge)
        assertTrue(schedule.wakeCheck)
    }

    @Test
    fun `加速設定時の開始間隔と終了間隔がAlarmScheduleに反映される`() {
        val state = AlarmEditUiState(
            id = 1L,
            startMinutes = 420,
            endMinutes = 540,
            isVariableInterval = true,
            startIntervalMinutes = 10,
            endIntervalMinutes = 3,
            repeatDays = emptySet(),
            label = "加速テスト",
            enabled = true,
        )
        val schedule = state.toSchedule(existingSkippedSessionStart = null)

        assertEquals(10, schedule.startIntervalMinutes)
        assertEquals(3, schedule.endIntervalMinutes)
    }

    @Test
    fun `等間隔設定時は終了間隔が開始間隔と同じ値になる`() {
        val state = AlarmEditUiState(
            id = 1L,
            startMinutes = 420,
            endMinutes = 540,
            isVariableInterval = false,
            startIntervalMinutes = 15,
            endIntervalMinutes = 5, // isVariableIntervalがfalseなら無視されて15になる
            repeatDays = emptySet(),
            label = "等間隔テスト",
            enabled = true,
        )
        val schedule = state.toSchedule(existingSkippedSessionStart = null)

        assertEquals(15, schedule.startIntervalMinutes)
        assertEquals(15, schedule.endIntervalMinutes)
    }

    @Test
    fun `新規作成時のIDが0になる`() {
        val state = AlarmEditUiState(id = null)
        val schedule = state.toSchedule(existingSkippedSessionStart = null)
        assertEquals(0L, schedule.id)
    }

    @Test
    fun `鳴動時刻のプレビュー文字列が1行で省略される`() {
        val times = listOf(
            "7:00", "7:10", "7:19", "7:27", "7:34",
            "7:40", "7:45", "7:50", "7:54", "7:58", "8:00",
        )
        val preview = formatOccurrenceTimesPreview(times)
        assertEquals("7:00, 7:10, 7:19, 7:27 … 8:00", preview)
        assertEquals(1, preview.lines().size)
    }

    // 時刻の行の幅の決め方を確かめるための値(px)。行全体320、スイッチと隙間60、時刻1つの余白8、隙間9、「–」10
    private fun arrange(start: Float, end: Float?) = chooseEditTimeRowArrangement(
        availableWidth = 320f,
        switchWidth = 60f,
        startWidthAtBase = start,
        endWidthAtBase = end,
        dashWidth = 10f,
        timePadding = 8f,
        rangeGap = 9f,
    )

    @Test
    fun `標準の文字で入るときは時刻を縮めない`() {
        // 範囲は90+90+余白16+隙間18+「–」10=224で、スイッチを除いた260に入る。大きくはしない
        assertEquals(EditTimeRowArrangement(40f, endOnNextLine = false), arrange(90f, 90f))
    }

    @Test
    fun `入らないときはスイッチを同じ行に残したまま時刻を縮める`() {
        // 標準の大きさで幅360の時刻を、260から固定の幅44を除いた216へ収めると、40×216÷360=24sp
        assertEquals(EditTimeRowArrangement(24f, endOnNextLine = false), arrange(180f, 180f))
    }

    @Test
    fun `下限の半分まで縮めても入らないときだけ終了時刻を次の行へ送る`() {
        // 1行に並べるには10.8spが要り、下限20spを下回る。
        // 1行目は「開始 –」で40×233÷400=23.3→23sp、2行目は終了時刻だけで40×312÷400=31.2→31sp。小さい方へ揃える
        assertEquals(EditTimeRowArrangement(23f, endOnNextLine = true), arrange(400f, 400f))
    }

    @Test
    fun `通常アラームは時刻1つをスイッチの横に収まるまで縮める`() {
        // 40×(260−8)÷400=25.2→25sp
        assertEquals(EditTimeRowArrangement(25f, endOnNextLine = false), arrange(400f, null))
    }

    @Test
    fun `時刻の大きさは0点5sp刻みで切り下げ下限を下回ればnullを返す`() {
        assertEquals(23f, fitEditTimeFontSize(availableWidth = 233f, scalableWidthAtBase = 400f, fixedWidth = 0f))
        assertEquals(20f, fitEditTimeFontSize(availableWidth = 200f, scalableWidthAtBase = 400f, fixedWidth = 0f))
        assertNull(fitEditTimeFontSize(availableWidth = 199f, scalableWidthAtBase = 400f, fixedWidth = 0f))
    }

    @Test
    fun `2つの要素は合計と隙間が幅に入るときだけ横に並べる`() {
        // 100・隙間14・150で合計264
        assertTrue(fitsSideBySide(firstWidth = 100, secondWidth = 150, gap = 14, availableWidth = 300))
        assertTrue(fitsSideBySide(firstWidth = 100, secondWidth = 150, gap = 14, availableWidth = 264))
        // 1でも足りなければ、設定行では値を下の行へ回し、ダイアログのボタンは縦に積む
        assertFalse(fitsSideBySide(firstWidth = 100, secondWidth = 150, gap = 14, availableWidth = 263))
    }

    @Test
    fun `isSingleAlarmがtrueのとき開始と終了が同値でAlarmScheduleに変換される`() {
        val state = AlarmEditUiState(
            id = 1L,
            startMinutes = 12 * 60 + 30,
            endMinutes = 12 * 60 + 30,
            isSingleAlarm = true,
            label = "昼寝",
            enabled = true,
        )
        val schedule = state.toSchedule(existingSkippedSessionStart = null)
        assertEquals(schedule.startMinutes, schedule.endMinutes)
        assertEquals(12 * 60 + 30, schedule.startMinutes)
        assertTrue(state.isSingleAlarm)
    }
}
