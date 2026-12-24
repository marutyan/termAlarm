package com.marutyan.termalarm.ui.skipgame

import com.marutyan.termalarm.alarm.FakeScheduleStore
import com.marutyan.termalarm.alarm.RingingOccurrence
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.FakeAlarmDao
import com.marutyan.termalarm.data.FakeAppSettingsDao
import com.marutyan.termalarm.data.SettingsRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.AppSettings
import com.marutyan.termalarm.domain.ChallengeLevel
import com.marutyan.termalarm.domain.ChallengeTiming
import com.marutyan.termalarm.domain.GameQuestion
import com.marutyan.termalarm.domain.GameType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

// 端末の時刻形式はJVMのテストでは取り出せないため、固定の形式を渡す
private const val TEST_TIME_PATTERN = "H:mm"

/**
 * SkipGameViewModelの単体テスト。
 * 出題数の導出、複数問題の解答進行、不正解時の再試行、およびセンサー有無による出題フィルタリングを検証する。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SkipGameViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var alarmDao: FakeAlarmDao
    private lateinit var alarmRepository: AlarmRepository
    private lateinit var settingsDao: FakeAppSettingsDao
    private lateinit var settingsRepository: SettingsRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        // 最後に出した種類はプロセス内で引き継ぐため、前のテストの出題が次のテストの1問目に影響しないよう消す
        SkipGameViewModel.lastQuestionType = null
        alarmDao = FakeAlarmDao()
        alarmRepository = AlarmRepository(alarmDao)
        settingsDao = FakeAppSettingsDao()
        settingsRepository = SettingsRepository(settingsDao)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `EASY設定では出題数が1問になる`() = runTest {
        val schedule = AlarmSchedule(
            id = 1L,
            startMinutes = 420,
            endMinutes = 480,
            startIntervalMinutes = 10,
            endIntervalMinutes = 10,
            repeatDays = setOf(DayOfWeek.MONDAY),
            label = "起床",
            enabled = true,
            challengeTiming = ChallengeTiming.EVERY_TIME,
            challenge = ChallengeLevel.EASY,
        )
        val id = alarmRepository.add(schedule)

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = 0,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()

        val state = viewModel.uiState
        assertFalse(state.isLoading)
        assertEquals(1, state.totalQuestions)
        assertEquals(0, state.currentQuestionIndex)
        assertNotNull(state.question)
    }

    @Test
    fun `HARD設定の最終回では出題数が3問になる`() = runTest {
        val schedule = AlarmSchedule(
            id = 2L,
            startMinutes = 420,
            endMinutes = 450,
            startIntervalMinutes = 10,
            endIntervalMinutes = 10,
            repeatDays = emptySet(),
            label = "起床HARD",
            enabled = true,
            challengeTiming = ChallengeTiming.EVERY_TIME,
            challenge = ChallengeLevel.HARD,
        )
        val id = alarmRepository.add(schedule)

        // 420, 430, 440, 450 -> 全4回、最終回はoccurrenceIndex = 3
        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = 3,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()

        val state = viewModel.uiState
        assertEquals(3, state.totalQuestions)
    }

    @Test
    fun `正解すると次の問題へ進み全問正解でisSuccessがtrueになる`() = runTest {
        val schedule = AlarmSchedule(
            id = 0L,
            startMinutes = 420,
            endMinutes = 450,
            startIntervalMinutes = 10,
            endIntervalMinutes = 10,
            repeatDays = emptySet(),
            label = "テスト進行",
            enabled = true,
            challengeTiming = ChallengeTiming.EVERY_TIME,
            challenge = ChallengeLevel.HARD,
        )
        val id = alarmRepository.add(schedule)

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = 3,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()

        assertEquals(3, viewModel.uiState.totalQuestions)
        assertEquals(0, viewModel.uiState.currentQuestionIndex)

        // 1問目正解
        val q1 = viewModel.uiState.question!!
        viewModel.submitAnswer(q1.correctAnswer)
        assertEquals(1, viewModel.uiState.currentQuestionIndex)
        assertFalse(viewModel.uiState.isSuccess)

        // 2問目正解
        val q2 = viewModel.uiState.question!!
        viewModel.submitAnswer(q2.correctAnswer)
        assertEquals(2, viewModel.uiState.currentQuestionIndex)
        assertFalse(viewModel.uiState.isSuccess)

        // 3問目正解
        val q3 = viewModel.uiState.question!!
        viewModel.submitAnswer(q3.correctAnswer)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.isSuccess)
    }

    @Test
    fun `不正解の場合は同じ問題数にとどまりjustFailedがtrueになる`() = runTest {
        val schedule = AlarmSchedule(
            id = 4L,
            startMinutes = 420,
            endMinutes = 480,
            startIntervalMinutes = 10,
            endIntervalMinutes = 10,
            repeatDays = emptySet(),
            label = "テスト不正解",
            enabled = true,
            challengeTiming = ChallengeTiming.EVERY_TIME,
            challenge = ChallengeLevel.EASY,
        )
        val id = alarmRepository.add(schedule)

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = 0,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()

        // 誤った回答を提出
        viewModel.submitAnswer("WRONG_ANSWER_12345")
        val state = viewModel.uiState
        assertFalse(state.isSuccess)
        assertTrue(state.justFailed)
        assertEquals(0, state.currentQuestionIndex)
    }

    @Test
    fun `加速度センサーが無い端末ではSHAKE_DEVICEとWALKが出題されない`() = runTest {
        val schedule = AlarmSchedule(
            id = 5L,
            startMinutes = 420,
            endMinutes = 480,
            startIntervalMinutes = 10,
            endIntervalMinutes = 10,
            repeatDays = emptySet(),
            label = "センサーテスト",
            enabled = true,
            challengeTiming = ChallengeTiming.EVERY_TIME,
            challenge = ChallengeLevel.EASY,
        )
        val id = alarmRepository.add(schedule)

        // 全種類のゲームを有効にしてテスト
        settingsRepository.update { AppSettings(enabledGames = GameType.entries.toSet()) }

        // 100問生成してSHAKE_DEVICEやWALKが出ないことを確認
        for (seed in 0..99) {
            val viewModel = SkipGameViewModel(
                repository = alarmRepository,
                alarmId = id,
                hasShakeSensor = false,
                occurrenceIndex = 0,
                random = Random(seed),
                settingsRepository = settingsRepository,
                timePattern = { TEST_TIME_PATTERN },
            )
            advanceUntilIdle()
            val question = viewModel.uiState.question!!
            assertTrue(question.type != GameType.SHAKE_DEVICE)
            assertTrue(question.type != GameType.WALK)
        }
    }

    // HARDの最終回は3問。同じ種類が続く場合の確認に使う
    private suspend fun addHardSchedule(repeatDays: Set<DayOfWeek> = emptySet()): Long = alarmRepository.add(
        AlarmSchedule(
            id = 0L,
            startMinutes = 420,
            endMinutes = 450,
            startIntervalMinutes = 10,
            endIntervalMinutes = 10,
            repeatDays = repeatDays,
            label = "連続出題",
            enabled = true,
            challengeTiming = ChallengeTiming.EVERY_TIME,
            challenge = ChallengeLevel.HARD,
        ),
    )

    // 振るは毎回同じ値の問題になる。画面は出題ごとの番号で回数を作り直すため、番号が必ず変わることを確かめる
    @Test
    fun `同じ値の問題が続いても出題ごとの番号が変わり正解で進める`() = runTest {
        val id = addHardSchedule()
        settingsRepository.update { AppSettings(enabledGames = setOf(GameType.SHAKE_DEVICE)) }

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = true,
            occurrenceIndex = 3,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.totalQuestions)

        val first = viewModel.uiState
        // 画面は目標回数に達したら正解の文字列を送る
        viewModel.submitAnswer(first.question!!.correctAnswer)
        val second = viewModel.uiState

        assertEquals("同じ種類の問題はdata classとして等しい", first.question, second.question)
        assertNotEquals(first.questionId, second.questionId)
        assertEquals(1, second.currentQuestionIndex)

        viewModel.submitAnswer(second.question!!.correctAnswer)
        val third = viewModel.uiState
        assertNotEquals(second.questionId, third.questionId)
        assertEquals(2, third.currentQuestionIndex)

        viewModel.submitAnswer("10")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.isSuccess)
    }

    @Test
    fun `不正解で出し直した問題にも新しい番号が付く`() = runTest {
        val id = addHardSchedule()
        settingsRepository.update { AppSettings(enabledGames = setOf(GameType.WALK)) }

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = true,
            occurrenceIndex = 3,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()

        val before = viewModel.uiState.questionId
        viewModel.submitAnswer("31")

        assertTrue(viewModel.uiState.justFailed)
        assertNotEquals(before, viewModel.uiState.questionId)
    }

    // 有効が振ると歩くだけの設定でセンサーが無い端末でも、出題が止まらず計算へ倒れることを確かめる
    @Test
    fun `センサーの無い端末で出題できる種類が無ければ計算を出す`() = runTest {
        val id = addHardSchedule()
        settingsRepository.update { AppSettings(enabledGames = setOf(GameType.SHAKE_DEVICE, GameType.WALK)) }

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = 3,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()

        assertEquals(GameType.ARITHMETIC, viewModel.uiState.question!!.type)
    }

    // センサーはあっても登録に失敗した場合は、センサーの無い端末と同じく振ると歩くを出さない
    @Test
    fun `センサーの登録に失敗したら振ると歩くを以後出さず不正解にもしない`() = runTest {
        val id = addHardSchedule()
        settingsRepository.update { AppSettings(enabledGames = setOf(GameType.SHAKE_DEVICE, GameType.TRANSCRIBE)) }

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = true,
            occurrenceIndex = 3,
            random = Random(0),
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()

        val before = viewModel.uiState
        viewModel.onAccelerometerUnavailable()
        val after = viewModel.uiState

        assertEquals(GameType.TRANSCRIBE, after.question!!.type)
        assertNotEquals(before.questionId, after.questionId)
        assertFalse(after.justFailed)
        assertEquals(before.currentQuestionIndex, after.currentQuestionIndex)

        // 以後の出題でも振るは出ない
        repeat(20) {
            viewModel.submitAnswer("WRONG")
            assertEquals(GameType.TRANSCRIBE, viewModel.uiState.question!!.type)
        }
    }

    // 全問正解の直後に決定を2回押しても、ターム終了の保存と予約の片付けは1回だけにする
    @Test
    fun `ターム終了で最後の正解を2回送ってもセッション終了は1回だけ`() = runTest {
        val id = addHardSchedule(repeatDays = setOf(DayOfWeek.MONDAY))
        val scheduleStore = FakeScheduleStore(alarmRepository)

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = null,
            settingsRepository = settingsRepository,
            scheduleStore = scheduleStore,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.isTermEnd)

        repeat(viewModel.uiState.totalQuestions - 1) {
            viewModel.submitAnswer(viewModel.uiState.question!!.correctAnswer)
        }
        val lastAnswer = viewModel.uiState.question!!.correctAnswer
        viewModel.submitAnswer(lastAnswer)
        viewModel.submitAnswer(lastAnswer)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.isSuccess)
        // 曜日を指定したタームなので、1回の終了で次回を1回入れ直し、二度寝チェックを1回取り消す
        assertEquals(listOf(id), scheduleStore.rescheduled)
        assertEquals(listOf(id), scheduleStore.cancelled)
    }

    // 正解で次へ進むときも、不正解で出し直すときも、直前と同じ種類を出さない
    @Test
    fun `出題できる種類が複数あれば直前と同じ種類を続けて出さない`() = runTest {
        val id = addHardSchedule()
        settingsRepository.update {
            AppSettings(enabledGames = setOf(GameType.ARITHMETIC, GameType.TRANSCRIBE, GameType.COLOR_WORD))
        }

        repeat(30) { seed ->
            val viewModel = SkipGameViewModel(
                repository = alarmRepository,
                alarmId = id,
                hasShakeSensor = false,
                occurrenceIndex = 3,
                random = Random(seed),
                settingsRepository = settingsRepository,
                timePattern = { TEST_TIME_PATTERN },
            )
            advanceUntilIdle()

            var previousType = viewModel.uiState.question!!.type
            repeat(5) {
                viewModel.submitAnswer("WRONG")
                val type = viewModel.uiState.question!!.type
                assertNotEquals("seed=$seed 不正解の出し直し", previousType, type)
                previousType = type
            }
            viewModel.submitAnswer(viewModel.uiState.question!!.correctAnswer)
            assertNotEquals("seed=$seed 次の問題", previousType, viewModel.uiState.question!!.type)
        }
    }

    // HARDの最終回は3問。光った順を再現だけを有効にすると、同じ種類が続き、問題が進むたびに5、6、7と伸びる
    @Test
    fun `光った順を再現は同じ鳴動の中で問題が進むほど長くなる`() = runTest {
        val id = addHardSchedule()
        settingsRepository.update { AppSettings(enabledGames = setOf(GameType.SEQUENCE_RECALL)) }

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = 3,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()

        val lengths = mutableListOf<Int>()
        repeat(3) {
            val q = viewModel.uiState.question as GameQuestion.SequenceRecall
            lengths += q.sequence.size
            viewModel.submitAnswer(q.correctAnswer)
        }
        assertEquals(listOf(5, 6, 7), lengths)
    }

    // 鳴動の回ごとにViewModelを作り直しても、前の回で最後に出した種類を次の回の1問目に続けて出さない
    @Test
    fun `前の鳴動で最後に出した種類を次の鳴動の1問目に続けて出さない`() = runTest {
        val id = addHardSchedule()
        settingsRepository.update {
            AppSettings(enabledGames = setOf(GameType.ARITHMETIC, GameType.TRANSCRIBE, GameType.COLOR_WORD))
        }

        repeat(30) { seed ->
            val first = SkipGameViewModel(
                repository = alarmRepository,
                alarmId = id,
                hasShakeSensor = false,
                occurrenceIndex = 0,
                random = Random(seed),
                settingsRepository = settingsRepository,
                timePattern = { TEST_TIME_PATTERN },
            )
            advanceUntilIdle()
            val lastTypeOfFirst = first.uiState.question!!.type

            val next = SkipGameViewModel(
                repository = alarmRepository,
                alarmId = id,
                hasShakeSensor = false,
                occurrenceIndex = 1,
                // 同じ乱数の列にして、前の種類を覚えていなければ同じ種類が出やすい条件にする
                random = Random(seed),
                settingsRepository = settingsRepository,
                timePattern = { TEST_TIME_PATTERN },
            )
            advanceUntilIdle()

            assertNotEquals("seed=$seed", lastTypeOfFirst, next.uiState.question!!.type)
        }
    }

    // 22:00〜23:50のタームの二度寝チェックが日をまたいだ0:05に鳴り、そこから終了したとき、
    // いまの時刻(9/15)ではなく、チェックの元のセッション(9/14)を終える。今夜のセッションを飛ばさない
    @Test
    fun `日をまたいだ二度寝チェックから終了すると元のセッションを終える`() = runTest {
        val zone = ZoneId.systemDefault()
        val id = alarmRepository.add(
            AlarmSchedule(
                id = 0L,
                startMinutes = 22 * 60,
                endMinutes = 23 * 60 + 50,
                startIntervalMinutes = 10,
                endIntervalMinutes = 10,
                repeatDays = DayOfWeek.entries.toSet(),
                label = "夜",
                enabled = true,
                challengeTiming = ChallengeTiming.END_ONLY,
                challenge = ChallengeLevel.EASY,
                wakeCheck = true,
            ),
        )
        val wakeCheckAt = ZonedDateTime.of(2026, 9, 15, 0, 5, 0, 0, zone)
        val ringing = RingingOccurrence(id, wakeCheckAt.toInstant().toEpochMilli(), isWakeCheck = true)
        val scheduleStore = FakeScheduleStore(alarmRepository, now = { wakeCheckAt.plusMinutes(1) })

        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = null,
            settingsRepository = settingsRepository,
            scheduleStore = scheduleStore,
            timePattern = { TEST_TIME_PATTERN },
            ringingOccurrence = { ringing },
        )
        advanceUntilIdle()
        repeat(viewModel.uiState.totalQuestions) {
            viewModel.submitAnswer(viewModel.uiState.question!!.correctAnswer)
        }
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 9, 14), alarmRepository.getById(id)!!.skippedSessionStart)
    }

    // HARDは範囲の後ろほど問題が増える。最初に開いた回(1問)のまま、後の回(3問)を止められないようにする
    @Test
    fun `同じタームの次の回へ移ると問題数をその回の数まで引き上げ表示も差し替える`() = runTest {
        val id = addHardSchedule()
        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = 0,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.totalQuestions)
        val questionIdBefore = viewModel.uiState.questionId

        // 7:00〜7:30・10分ごとの4回目(0始まりで3)。範囲の最後なので3問
        viewModel.moveToOccurrence(3, ZonedDateTime.of(2026, 9, 14, 7, 30, 0, 0, ZoneId.systemDefault()))

        val state = viewModel.uiState
        assertEquals(3, state.totalQuestions)
        assertEquals(4, state.currentOccurrence)
        assertEquals(3, state.currentOccurrenceIndex)
        assertEquals("7:30", state.occurrenceTimeString)
        // 解いている途中の問題は作り直さない
        assertEquals(questionIdBefore, state.questionId)
        assertEquals(0, state.currentQuestionIndex)
    }

    @Test
    fun `前の回へ戻る知らせが来ても問題数は減らさない`() = runTest {
        val id = addHardSchedule()
        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = 3,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.totalQuestions)

        viewModel.moveToOccurrence(0, ZonedDateTime.of(2026, 9, 14, 7, 0, 0, 0, ZoneId.systemDefault()))

        assertEquals(3, viewModel.uiState.totalQuestions)
    }

    @Test
    fun `読み込みの途中で次の回へ移っても読み終えたときに新しい回で組み立てる`() = runTest {
        val id = addHardSchedule()
        val viewModel = SkipGameViewModel(
            repository = alarmRepository,
            alarmId = id,
            hasShakeSensor = false,
            occurrenceIndex = 0,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
        )
        viewModel.moveToOccurrence(3, ZonedDateTime.of(2026, 9, 14, 7, 30, 0, 0, ZoneId.systemDefault()))
        advanceUntilIdle()

        assertEquals(3, viewModel.uiState.totalQuestions)
        assertEquals(4, viewModel.uiState.currentOccurrence)
        assertEquals("7:30", viewModel.uiState.occurrenceTimeString)
    }

    // タームを読めなくても落とさない。落ちると鳴動も止まり、ミッションを解く手段も無くなる
    @Test
    fun `タームの読み込みが例外になっても既定の1問を出し例外を残す`() = runTest {
        val failingDao = object : com.marutyan.termalarm.data.AlarmDao by alarmDao {
            override suspend fun getById(id: Long) = throw IllegalStateException("DBを開けない")
        }
        val logged = mutableListOf<Throwable>()

        val viewModel = SkipGameViewModel(
            repository = AlarmRepository(failingDao),
            alarmId = 1L,
            hasShakeSensor = false,
            occurrenceIndex = 0,
            settingsRepository = settingsRepository,
            timePattern = { TEST_TIME_PATTERN },
            logLoadFailure = { logged += it },
        )
        advanceUntilIdle()

        val state = viewModel.uiState
        assertFalse(state.isLoading)
        assertEquals(1, state.totalQuestions)
        assertNotNull(state.question)
        assertEquals(1, logged.size)
    }
}
