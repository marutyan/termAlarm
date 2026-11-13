package com.marutyan.termalarm.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.marutyan.termalarm.alarm.AlarmSchedulerStore
import com.marutyan.termalarm.data.AlarmDatabase
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.SettingsRepository
import com.marutyan.termalarm.data.StopwatchRepository
import com.marutyan.termalarm.data.TimerRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.ChallengeTiming
import com.marutyan.termalarm.domain.ChallengeLevel
import java.time.DayOfWeek
import com.marutyan.termalarm.ui.alarmedit.AlarmEditScreen
import com.marutyan.termalarm.ui.alarmedit.AlarmEditViewModel
import com.marutyan.termalarm.ui.home.HomeScreen
import com.marutyan.termalarm.ui.home.HomeViewModel

// UIテスト共通の下ごしらえ。各テストで3回以上使うため1箇所にまとめる(app/src/main/には触れない)。

/**
 * テスト専用のインメモリRoomDB+Repositoryを作る。テストごとに独立させ、前のテストの影響を受けないようにする。
 * 実機に旧バージョンのDBが残っていてもversion不整合でクラッシュしないよう、破壊的マイグレーションを許可しておく
 * (実機の実データには触れない。あくまでテストが自分で作るインメモリDBの初期化を安定させるためのオプション)。
 */
internal fun createTestRepository(): Pair<AlarmDatabase, AlarmRepository> {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val db = Room.inMemoryDatabaseBuilder(context, AlarmDatabase::class.java)
        .fallbackToDestructiveMigration(true)
        .build()
    return db to AlarmRepository(db.alarmDao())
}

// 予約の窓口(AlarmSchedulerStore)やSkipGameViewModelが要求するContext。ApplicationContextで足りる
internal fun testAppContext(): Context = InstrumentationRegistry.getInstrumentation().targetContext

/**
 * タイマーUIテスト専用のインメモリRoomDB+TimerRepositoryを作る。createTestRepository()と同じDB
 * クラス(AlarmDatabase)を使うが、テストごとに新しいインメモリDBを作るためアラームのテストとは独立する。
 */
internal fun createTestTimerRepository(): Pair<AlarmDatabase, TimerRepository> {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val db = Room.inMemoryDatabaseBuilder(context, AlarmDatabase::class.java)
        .fallbackToDestructiveMigration(true)
        .build()
    return db to TimerRepository(db.timerDao())
}

/**
 * ストップウォッチUIテスト専用のインメモリRoomDB+StopwatchRepositoryを作る。createTestRepository()と
 * 同じDBクラス(AlarmDatabase)を使うが、テストごとに新しいインメモリDBを作るため他機能のテストとは独立する。
 */
internal fun createTestStopwatchRepository(): Pair<AlarmDatabase, StopwatchRepository> {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val db = Room.inMemoryDatabaseBuilder(context, AlarmDatabase::class.java)
        .fallbackToDestructiveMigration(true)
        .build()
    return db to StopwatchRepository(db.stopwatchDao())
}

/**
 * テストで使う既定値のアラーム。
 * AlarmEditUiStateの既定値に合わせる。個々のテストは変えたいフィールドだけ引数で上書きする。
 */
internal fun defaultTestSchedule(
    startMinutes: Int = 7 * 60,
    endMinutes: Int = 9 * 60,
    repeatDays: Set<DayOfWeek> = emptySet(),
    intervalMinutes: Int = 5,
    label: String = "",
    challengeTiming: ChallengeTiming = ChallengeTiming.NEVER,
    challenge: ChallengeLevel = ChallengeLevel.EASY,
    wakeCheck: Boolean = false,
): AlarmSchedule = AlarmSchedule(
    id = 0,
    startMinutes = startMinutes,
    endMinutes = endMinutes,
    startIntervalMinutes = intervalMinutes,
    endIntervalMinutes = intervalMinutes,
    repeatDays = repeatDays,
    label = label,
    enabled = true,
    skippedSessionStart = null,
    challengeTiming = challengeTiming,
    challenge = challenge,
    wakeCheck = wakeCheck,
)

