package com.marutyan.termalarm.alarm

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.marutyan.termalarm.R
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.AppSettings
import com.marutyan.termalarm.domain.StopMethod
import com.marutyan.termalarm.domain.nextTrigger
import com.marutyan.termalarm.domain.occurrenceCount
import com.marutyan.termalarm.domain.remainingOccurrenceCount
import com.marutyan.termalarm.ui.common.clockTimePattern
import com.marutyan.termalarm.ui.common.formatClockMinutes
import com.marutyan.termalarm.ui.common.formatRangeAndInterval
import com.marutyan.termalarm.ui.navigation.endTermFlowIntent
import com.marutyan.termalarm.ui.skipgame.SkipGameScreen
import com.marutyan.termalarm.ui.skipgame.SkipGameViewModel
import com.marutyan.termalarm.ui.skipgame.SkipGameViewModelFactory
import com.marutyan.termalarm.ui.skipgame.hasShakeSensor
import com.marutyan.termalarm.ui.theme.TermAlarmTheme
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 鳴動画面Activity。design/Ringing.dc.htmlの設計に基づき、鳴動情報表示と停止・終了操作を提供する。
 * ロック画面の上への全画面インテント表示を維持し、ストップ時はサービスへ停止通知、ターム終了時はMainActivityへ誘導する。
 */
class RingingActivity : ComponentActivity() {

    // 鳴動セッション開始時に一度だけ読み込む設定値。鳴動中に設定画面から値が変わることは想定しないため起動時の1回読みとする
    private var settings by mutableStateOf(AppSettings())

    // 画面に出している回。鳴動中に次の回や別のタームが鳴り始めたら、その回へ差し替える
    private var occurrence by mutableStateOf<RingingOccurrence?>(null)

    // タームの表示に入るたびに払い出す番号の最後の値。ミッションのViewModelの鍵に含める。
    // 別のタームを挟んで同じタームへ戻ったとき、前に正解したViewModelを使い回して解かずに止められないようにする。
    // 回転をまたいでも払い出した番号と重ならないよう、保存して引き継ぐ
    private var lastEntrySeed = 0

    /**
     * 鳴動が止まったときに、この画面を閉じるための受け口。currentRingingの見張りと同じ規則で閉じる。
     * 見張りは画面が止まっている間は動かないため、裏にある間に止まった場合もこの合図で閉じる。
     * 合図が届くまでに次の回が鳴り始めていれば、その回を出し続けるため閉じない。
     */
    private val ringingFinishedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (RingingService.currentRinging.value == null) finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lastEntrySeed = savedInstanceState?.getInt(STATE_LAST_ENTRY_SEED) ?: 0

        ContextCompat.registerReceiver(
            this,
            ringingFinishedReceiver,
            IntentFilter(RingingService.ACTION_RINGING_FINISHED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        // 何も鳴っていなければ閉じる。止める要求とこの画面の起動が前後すると、閉じる合図を受け取る前に
        // 鳴動が終わっていることがあり、そのままでは止める対象の無い画面が残る
        val ringing = RingingService.currentRinging.value?.occurrence
        if (ringing == null) {
            finish()
            return
        }
        // 回転で作り直されたときも、起動時のIntentではなく、いま鳴っている回を出す
        occurrence = ringing
        setupLockScreenDisplay()

        lifecycleScope.launch {
            settings = Repositories.settings(this@RingingActivity)
                .observe().first()
        }
        // 鳴動中に次の回や別のタームが鳴り始めたら表示を差し替え、鳴動が止まったら閉じる。
        // 通知は同じ番号で出し直すため、全画面インテントが再び届くとは限らない。
        // 画面のボタンで止めたときも、ここで止まったことを確かめてから閉じる。止める要求が照合で断られたら、
        // 鳴り続けているのに画面だけが無くなることを防ぐため
        lifecycleScope.launch {
            RingingService.currentRinging.collect { status ->
                if (status == null) finish() else occurrence = status.occurrence
            }
        }

        setContent {
            // 鳴動画面も設定で選んだ配色に合わせる
            TermAlarmTheme(appTheme = settings.theme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    // 別のタームに切り替わったら、ミッション画面を出しているかどうかなどの状態を作り直す。
                    // 同じタームの次の回なら、解いている途中のミッションを保ったまま表示だけ差し替える
                    occurrence?.let { current ->
                        key(current.alarmId) {
                            RingingScreen(
                                occurrence = current,
                                nextEntrySeed = { ++lastEntrySeed },
                                onFinish = { finish() },
                            )
                        }
                    }
                }
            }
        }
    }

