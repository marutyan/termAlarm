package com.marutyan.termalarm.ui.navigation

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import com.marutyan.termalarm.alarm.RingingActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import com.marutyan.termalarm.alarm.AlarmSchedulerStore
import com.marutyan.termalarm.ui.termend.TermEndDialog
import java.time.ZonedDateTime
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.ui.about.AboutScreen
import com.marutyan.termalarm.ui.alarms.AlarmsScreen
import com.marutyan.termalarm.ui.alarms.AlarmsViewModel
import com.marutyan.termalarm.ui.alarms.AlarmsViewModelFactory
import com.marutyan.termalarm.ui.home.HomeScreen
import com.marutyan.termalarm.ui.home.HomeViewModel
import com.marutyan.termalarm.ui.home.HomeViewModelFactory
import com.marutyan.termalarm.ui.privacy.PrivacyScreen
import com.marutyan.termalarm.ui.records.RecordsScreen
import com.marutyan.termalarm.ui.records.RecordsViewModel
import com.marutyan.termalarm.ui.records.RecordsViewModelFactory
import com.marutyan.termalarm.ui.settings.GameListScreen
import com.marutyan.termalarm.ui.settings.SettingsScreen
import com.marutyan.termalarm.ui.settings.SettingsViewModel
import com.marutyan.termalarm.ui.settings.SettingsViewModelFactory
import com.marutyan.termalarm.ui.skipgame.SkipGameScreen
import com.marutyan.termalarm.ui.skipgame.SkipGameViewModel
import com.marutyan.termalarm.ui.skipgame.SkipGameViewModelFactory
import com.marutyan.termalarm.ui.stopwatch.StopwatchScreen
import com.marutyan.termalarm.ui.stopwatch.StopwatchViewModel
import com.marutyan.termalarm.ui.stopwatch.StopwatchViewModelFactory
import com.marutyan.termalarm.ui.theme.rememberScreenBackShiftPx
import com.marutyan.termalarm.ui.theme.screenCloseEnter
import com.marutyan.termalarm.ui.theme.screenCloseExit
import com.marutyan.termalarm.ui.theme.screenOpenEnter
import com.marutyan.termalarm.ui.theme.screenOpenExit
import com.marutyan.termalarm.ui.theme.screenPredictivePopEnter
import com.marutyan.termalarm.ui.theme.screenPredictivePopExit
import com.marutyan.termalarm.ui.theme.tabFadeSpec
import com.marutyan.termalarm.ui.timer.TimerScreen
import com.marutyan.termalarm.ui.timer.TimerViewModel
import com.marutyan.termalarm.ui.timer.TimerViewModelFactory
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

// タブの外側にある画面のルート名。順に、ターム終了のミッション、ミッションの選択、ライセンス情報、プライバシーポリシー
private const val ROUTE_END_TODAY_GAME = "endTodayGame"
private const val ROUTE_GAME_LIST = "gameList"
private const val ROUTE_ABOUT = "about"
private const val ROUTE_PRIVACY = "privacy"

/** 設定画面。タブではなく、いま開いているタブの上へ重ねて開く。 */
private const val ROUTE_SETTINGS = "settings"

/**
 * タブの上へ重ねて開く下位の画面。
 * これらから戻るときは、下にいた画面にも動きを付けて対にするために用いる。
 */
private val SUB_SCREEN_ROUTES =
    setOf(ROUTE_SETTINGS, ROUTE_GAME_LIST, ROUTE_ABOUT, ROUTE_PRIVACY)

// ルートに載せて画面へ渡す、対象のタームのid
private const val ARG_ALARM_ID = "alarmId"

// SET_ALARMを受けたAlarmIntentActivity(ui.intent)がMainActivity起動時に付ける拡張。
// 値が-1なら通常アラームの新規作成、0以上ならそのidの通常アラームの編集シートを、通常アラームのタブで開く。
// SET_ALARMは単発の通常アラームを作る受け口のため(docs/SPEC.md「外部からの受け口」)。他パッケージから参照するためpublic。
const val EXTRA_DEEPLINK_STANDARD_ALARM_ID = "com.marutyan.termalarm.ui.EXTRA_DEEPLINK_STANDARD_ALARM_ID"