// テスト内でホーム画面とその上に重なるターム編集シートを行き来するためのホストComposable。
// 本物のTermAlarmNavHostと同様に、HomeScreenの上にAlarmEditScreen（ModalBottomSheet）を重ねる。
@Composable
internal fun ListEditHost(repository: AlarmRepository) {
    val context = testAppContext()
    var editingAlarmId by remember { mutableStateOf<Long?>(null) }
    var isAddingTerm by remember { mutableStateOf(false) }
    // 開くたびに変わる番号。本物の画面(TermAlarmNavHost)が閉じたときにViewModelを捨てるのと同じく、使い回さないために要る。
    // これが無いと、2回目の新規追加で前回の「保存済み」の状態を持ったものが再利用される
    var editOpenId by remember { mutableIntStateOf(0) }
    var termEndAlarmId by remember { mutableStateOf<Long?>(null) }

    val homeViewModel = remember { HomeViewModel(repository, AlarmSchedulerStore(testAppContext())) }
    val terms by homeViewModel.terms.collectAsState(initial = emptyList())
    HomeScreen(
        viewModel = homeViewModel,
        onAddTerm = { isAddingTerm = true; editOpenId++ },
        onEditTerm = { id -> editingAlarmId = id; editOpenId++ },
        onEndTodayTerm = { id -> termEndAlarmId = id },
    )

    if (isAddingTerm || editingAlarmId != null) {
        val targetId = if (isAddingTerm) null else editingAlarmId
        AlarmEditScreen(
            viewModel = remember(targetId, editOpenId) {
                AlarmEditViewModel(repository, AlarmSchedulerStore(context), targetId)
            },
            onClose = {
                isAddingTerm = false
                editingAlarmId = null
            },
        )
    }

    termEndAlarmId?.let { id ->
        val targetSchedule = terms.find { it.id == id }
        if (targetSchedule != null) {
            com.marutyan.termalarm.ui.termend.TermEndDialog(
                schedule = targetSchedule,
                repository = repository,
                now = java.time.ZonedDateTime.now(),
                onDismiss = { termEndAlarmId = null },
            )
        }
    }
}

/**
 * タイトル文言の近くにあるSwitchを探す。「止めにくさ」カードはタイトル・説明・Switchを
 * testTag無しのRowに並べているだけで、セマンティクスツリー上はカード内の全Rowの中身が
 * フラットな兄弟になってしまうため(実機のセマンティクスツリーで確認済み)、hasSiblingでは
 * 同じカード内の複数Switchを区別できない。そのため縦位置が重なるSwitchを幾何的に特定する。
 */
internal fun ComposeTestRule.switchNear(label: String): SemanticsNodeInteraction {
    // 画面が縦にスクロールできるようになったため、目当ての行が画面の外にあることがある。
    // 外にある要素は座標を持たず、隣のスイッチを座標で探せない。先に見える位置まで運ぶ
    runCatching { onNodeWithText(label).performScrollTo() }
    val labelBounds = onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val match: SemanticsNode = onAllNodes(isToggleable(), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .first { it.boundsInRoot.top < labelBounds.bottom && it.boundsInRoot.bottom > labelBounds.top }
    return onNode(SemanticsMatcher("id=${match.id}") { it.id == match.id }, useUnmergedTree = true)
}

/**
 * 設定画面UIテスト専用のインメモリRoomDBとSettingsRepositoryを作る。
 * テストごとに新しいインメモリDBを作るため他機能のテストとは独立する。
 */
internal fun createTestSettingsRepository(): Pair<AlarmDatabase, SettingsRepository> {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val db = Room.inMemoryDatabaseBuilder(context, AlarmDatabase::class.java)
        .fallbackToDestructiveMigration(true)
        .build()
    return db to SettingsRepository(db.appSettingsDao())
}