    // 鳴動画面を出している間に通知から開き直されたときは、いま鳴っている回へ差し替える。
    // Intentの回は届くまでに古くなっていることがあり、それを出すと止める要求が照合で断られ続けるため使わない
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val ringing = RingingService.currentRinging.value?.occurrence
        if (ringing == null) finish() else occurrence = ringing
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_LAST_ENTRY_SEED, lastEntrySeed)
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(ringingFinishedReceiver)
    }

    // ロック画面の上に鳴動画面を表示するためのウィンドウ設定。
    // setShowWhenLocked/setTurnScreenOnはAPI27(O_MR1)以降のみ存在するため、minSdk26端末向けに旧来フラグへフォールバックする
    private fun setupLockScreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            getSystemService(KeyguardManager::class.java)?.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        // 払い出した番号の最後の値を、回転をまたいで引き継ぐための保存の鍵
        private const val STATE_LAST_ENTRY_SEED = "lastEntrySeed"

        /**
         * occurrenceの鳴動画面を開くIntentを組み立てる。
         * 全画面通知と、通知が出せない端末でアプリの入口から開き直すときの両方で使う。
         */
        fun launchIntent(context: Context, occurrence: RingingOccurrence): Intent =
            Intent(context, RingingActivity::class.java).apply {
                putExtra(EXTRA_ALARM_ID, occurrence.alarmId)
                putExtra(EXTRA_TRIGGER_AT_MILLIS, occurrence.triggerAtMillis)
                putExtra(EXTRA_IS_WAKE_CHECK, occurrence.isWakeCheck)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
            }

        /**
         * alarmIdのタームが鳴っていれば鳴動画面を開く。確認画面やタームを終了するミッションをやめたあと、
         * 鳴り続けている鳴動を止められるようにするために用いる。鳴っていなければ何もしない。
         */
        fun openIfRinging(context: Context, alarmId: Long) {
            val ringing = RingingService.currentRinging.value?.occurrence ?: return
            if (ringing.alarmId != alarmId) return
            context.startActivity(launchIntent(context, ringing))
        }

        // 通知のfullScreenIntent/contentIntentに使うPendingIntent。idごとに一意にする
        fun fullScreenPendingIntent(context: Context, occurrence: RingingOccurrence): PendingIntent =
            PendingIntent.getActivity(
                context,
                occurrence.alarmId.toInt(),
                launchIntent(context, occurrence),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}

/**
 * 鳴動画面のメインコンポーネント。
 * design/Ringing.dc.htmlの設計に基づき、9個の要素を上から順に配置する。
 * 解除チャレンジ出題時はミニゲーム画面を表示し、「タームを終了」選択時はMainActivityへ遷移して確認画面を開く。
 * 鳴動が自動で止まったときは、サービスが送る合図で画面ごと閉じるため、ここでは時間を数えない。
 */