// どの画面を開いた状態で始めるかを指定する拡張。タイマーの通知から開いたときにタイマー画面が出るようにするために使う。
const val EXTRA_DEEPLINK_TAB = "com.marutyan.termalarm.ui.EXTRA_DEEPLINK_TAB"

// 鳴動画面の「タームを終了」から遷移した際に、当日終了確認ダイアログを開く対象のアラームidを指定する拡張。他パッケージから参照するためpublic。
const val EXTRA_DEEPLINK_END_TERM_ID = "com.marutyan.termalarm.ui.EXTRA_DEEPLINK_END_TERM_ID"

/**
 * アプリ全体の画面遷移を管理するNavHost。
 * 上部に主要画面または個別機能画面を表示し、主要5画面では下部に横並びの帯(TermAlarmBottomBar)を配して画面間を切り替える。
 *
 * @param onEndTermFlowFinished タームを終了する流れ(確認画面と、その先のミッション)が、終了・やめる・キャンセルの
 *   いずれかで終わったときに呼ぶ。流れの間は鳴動画面を上に開かないよう、呼び出し側が抑えているため
 */
@Composable
fun TermAlarmNavHost(
    repository: AlarmRepository,
    hasShakeSensor: Boolean,
    onEndTermFlowFinished: () -> Unit = {},
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    // 表示中のタブをもう一度押したことを、そのタブの画面へ知らせる。
    // タイマーの追加画面を開いたまま「タイマー」を押したとき、一覧へ戻すために使う
    val tabReselections = remember { MutableSharedFlow<NavItem>(extraBufferCapacity = 1) }

    // 起動時のディープリンクを処理したか。回転やプロセスの作り直しをまたいで残し、一度だけ処理する
    var startDeepLinkHandled by rememberSaveable { mutableStateOf(false) }

    // 起動時のディープリンクIntentを処理し、指定されたタブ画面へ遷移する
    LaunchedEffect(Unit) {
        val target = startDeepLinkTabOnce(startDeepLinkHandled) { consumeDeepLinkTab(context as? Activity) }
        startDeepLinkHandled = true
        when (target) {
            null -> Unit
            DeepLinkTab.Settings -> navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
            is DeepLinkTab.Tab -> navController.navigateToTab(target.item)
        }
    }

    // 設定・プライバシーポリシー・ライセンスは、どのタブからも同じ形で上へ重ねて開く。
    // 設定へpopUpToを付けると、戻ったときに元のタブではなくホームへ戻ってしまう
    val openSettings = { navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true } }
    val openPrivacyPolicy = { navController.navigate(ROUTE_PRIVACY) }
    val openAbout = { navController.navigate(ROUTE_ABOUT) }
    val scheduleStore = remember(context) { AlarmSchedulerStore(context.applicationContext) }

    // タームを終了する流れを鳴動画面から始めたときに鳴っていた回。確認画面とミッションは、この回のセッションを終える。
    // 流れの途中で鳴動が止まっても、日をまたいだ二度寝チェックの元のセッションを終えられるようにするため持つ。
    // ホームのカードから始めた流れではnull
    var endTermFlowOccurrence by rememberSaveable(stateSaver = RingingOccurrenceSaver) {
        mutableStateOf(readEndTermFlowOccurrence((context as? Activity)?.intent))
    }
    // 流れが、終了・やめる・キャンセルのいずれかで終わったとき
    val finishEndTermFlow = {
        endTermFlowOccurrence = null
        onEndTermFlowFinished()
    }

    // 端の引っ張りで戻すとき、閉じる画面をずらす量
    val backShiftPx = rememberScreenBackShiftPx()

    // 現在のバックスタックエントリからベースルートを判定し、下の帯を表示すべき主要画面かを特定する
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val baseRoute = currentRoute?.substringBefore("?")?.substringBefore("/")
    val currentNavItem = NavItem.entries.find { it.route == baseRoute }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            NavHost(
                navController = navController,
                startDestination = NavItem.TERMS.route,
                enterTransition = { fadeIn(animationSpec = tabFadeSpec()) },
                exitTransition = { fadeOut(animationSpec = tabFadeSpec()) },
                // 下位の画面から戻るときだけ、下にいた画面も動かす。
                // 出ていく側だけが動くと、戻る動きが途中で切れて見える。
                // タブどうしの行き来はこれまでどおり動かさない
                popEnterTransition = {
                    if (initialState.destination.route in SUB_SCREEN_ROUTES) {
                        screenCloseEnter()
                    } else {
                        EnterTransition.None
                    }
                },
                popExitTransition = { ExitTransition.None },
                // 端を引っ張っている間の見え方。閉じる画面が縮んで指と反対側へずれ、
                // その後ろから、実寸より大きい戻り先の画面が縮みながら濃くなってくる
                predictivePopEnterTransition = { _ ->
                    if (initialState.destination.route in SUB_SCREEN_ROUTES) {
                        screenPredictivePopEnter()
                    } else {
                        EnterTransition.None
                    }
                },
                predictivePopExitTransition = { swipeEdge ->
                    screenPredictivePopExit(shiftPx = backShiftPx, swipeEdge = swipeEdge)
                },
            ) {
                // 1. ターム（ホーム画面）
                composable(NavItem.TERMS.route) {
                    val viewModel: HomeViewModel =
                        viewModel(factory = HomeViewModelFactory(repository, scheduleStore))
                    val terms by viewModel.terms.collectAsStateWithLifecycle()
                    val activity = context as? Activity
                    // 回転しても開いたままにするため、rememberSaveableで持つ。
                    // 初期値はディープリンクから一度だけ読み、読んだら消す
                    var termEndAlarmId by rememberSaveable {
                        mutableStateOf(consumeDeepLinkEndTermId(activity))
                    }
                    var editTarget by rememberSaveable(stateSaver = EditTargetSaver) { mutableStateOf<EditTarget?>(null) }

                    HomeScreen(
                        viewModel = viewModel,
                        onAddTerm = { editTarget = EditTarget(alarmId = null) },
                        onEditTerm = { id -> editTarget = EditTarget(alarmId = id) },
                        onEndTodayTerm = { id ->
                            // ホームから始めた流れは、鳴動画面の回を基準にしない
                            endTermFlowOccurrence = null
                            termEndAlarmId = id
                        },
                        onOpenSettings = openSettings,
                        onOpenPrivacyPolicy = openPrivacyPolicy,
                        onOpenAbout = openAbout,
                    )

                    editTarget?.let { target ->
                        EditSheetHost(
                            target = target,
                            isSingleAlarm = false,
                            repository = repository,
                            scheduleStore = scheduleStore,
                            onClose = { editTarget = null },
                        )
                    }

                    // 確認の相手が見つからない(消された、通常アラームなどタームでない)ときは確認を閉じる。
                    // 鳴動画面の「タームを終了」から来ていれば鳴動は続いているので、止められるよう鳴動画面へ戻す。
                    // termsは読み込みの前は空のため、見つからないことの判定はDBから直接読んで行う
                    LaunchedEffect(termEndAlarmId) {
                        val alarmId = termEndAlarmId ?: return@LaunchedEffect
                        val target = repository.getById(alarmId)
                        if (target == null || target.isSingleAlarm) {
                            termEndAlarmId = null
                            finishEndTermFlow()
                            RingingActivity.openIfRinging(context, alarmId)
                        }
                    }

                    termEndAlarmId?.let { alarmId ->
                        val targetSchedule = terms.find { it.id == alarmId }
                        if (targetSchedule != null) {
                            TermEndDialog(
                                schedule = targetSchedule,
                                now = ZonedDateTime.now(),
                                endTermFlowOccurrence = endTermFlowOccurrence,
                                onDismiss = {
                                    // ミッションへ進むときもこの後に呼ばれるが、そのときは先にonStartChallengeが
                                    // termEndAlarmIdを消している。流れはまだ続くので、終わった合図は送らない
                                    if (termEndAlarmId != null) {
                                        termEndAlarmId = null
                                        finishEndTermFlow()
                                    }
                                },
                                onStartChallenge = { challengeAlarmId ->
                                    termEndAlarmId = null
                                    navController.navigate("$ROUTE_END_TODAY_GAME/$challengeAlarmId")
                                },
                            )
                        }
                    }
                }

                // 2. 通常アラーム画面
                composable(NavItem.STANDARD_ALARM.route) {
                    val viewModel: AlarmsViewModel = viewModel(factory = AlarmsViewModelFactory(repository, scheduleStore))
                    // 回転しても開いたままにするため、rememberSaveableで持つ。
                    // 初期値はSET_ALARMのディープリンクから一度だけ読み、読んだら消す
                    var editTarget by rememberSaveable(stateSaver = EditTargetSaver) {
                        mutableStateOf(consumeDeepLinkEditTarget(context as? Activity))
                    }

                    AlarmsScreen(
                        viewModel = viewModel,
                        onAddAlarm = { editTarget = EditTarget(alarmId = null) },
                        onEditAlarm = { id -> editTarget = EditTarget(alarmId = id) },
                        onOpenSettings = openSettings,
                        onOpenPrivacyPolicy = openPrivacyPolicy,
                        onOpenAbout = openAbout,
                    )

                    editTarget?.let { target ->
                        EditSheetHost(
                            target = target,
                            isSingleAlarm = true,
                            repository = repository,
                            scheduleStore = scheduleStore,
                            onClose = { editTarget = null },
                        )
                    }
                }

                // 3. 記録
                composable(NavItem.RECORD.route) {
                    val wakeRecordRepository = remember { Repositories.wakeRecord(context) }
                    val viewModel: RecordsViewModel = viewModel(
                        factory = RecordsViewModelFactory(wakeRecordRepository, repository),
                    )
                    RecordsScreen(
                        viewModel = viewModel,
                        onOpenSettings = openSettings,
                        onOpenPrivacyPolicy = openPrivacyPolicy,
                        onOpenAbout = openAbout,
                    )
                }

                // 4. タイマー（既存画面を流用）
                composable(NavItem.TIMER.route) {
                    val timerRepository = remember { Repositories.timer(context) }
                    val viewModel: TimerViewModel = viewModel(factory = TimerViewModelFactory(timerRepository, context))
                    TimerScreen(
                        viewModel = viewModel,
                        tabReselections = remember(tabReselections) {
                            tabReselections.filter { it == NavItem.TIMER }.map { }
                        },
                        onOpenSettings = openSettings,
                        onOpenPrivacyPolicy = openPrivacyPolicy,
                        onOpenAbout = openAbout,
                    )
                }

                // 5. ストップウォッチ（既存画面を流用）
                composable(NavItem.STOPWATCH.route) {
                    val stopwatchRepository = remember { Repositories.stopwatch(context) }
                    val viewModel: StopwatchViewModel = viewModel(factory = StopwatchViewModelFactory(stopwatchRepository, context))
                    StopwatchScreen(
                        viewModel = viewModel,
                        onOpenSettings = openSettings,
                        onOpenPrivacyPolicy = openPrivacyPolicy,
                        onOpenAbout = openAbout,
                    )
                }

                // 6. 設定。タブではなく上へ重ねて開く下位の画面なので、
                // 出し入れの動きは他の下位の画面と同じにする
                composable(
                    ROUTE_SETTINGS,
                    enterTransition = { screenOpenEnter() },
                    exitTransition = { screenOpenExit() },
                    popEnterTransition = { screenCloseEnter() },
                    popExitTransition = { screenCloseExit() },
                ) {
                    val settingsRepository = remember { Repositories.settings(context) }
                    val viewModel: SettingsViewModel = viewModel(
                        factory = SettingsViewModelFactory(settingsRepository),
                    )
                    SettingsScreen(
                        viewModel = viewModel,
                        onOpenGameList = { navController.navigate(ROUTE_GAME_LIST) },
                        onBack = {
                            if (!navController.popBackStack()) {
                                navController.navigate(NavItem.TERMS.route) {
                                    popUpTo(NavItem.TERMS.route) { inclusive = true }
                                }
                            }
                        },
                    )
                }

                // ミニゲーム選択画面
                composable(
                    ROUTE_GAME_LIST,
                    enterTransition = { screenOpenEnter() },
                    exitTransition = { screenOpenExit() },
                    popEnterTransition = { screenCloseEnter() },
                    popExitTransition = { screenCloseExit() },
                ) {
                    val settingsRepository = remember { Repositories.settings(context) }
                    val viewModel: SettingsViewModel = viewModel(
                        factory = SettingsViewModelFactory(settingsRepository),
                    )
                    GameListScreen(
                        viewModel = viewModel,
                        hasShakeSensor = hasShakeSensor,
                        onBack = { navController.popBackStack() },
                    )
                }

                // 当日終了のゲーム画面
                composable(
                    route = "$ROUTE_END_TODAY_GAME/{$ARG_ALARM_ID}",
                    arguments = listOf(navArgument(ARG_ALARM_ID) { type = NavType.LongType }),
                    enterTransition = { screenOpenEnter() },
                    exitTransition = { screenOpenExit() },
                    popEnterTransition = { screenCloseEnter() },
                    popExitTransition = { screenCloseExit() },
                ) { backStackEntry ->
                    val alarmId = backStackEntry.arguments?.getLong(ARG_ALARM_ID) ?: return@composable
                    val viewModel: SkipGameViewModel = viewModel(
                        factory = SkipGameViewModelFactory(
                            repository = repository,
                            context = context,
                            alarmId = alarmId,
                            hasShakeSensor = hasShakeSensor,
                            endTermFlowOccurrence = endTermFlowOccurrence,
                        ),
                    )
                    // 正解して終えたときも、キャンセルや戻るでやめたときもここを通る。
                    // やめたときは確認画面の「やめる」と同じく、鳴っていれば止められるよう鳴動画面へ戻す。
                    // 戻る操作と正解がほぼ同時に届くと2回呼ばれ、2回戻って下の画面まで閉じてしまう。
                    // 前面に出ている間(RESUMED)だけ受け付け、閉じ始めた後の2回目は無視する
                    val closeGame = {
                        if (backStackEntry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                            if (!viewModel.uiState.isSuccess) RingingActivity.openIfRinging(context, alarmId)
                            finishEndTermFlow()
                            navController.popBackStack()
                        }
                    }
                    BackHandler { closeGame() }
                    SkipGameScreen(viewModel = viewModel, onClose = { closeGame() })
                }

                // ライセンス情報画面
                composable(
                    ROUTE_ABOUT,
                    enterTransition = { screenOpenEnter() },
                    exitTransition = { screenOpenExit() },
                    popEnterTransition = { screenCloseEnter() },
                    popExitTransition = { screenCloseExit() },
                ) {
                    AboutScreen(onBack = { navController.popBackStack() })
                }

                // プライバシーポリシー画面
                composable(
                    ROUTE_PRIVACY,
                    enterTransition = { screenOpenEnter() },
                    exitTransition = { screenOpenExit() },
                    popEnterTransition = { screenCloseEnter() },
                    popExitTransition = { screenCloseExit() },
                ) {
                    PrivacyScreen(onBack = { navController.popBackStack() })
                }
            }
        }

        // 5つの主要画面を表示している場合に下の帯を表示する
        if (currentNavItem != null) {
            TermAlarmBottomBar(
                selectedItem = currentNavItem,
                onSelectItem = { item ->
                    if (item == currentNavItem) tabReselections.tryEmit(item)
                    navController.navigateToTab(item)
                },
            )
        }
    }
}
