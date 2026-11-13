package com.marutyan.termalarm.ui.skipgame

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.marutyan.termalarm.alarm.AlarmSchedulerStore
import com.marutyan.termalarm.alarm.RingingOccurrence
import com.marutyan.termalarm.alarm.RingingService
import com.marutyan.termalarm.alarm.termEndSessionTime
import com.marutyan.termalarm.alarm.ScheduleStore
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.data.SettingsRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.AppSettings
import com.marutyan.termalarm.domain.GameQuestion
import com.marutyan.termalarm.domain.GameType
import com.marutyan.termalarm.domain.StopMethod
import com.marutyan.termalarm.domain.challengeQuestionCount
import com.marutyan.termalarm.domain.generateGameQuestion
import com.marutyan.termalarm.domain.judgeGameAnswer
import com.marutyan.termalarm.domain.occurrenceCount
import com.marutyan.termalarm.domain.playableGameTypes
import com.marutyan.termalarm.domain.remainingOccurrenceCount
import com.marutyan.termalarm.ui.common.clockTimePattern
import com.marutyan.termalarm.ui.common.formatRangeAndInterval
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

/**
 * 解除チャレンジ（ミニゲーム）画面のUI状態。
 * 上部の鳴動・ターム情報、複数問の出題進捗、現在の出題問題、および成否状態を保持するために用いる。
 */
data class SkipGameUiState(
    /** データ読み込み中かどうかを表す。初期化完了までインジケータを表示するために用いる。 */
    val isLoading: Boolean = true,
    /** アラームのラベル文字列。画面ヘッダーやダイアログで対象タームを識別するために用いる。 */
    val scheduleLabel: String = "",
    /** タームの開始時刻（0〜1439分）。範囲表示を組み立てるために用いる。 */
    val startMinutes: Int = 0,
    /** タームの終了時刻（0〜1439分）。範囲表示を組み立てるために用いる。 */
    val endMinutes: Int = 0,
    /** ターム全体の総鳴動回数。目盛バーの総スロット数表示に用いる。 */
    val totalOccurrences: Int = 0,
    /** 現在の鳴動回（1始まり）。「4回目 / 25回」の現在値を表示するために用いる。 */
    val currentOccurrence: Int = 1,
    /** 現在の鳴動インデックス（0始まり）。目盛バーの現在位置や出題数計算に用いる。 */
    val currentOccurrenceIndex: Int = 0,
    /** 鳴動時刻のフォーマット済み文字列（例: "7:15"）。大きく表示する時刻に用いる。 */
    val occurrenceTimeString: String = "",
    /** 範囲と間隔のフォーマット済み文字列（例: "7:00 – 9:00 · 5分ごと"）。サブ情報表示に用いる。 */
    val rangeAndIntervalText: String = "",
    /** 今回のチャレンジで解くべき問題の総数。進捗表示や全問正解判定に用いる。 */
    val totalQuestions: Int = 1,
    /** 現在挑戦中の問題番号インデックス（0始まり）。「3問中1問目」の表示や進捗管理に用いる。 */
    val currentQuestionIndex: Int = 0,
    /** 現在出題中の問題データ。種類別のゲーム画面を描画するために用いる。 */
    val question: GameQuestion? = null,
    /**
     * 出題のたびに1ずつ増える番号。同じ種類の問題はdata classとして等しくなることがあるため、
     * 画面はこの番号でゲームの状態（回数や入力途中の値、センサーの登録）を作り直す。
     */
    val questionId: Int = 0,
    /** 直前の回答が不正解だったことを示すフラグ。再試行時の案内や通知表示に用いる。 */
    val justFailed: Boolean = false,
    /** 全問正解してチャレンジを達成したことを示すフラグ。画面終了や停止処理のトリガーに用いる。 */
    val isSuccess: Boolean = false,
    /** ターム終了目的のチャレンジかどうかを表す。全問正解時に当日終了を実行するかどうかの切り替えに用いる。 */
    val isTermEnd: Boolean = false,
)

/**
 * 解除チャレンジ画面のViewModel。
 * 設定や端末センサーに応じた問題生成、正誤判定、複数問題の進行管理、および終了処理を担う。
 */