@Composable
private fun RingingScreen(
    occurrence: RingingOccurrence,
    nextEntrySeed: () -> Int,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val alarmId = occurrence.alarmId
    // このタームの表示に入ったときの番号。別のタームから戻ると新しい番号になり、回転では保たれる
    val entrySeed = rememberSaveable { nextEntrySeed() }
    var schedule by remember { mutableStateOf<AlarmSchedule?>(null) }
    // 読み込みが終わったか。nullのまま終わった(消された、読めなかった)ときと、まだ読んでいるときを分ける
    var scheduleLoaded by remember { mutableStateOf(false) }
    // 回転しても、同じタームの次の回が鳴り始めても、解除チャレンジの画面から鳴動画面へ戻らないよう残す
    var showGame by rememberSaveable { mutableStateOf(false) }
    val ringingStatus by RingingService.currentRinging.collectAsState()

    // 鳴動中のoccurrenceの実時刻。予約時に意図していた時刻を使うことで、サービス起動の遅延に影響されない
    val occurrenceAt = remember(occurrence) { occurrence.occurrenceAt() }

    LaunchedEffect(alarmId) {
        // 読み込みに失敗しても画面ごと落とさない。落ちるとサービスも巻き添えになり、鳴動が止まる
        schedule = runCatching { Repositories.alarm(context).getById(alarmId) }
            .onFailure { Log.e("RingingActivity", "鳴動中のタームを読めなかった", it) }
            .getOrNull()
        scheduleLoaded = true
    }

    // 正解したときに出していた回の時刻。正解の停止が照合で断られて同じタームの次の回へ切り替わったら、
    // 新しい回のミッションを出し直すために持つ。正解した回のまま鳴っていればnullに戻さない
    var solvedTriggerAtMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    // ミッションのViewModelを作り直した回数。出し直すときに増やし、正解済みの出題を新しい回へ持ち越さない
    var challengeAttempt by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(occurrence) {
        val solved = solvedTriggerAtMillis ?: return@LaunchedEffect
        if (solved == occurrence.triggerAtMillis) return@LaunchedEffect
        // 正解した回はもう鳴っていない。新しい回は鳴動画面から改めて止めさせる
        solvedTriggerAtMillis = null
        showGame = false
        challengeAttempt++
    }

    // 画面に出している回を載せて止める。正解や停止の直後に別の回へ切り替わっていたら、サービスはその回を止めない。
    // 画面はここでは閉じず、鳴動が止まったことを確かめてから閉じる(RingingActivityの見張り)
    val stopWith = { method: StopMethod ->
        if (method == StopMethod.CHALLENGE) solvedTriggerAtMillis = occurrence.triggerAtMillis
        context.startService(RingingService.stopOccurrenceIntent(context, occurrence, method))
    }
    val requiresChallenge = ringingStatus?.takeIf { it.occurrence == occurrence }?.requiresChallenge
    when (ringingScreenMode(scheduleLoaded, schedule, requiresChallenge)) {
        RingingScreenMode.LOADING -> Unit
        RingingScreenMode.STOP_ONLY -> RingingStopOnlyContent(
            occurrenceAt = occurrenceAt,
            onStop = { stopWith(StopMethod.TAP) },
        )
        // タームが無くても出題できる。ViewModelはタームを読めないとき既定の1問を出す
        RingingScreenMode.CHALLENGE_ONLY -> RingingChallenge(
            alarmId = alarmId,
            entrySeed = entrySeed,
            attempt = challengeAttempt,
            occurrenceIndex = 0,
            occurrenceAt = occurrenceAt,
            onSolved = { stopWith(StopMethod.CHALLENGE) },
        )
        RingingScreenMode.NORMAL -> {
            val currentSchedule = schedule ?: return
            val totalCount = remember(currentSchedule) { occurrenceCount(currentSchedule) }
            val remainingCount = remember(currentSchedule, occurrenceAt) {
                remainingOccurrenceCount(currentSchedule, occurrenceAt)
            }
            val currentOccurrenceIndex = remember(currentSchedule, occurrence) {
                ringingOccurrenceIndex(currentSchedule, occurrence)
            }
            // サービスが通知の操作ボタンを選ぶときと同じ判定にする。食い違うと、画面と通知の一方からだけミッションを飛ばせる
            val hasChallenge = remember(currentSchedule, occurrence) {
                ringingRequiresChallenge(currentSchedule, occurrence)
            }

            if (showGame) {
                RingingChallenge(
                    alarmId = alarmId,
                    entrySeed = entrySeed,
                    attempt = challengeAttempt,
                    occurrenceIndex = currentOccurrenceIndex,
                    occurrenceAt = occurrenceAt,
                    onSolved = { stopWith(StopMethod.CHALLENGE) },
                )
            } else {
                RingingContent(
                    isWakeCheck = occurrence.isWakeCheck,
                    schedule = currentSchedule,
                    occurrenceAt = occurrenceAt,
                    totalCount = totalCount,
                    remainingCount = remainingCount,
                    currentOccurrence = currentOccurrenceIndex + 1,
                    currentOccurrenceIndex = currentOccurrenceIndex,
                    showEndTerm = showsEndTermCard(currentSchedule),
                    onStop = {
                        if (hasChallenge) showGame = true else stopWith(StopMethod.TAP)
                    },
                    onEndTerm = {
                        // ここでは鳴動を止めない。寝ぼけたまま鳴動画面で完結させないため、アプリの確認画面で改めて実行させる。
                        // 鳴動は、確認画面でタームを終了させたときに止まる（docs/SPEC.md「鳴動画面の操作」）
                        // 鳴っている回も渡し、確認画面とミッションがその回のセッションを終えられるようにする
                        context.startActivity(endTermFlowIntent(context, occurrence))
                        onFinish()
                    },
                )
            }
        }
    }
}

/**
 * 鳴動を止めるための解除チャレンジ。正解したらonSolvedを呼ぶ。
 * ViewModelはタームごとに1つにする。同じタームの次の回が鳴り始めても、解いている途中の問題を作り直さないため。
 * そのとき上の「何回目か」と時刻を新しい回へ差し替え、問題数を新しい回の数まで引き上げる。
 *
 * @param entrySeed このタームの表示に入ったときの番号。別のタームを挟んで戻ったとき、前のViewModelを使い回さないため鍵へ含める
 * @param attempt 出し直した回数。正解した回が止まらずに次の回へ替わったとき、新しいミッションにするため鍵へ含める
 */
@Composable
private fun RingingChallenge(
    alarmId: Long,
    entrySeed: Int,
    attempt: Int,
    occurrenceIndex: Int,
    occurrenceAt: ZonedDateTime,
    onSolved: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { Repositories.alarm(context) }
    val hasShake = remember { hasShakeSensor(context) }
    val gameViewModel: SkipGameViewModel = viewModel(
        key = "skipgame-$alarmId-$entrySeed-$attempt",
        factory = SkipGameViewModelFactory(
            repository = repository,
            context = context,
            alarmId = alarmId,
            hasShakeSensor = hasShake,
            occurrenceIndex = occurrenceIndex,
        ),
    )
    LaunchedEffect(gameViewModel, occurrenceIndex, occurrenceAt) {
        gameViewModel.moveToOccurrence(occurrenceIndex, occurrenceAt)
    }
    SkipGameScreen(viewModel = gameViewModel, onClose = onSolved)
}

/**
 * 鳴動画面の表示内容を描画するComposable。
 * 9つの要素を上から順に配置し、200%の文字拡大時にもスクロール可能なレイアウトを提供する。
 */