class SkipGameViewModel(
    private val repository: AlarmRepository,
    context: Context? = null,
    private val alarmId: Long,
    hasShakeSensor: Boolean,
    private val occurrenceIndex: Int? = null,
    private val random: Random = Random.Default,
    private val settingsRepository: SettingsRepository? = null,
    scheduleStore: ScheduleStore? = null,
    private val timePattern: () -> String = { clockTimePattern(false) },
    // いま鳴っている回。タームを終了させるとき、終わらせるセッションをこの回から決める。テストでは差し替える
    private val ringingOccurrence: () -> RingingOccurrence? = { RingingService.currentRinging.value?.occurrence },
) : ViewModel() {

    // PendingIntent発行やRoomアクセスにはApplication Contextで十分なため、生成時点で切り替えて保持する
    private val appContext: Context? = context?.applicationContext

    // ターム終了の保存と予約の片付けを任せる先。他の画面と同じ入口を通す
    private val scheduleStore: ScheduleStore? = scheduleStore ?: appContext?.let { AlarmSchedulerStore(it) }

    // ターム終了目的かどうか（occurrenceIndexが渡されていない場合はターム終了とみなす）
    private val isTermEndScenario: Boolean = (occurrenceIndex == null)

    var uiState by mutableStateOf(SkipGameUiState(isTermEnd = isTermEndScenario))
        private set

    // 設定で有効にした種類。センサーが使えないと分かったときに出題できる種類を求め直すため保持する
    private var enabledGames: Set<GameType> = GameType.entries.toSet()

    // 加速度センサーを使えるか。端末に無い場合に加え、登録に失敗した場合もfalseにする
    private var hasAccelerometer: Boolean = hasShakeSensor

    // 全問正解の処理を始めたか。決定の連打でターム終了が2回走らないようにする
    private var isCompleting = false

    // 読み込んだターム。タームを終了させるときに、鳴っている回のセッションを求めるために使う。消されていればnull
    private var schedule: AlarmSchedule? = null

    // 出題できる種類。1つも無い設定（センサーの無い端末で振るだけ等）でも出題が止まらないよう計算にする
    private val allowedTypes: Set<GameType>
        get() = playableGameTypes(enabledGames, hasAccelerometer).ifEmpty { setOf(GameType.ARITHMETIC) }

    init {
        viewModelScope.launch {
            val schedule = repository.getById(alarmId)
            this@SkipGameViewModel.schedule = schedule
            val settingsRepo = settingsRepository ?: appContext?.let { Repositories.settings(it) }
            val settings = settingsRepo?.observe()?.first() ?: AppSettings()
            enabledGames = settings.enabledGames

            if (schedule != null) {
                val totalCount = occurrenceCount(schedule)
                val now = ZonedDateTime.now()
                val remainingCount = remainingOccurrenceCount(schedule, now)
                val currentOcc = (totalCount - remainingCount).coerceAtLeast(1)
                val currentIdx = occurrenceIndex ?: (currentOcc - 1).coerceAtLeast(0)

                // 出題数はdomainの関数から取得する
                val totalQ = if (occurrenceIndex != null) {
                    challengeQuestionCount(schedule, occurrenceIndex).coerceAtLeast(1)
                } else {
                    challengeQuestionCount(schedule, 1.0).coerceAtLeast(1)
                }

                val pattern = resolveTimePattern()
                val timeFormatter = DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
                val timeStr = now.format(timeFormatter)
                val rangeAndInterval = formatRangeAndInterval(schedule, pattern)

                uiState = uiState.copy(
                    isLoading = false,
                    scheduleLabel = schedule.label,
                    startMinutes = schedule.startMinutes,
                    endMinutes = schedule.endMinutes,
                    totalOccurrences = totalCount,
                    currentOccurrence = currentOcc,
                    currentOccurrenceIndex = currentIdx,
                    occurrenceTimeString = timeStr,
                    rangeAndIntervalText = rangeAndInterval,
                    totalQuestions = totalQ,
                    currentQuestionIndex = 0,
                    isTermEnd = isTermEndScenario,
                ).withNewQuestion()
            } else {
                // スケジュールが見つからない場合でも空画面にならないようフォールバック生成を行う
                uiState = uiState.copy(
                    isLoading = false,
                    totalQuestions = 1,
                    isTermEnd = isTermEndScenario,
                ).withNewQuestion()
            }
        }
    }

    /**
     * 時刻の表示形式を端末の設定から取り出す。
     * 取り出せない場合も出題は続けたいので、ログを残して24時間表記へ倒す。
     */
    private fun resolveTimePattern(): String = try {
        timePattern()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(LOG_TAG, "時刻の表示形式を取得できないため既定の形式を使う", e)
        FALLBACK_TIME_PATTERN
    }

    // 新しい問題と、出題ごとに一意な番号をそろえて入れる。問題の差し替えは必ずここを通す。
    // 今出ている問題の種類を「前の種類」として渡し、不正解の出し直しも含めて同じ種類を続けない。
    // まだ出していない1問目は、前の鳴動で最後に出した種類を「前の種類」にし、回をまたいでも続けない。
    // 問題番号は、呼び出し側が先に進めたcurrentQuestionIndexを使う
    private fun SkipGameUiState.withNewQuestion(): SkipGameUiState {
        val next = generateGameQuestion(
            random = random,
            allowedTypes = allowedTypes,
            previousType = question?.type ?: lastQuestionType,
            questionIndex = currentQuestionIndex,
        )
        lastQuestionType = next.type
        return copy(question = next, questionId = questionId + 1)
    }

    /**
     * ユーザーの回答を判定する。
     * domain.judgeGameAnswerで正誤を評価し、正解なら次の問題へ進むか全問正解処理を行い、不正解なら再出題する。
     */
    fun submitAnswer(answer: String) {
        if (isCompleting) return
        val question = uiState.question ?: return
        if (judgeGameAnswer(question, answer)) {
            val nextIndex = uiState.currentQuestionIndex + 1
            if (nextIndex >= uiState.totalQuestions) {
                // 全問正解時の処理。保存が終わるまでの間に届いた回答は受け付けない
                isCompleting = true
                viewModelScope.launch {
                    if (isTermEndScenario) {
                        // 保存と予約の入れ直し、曜日なしタームのオフまでを1か所へ任せる。
                        // このタームが鳴っていれば、いまの時刻ではなく鳴っている回のセッションを終える
                        val now = ZonedDateTime.now()
                        val endAt = schedule?.let { termEndSessionTime(it, ringingOccurrence(), now) } ?: now
                        scheduleStore?.endSession(alarmId, endAt)
                        // 鳴動画面の「タームを終了」から来たときは、まだ鳴っている。ミッションに正解したので、正解として止める
                        appContext?.let { RingingService.stopTermIfRinging(it, alarmId, StopMethod.CHALLENGE) }
                    }
                    uiState = uiState.copy(isSuccess = true, justFailed = false)
                }
            } else {
                // 次の問題へ進む
                uiState = uiState.copy(
                    currentQuestionIndex = nextIndex,
                    justFailed = false,
                ).withNewQuestion()
            }
        } else {
            // 間違えたら問題をやり直す（アラームは止まらない）
            uiState = uiState.copy(justFailed = true).withNewQuestion()
        }
    }

    /**
     * 加速度センサーの登録に失敗したときに画面から呼ぶ。
     * 振ると歩くを以後の出題から外し、今の問題を出題できる種類で出し直す。利用者の誤りではないため不正解扱いにしない。
     */
    fun onAccelerometerUnavailable() {
        if (!hasAccelerometer) return
        hasAccelerometer = false
        uiState = uiState.withNewQuestion()
    }

    /**
     * 不正解の通知表示を消費してリセットする。
     * スナックバー等の案内表示が重複して出続けるのを防ぐために用いる。
     */
    fun consumeFailureNotice() {
        uiState = uiState.copy(justFailed = false)
    }

    companion object {
        /**
         * このプロセスで最後に出した問題の種類。鳴動の回ごとにViewModelを作り直しても、前の回と同じ種類を続けないために持つ。
         * 保存はしない。プロセスが終われば忘れてよい。ViewModelはメインスレッドからだけ触る。
         */
        internal var lastQuestionType: GameType? = null
    }
}

// ログの発生元を示す名前
private const val LOG_TAG = "SkipGameViewModel"

// 端末の時刻形式を取り出せないときに使う24時間表記
private const val FALLBACK_TIME_PATTERN = "H:mm"

/**
 * SkipGameViewModelを生成するためのViewModelFactory。
 * リポジトリやコンテキスト、対象アラームID、センサー有無などの依存を注入してインスタンスを構築するために用いる。
 */
class SkipGameViewModelFactory(
    private val repository: AlarmRepository,
    private val context: Context,
    private val alarmId: Long,
    private val hasShakeSensor: Boolean,
    private val occurrenceIndex: Int? = null,
    private val random: Random = Random.Default,
    private val settingsRepository: SettingsRepository? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        SkipGameViewModel(repository, context, alarmId, hasShakeSensor, occurrenceIndex, random, settingsRepository) as T
}