@Composable
internal fun RingingContent(
    schedule: AlarmSchedule,
    occurrenceAt: ZonedDateTime,
    totalCount: Int,
    remainingCount: Int,
    currentOccurrence: Int,
    currentOccurrenceIndex: Int,
    onStop: () -> Unit,
    onEndTerm: () -> Unit,
    modifier: Modifier = Modifier,
    // 「タームを終了」のカードを出すか。通常アラームでは終わらせるタームが無いので出さない
    showEndTerm: Boolean = true,
    // 二度寝チェックとして鳴っているか。何回目かの代わりに用件を出すために用いる
    isWakeCheck: Boolean = false,
) {
    val timePattern = remember { clockTimePattern(false) }
    val timeFormatter = remember(timePattern) { DateTimeFormatter.ofPattern(timePattern, Locale.getDefault()) }

    // 1. 「4回目 / 25回」のラベルテキスト (10sp, 字間0.16em, 主役色)
    // 二度寝チェックは範囲の外で1回だけ鳴るので、何回目かではなく用件を出す
    val occurrenceLabelText = if (isWakeCheck) {
        stringResource(R.string.ringing_wake_check_label)
    } else {
        stringResource(R.string.ringing_occurrence_label, currentOccurrence, totalCount)
    }

    // 2. 鳴っている時刻テキスト (86sp, 太さ200, 等幅数字)
    val occurrenceTimeString = remember(occurrenceAt, timeFormatter) {
        occurrenceAt.format(timeFormatter)
    }

    // 3. 範囲と間隔テキスト (13sp, 薄い文字)
    val rangeAndIntervalText = remember(schedule, timePattern) {
        formatRangeAndInterval(schedule, timePattern)
    }
    // 終了時刻は「9:00まで 残り21回」でも使う
    val endTimeText = remember(schedule.endMinutes, timePattern) {
        formatClockMinutes(schedule.endMinutes, timePattern)
    }

    // 4. 音量レベル (1..5)
    val volumeLevel = rememberAlarmVolumeLevel()

    // 7. 「9:00まで 残り21回」テキスト (12.5sp)
    val remainingText = if (remainingCount > 0) {
        stringResource(R.string.ringing_remaining_until_end, endTimeText, remainingCount)
    } else {
        stringResource(R.string.ringing_remaining_last, endTimeText)
    }

    // 8. 「ストップ」カードの「次は 7:20」テキスト
    val nextTriggerTime = remember(schedule, occurrenceAt) { nextTrigger(schedule, occurrenceAt) }
    val nextOccurrenceText = if (nextTriggerTime != null) {
        stringResource(R.string.ringing_next_occurrence, nextTriggerTime.format(timeFormatter))
    } else {
        stringResource(R.string.ringing_next_none)
    }

    // ステータスバーの下端から余白62dpを確保
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(
                    top = statusBarTop + 62.dp,
                    start = 20.dp,
                    end = 20.dp,
                    bottom = 30.dp,
                ),
        ) {
            // 1〜4: 上部表示（左: 回数ラベル、時刻、範囲間隔 / 右: 音量目盛）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    // 1. 「4回目 / 25回」のラベル。11sp、字間0.16em、主役の色
                    Text(
                        text = occurrenceLabelText,
                        style = TextStyle(
                            fontFamily = ibmPlexMonoFontFamily(400),
                            fontSize = 13.sp,
                            letterSpacing = 0.16.em,
                            color = MaterialTheme.colorScheme.primary,
                        ),
                    )

                    // 2. 鳴っている時刻。86sp、太さ200、等幅数字
                    Text(
                        text = occurrenceTimeString,
                        style = TextStyle(
                            fontFamily = ibmPlexMonoFontFamily(200),
                            fontWeight = FontWeight.W200,
                            fontSize = 86.sp,
                            lineHeight = 76.sp,
                            letterSpacing = (-0.055).em,
                            fontFeatureSettings = "tnum",
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                    )

                    // 3. 範囲と間隔。13sp、薄い文字の色
                    Text(
                        text = rangeAndIntervalText,
                        style = TextStyle(
                            fontFamily = ibmPlexMonoFontFamily(400),
                            fontSize = 13.sp,
                            fontFeatureSettings = "tnum",
                            color = MaterialTheme.customColors.subtleText,
                        ),
                    )
                }

                // 4. 右上に音量の目盛。5本の縦棒で、いまの音量を示す
                VolumeIndicator(volumeLevel = volumeLevel)
            }

            // 5. 18dp空ける
            Spacer(modifier = Modifier.height(18.dp))

            // 6. 鳴動の目盛。高さ12dp
            OccurrenceScaleBar(
                totalCount = totalCount,
                currentIndex = currentOccurrenceIndex,
            )

            // 7. 「9:00まで 残り21回」。12.5sp
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = remainingText,
                style = TextStyle(
                    fontSize = 13.sp,
                    color = MaterialTheme.customColors.subtleText,
                ),
            )

            // 中央のスペーサー（文字拡大時にも最小32dpの間隔を保ち、余った高さを上1:下0.45で分けてボタン群を配置する）
            Spacer(modifier = Modifier.height(32.dp))
            Spacer(modifier = Modifier.weight(1f))

            // 8 & 9: 下部カード群
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 8. 下部に「ストップ」。主役の色で塗ったカード。左にアイコン、「次は 7:20」を添える
                RingingStopCard(
                    nextOccurrenceText = nextOccurrenceText,
                    onClick = onStop,
                )

                // 9. その下に「タームを終了」。枠線だけのカード。右に「>」
                if (showEndTerm) {
                    RingingEndTermCard(
                        onClick = onEndTerm,
                    )
                }
            }

            // ボタン群を下端から浮かせるためのスペーサー（余った高さを上1 : 下0.45で分ける）
            Spacer(modifier = Modifier.weight(0.45f))
        }
    }
}
