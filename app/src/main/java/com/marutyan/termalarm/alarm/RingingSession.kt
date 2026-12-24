package com.marutyan.termalarm.alarm

import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.StopMethod
import com.marutyan.termalarm.domain.challengeQuestionCount
import com.marutyan.termalarm.domain.occurrenceCount
import com.marutyan.termalarm.domain.remainingOccurrenceCount
import com.marutyan.termalarm.domain.sessionStartDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 鳴っている1回分の鳴動。どのタームの、いつの回か、二度寝チェックかを持つ。
 * サービス、鳴動画面、アプリの入口が同じ回を指していることを確かめるために、この組で受け渡す。
 */
data class RingingOccurrence(
    val alarmId: Long,
    // 予約時に意図していた鳴動時刻（epoch millis）。サービスの起動が遅れても、この時刻で回数を数える
    val triggerAtMillis: Long,
    val isWakeCheck: Boolean,
) {
    /** 鳴動時刻を端末のタイムゾーンの日時にする。残り回数とセッションの判定はこの日時を基準にする */
    fun occurrenceAt(zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(triggerAtMillis), zone)
}

/**
 * 鳴っている回が、そのセッションの何回目か（0始まり）を返す。
 * 鳴動画面の表示、解除チャレンジの有無、記録の「何回目か」が同じ回を指すよう、計算をここへまとめる。
 * 二度寝チェックはタームの範囲の外で鳴るため、時刻から数えずに最後の回として扱う。
 * 時刻から数えると、日をまたいだ直後のチェックが翌日のセッションの1回目に数えられてしまう。
 */
fun ringingOccurrenceIndex(
    schedule: AlarmSchedule,
    occurrence: RingingOccurrence,
    zone: ZoneId = ZoneId.systemDefault(),
): Int {
    val total = occurrenceCount(schedule)
    if (occurrence.isWakeCheck) return (total - 1).coerceAtLeast(0)
    // 全回数から「この回より後に残っている回数」と「この回自身」を引いた数が、この回より前に鳴った回数になる
    return (total - remainingOccurrenceCount(schedule, occurrence.occurrenceAt(zone)) - 1).coerceAtLeast(0)
}

/**
 * その回を止めるのに解除チャレンジの正解が要るか。
 * 鳴動画面の「ストップ」、通知の操作ボタン、外部からの停止要求が、同じ判定で問題を出す回を見分けるために用いる。
 */
fun ringingRequiresChallenge(
    schedule: AlarmSchedule,
    occurrence: RingingOccurrence,
    zone: ZoneId = ZoneId.systemDefault(),
): Boolean = challengeQuestionCount(schedule, ringingOccurrenceIndex(schedule, occurrence, zone)) > 0

/**
 * 二度寝チェックが属するセッションの開始日を返す。チェックの直前に終わったセッション（最後の回のセッション）の開始日になる。
 * チェックは範囲の外の時刻に鳴るため、その時刻からセッションを求めると、日をまたぐ直前に終わるタームでは
 * 翌日の、まだ存在しないセッションになってしまう。開始時刻がチェックより後になる日は、まだ始まっていないので前日へ戻す。
 */
fun wakeCheckSessionStart(schedule: AlarmSchedule, at: ZonedDateTime): LocalDate {
    val candidate = sessionStartDate(schedule, at)
    val candidateStart = candidate
        .atTime(LocalTime.of(schedule.startMinutes / 60, schedule.startMinutes % 60))
        .atZone(at.zone)
    return if (candidateStart.isAfter(at)) candidate.minusDays(1) else candidate
}

/**
 * 鳴動1回分の記録に書く値。WakeRecordRepository.recordの引数と同じ並びで持つ。
 * stoppedAtは放置で鳴り止んだ回ではnullにする。
 */
data class RingRecordValues(
    val alarmId: Long,
    val sessionStartEpochDay: Long,
    val scheduledAt: Long,
    val stoppedAt: Long?,
    val stopMethod: String,
    val occurrenceIndex: Int,
    val isWakeCheck: Boolean,
)

/**
 * 止まった回の記録に書く値を求める。
 * 時刻の基準は必ず止まった回(occurrence)の鳴動時刻にする。別のタームへ引き継ぐときに後の回の時刻で数えると、
 * セッションの開始日と何回目かが後の回のものになってしまうため。
 *
 * @param stopMethod 実際に止めた方法。問題の有無から推測せず、止めた経路が決めた値を渡す。
 *   AUTO_SILENCEDなら利用者は止めていないので、停止時刻を残さない
 */
fun ringRecordValues(
    schedule: AlarmSchedule,
    occurrence: RingingOccurrence,
    stopMethod: StopMethod,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): RingRecordValues {
    val at = occurrence.occurrenceAt(zone)
    val sessionStart = if (occurrence.isWakeCheck) wakeCheckSessionStart(schedule, at) else sessionStartDate(schedule, at)
    return RingRecordValues(
        alarmId = occurrence.alarmId,
        sessionStartEpochDay = sessionStart.toEpochDay(),
        scheduledAt = occurrence.triggerAtMillis,
        stoppedAt = if (stopMethod == StopMethod.AUTO_SILENCED) null else nowMillis,
        stopMethod = stopMethod.name,
        occurrenceIndex = ringingOccurrenceIndex(schedule, occurrence, zone),
        isWakeCheck = occurrence.isWakeCheck,
    )
}

/**
 * 鳴っている回と、その回を止めるのに解除チャレンジの正解が要るか。サービスの外へ見せる鳴動の状態。
 * requiresChallengeはタームを読み終えるまで分からないためnullにする。
 */
data class RingingStatus(
    val occurrence: RingingOccurrence,
    val requiresChallenge: Boolean?,
) {
    /**
     * 停止方法methodの要求で止めてよいか。問題を出す回は、ミッションに正解したとき(CHALLENGE)だけ止める。
     * 読み込み中(null)も問題を出す回かもしれないので、正解以外では止めない。
     * 通知の「停止」や外部アプリからの停止要求で、ミッションを飛ばせないようにするため。
     */
    fun acceptsStop(method: StopMethod?): Boolean =
        method == StopMethod.CHALLENGE || requiresChallenge == false
}

/**
 * タームを終了させるときに、終わらせるセッションを指す時刻を返す。endSessionはこの時刻が属するセッションを終える。
 * そのタームが鳴っているなら、いまの時刻ではなく鳴っている回のセッションを指す。二度寝チェックは範囲の外で鳴るため、
 * いまの時刻を渡すと、日をまたいだ直後のチェックから終了したときに、まだ始まっていない今夜のセッションを飛ばしてしまう。
 * 鳴っていなければnowを返す。
 */
fun termEndSessionTime(
    schedule: AlarmSchedule,
    ringing: RingingOccurrence?,
    now: ZonedDateTime,
    zone: ZoneId = ZoneId.systemDefault(),
): ZonedDateTime {
    if (ringing == null || ringing.alarmId != schedule.id) return now
    val at = ringing.occurrenceAt(zone)
    if (!ringing.isWakeCheck) return at
    // 二度寝チェックの元のセッションの開始時刻。その時刻はそのセッションの開始日に属する
    return wakeCheckSessionStart(schedule, at)
        .atTime(LocalTime.of(schedule.startMinutes / 60, schedule.startMinutes % 60))
        .atZone(zone)
}

/**
 * アプリの入口で、鳴っている回の鳴動画面を開くか。
 * 鳴動画面の「タームを終了」から始まった流れ(確認画面とミッション)の途中で、流れを始めた回がまだ鳴っていれば開かない。
 * 開くと確認画面やミッションの上に重なり、終了させられなくなるため。別の回(別のタームや次の回)が鳴っていれば開く。
 *
 * @param endTermFlow 流れを始めたときに鳴っていた回。流れの外ならnull
 */
fun shouldOpenRingingScreen(ringing: RingingOccurrence, endTermFlow: RingingOccurrence?): Boolean =
    ringing != endTermFlow

/**
 * タームを終了する流れの目印を残しておくか。流れを始めた回がもう鳴っていない(止まった、別の回に替わった)なら消す。
 * 残すと、自動消音から翌朝の鳴動までアプリが裏にあったとき、開いた途端に前夜の確認画面が鳴動画面より前に出てしまう。
 */
fun keepsEndTermFlowMark(endTermFlow: RingingOccurrence?, ringing: RingingOccurrence?): Boolean =
    endTermFlow != null && endTermFlow == ringing

/** 鳴動画面に「タームを終了」のカードを出すか。通常アラーム(開始と終了が同じ)には終わらせるタームが無く、確認画面も出ないため出さない */
fun showsEndTermCard(schedule: AlarmSchedule): Boolean = !schedule.isSingleAlarm

/** 鳴動画面に何を出すか。タームを読めたかと、問題を出す回かで決まる */
enum class RingingScreenMode {
    /** タームを読み込んでいる。まだ何も出さない */
    LOADING,

    /** タームを読めた。いつもの鳴動画面を出す */
    NORMAL,

    /** タームを読めず、問題を出さない回。止めるボタンだけを出す */
    STOP_ONLY,

    /** タームを読めず、問題を出す回か分からない回も含む。ミッションへ直接進め、正解で止めさせる */
    CHALLENGE_ONLY,
}

/**
 * 鳴動画面の出し方を決める。タームが消されたり読めなかったりしても空白にしないため、
 * 問題を出さない回なら止めるボタン、それ以外ならミッションを出す。
 * 消されたことを理由に止めると、ミッションを飛ばす抜け道になるため止めない。
 *
 * @param loaded タームの読み込みが終わったか(結果がnullでも終わっていればtrue)
 * @param requiresChallenge サービスが判定した、止めるのに正解が要るか。判定前ならnull
 */
fun ringingScreenMode(loaded: Boolean, schedule: AlarmSchedule?, requiresChallenge: Boolean?): RingingScreenMode = when {
    !loaded -> RingingScreenMode.LOADING
    schedule != null -> RingingScreenMode.NORMAL
    requiresChallenge == false -> RingingScreenMode.STOP_ONLY
    else -> RingingScreenMode.CHALLENGE_ONLY
}

/**
 * いまどの回が鳴っているかを持ち、鳴動の切り替えと停止の順序を決める。Androidに依存しないので単体テストで確かめられる。
 *
 * 新しい回が鳴り始めるときは、前の回がどのタームでも必ず押し出して返す。押し出された回は放置として記録する。
 * 止める操作は鳴っている回を1度だけ返し、画面と通知の両方から届いても記録が二重にならないようにする。
 * 利用者からの停止要求は[RingingStatus.acceptsStop]で選り分け、問題を出す回は正解したときだけ止める。
 * 鳴り始めの準備は時間がかかるため、準備を始めた回に番号を渡し、準備を終えた時点でまだ現在の回かを番号で確かめさせる。
 * 記録の書き込み中にサービスを畳むと書き込みが打ち切られるため、鳴っている回も書き込み中の記録も無いときだけ畳めると答える。
 *
 * スレッドに対して安全ではない。呼び出し側(RingingService)はメインスレッドからだけ操作する。
 *
 * @param currentFlow 鳴動の状態を外へ見せる置き場所。サービスの外(アプリの入口)からも読めるよう、呼び出し側が渡す
 */
class RingingSessionTracker(
    private val currentFlow: MutableStateFlow<RingingStatus?> = MutableStateFlow(null),
) {

    /** [start]の結果。tokenは準備を終えたときに[isCurrent]で使う番号、replacedは押し出された前の回 */
    data class Started(val token: Long, val replaced: RingingOccurrence?)

    // 鳴動の状態と、その回を後から見分けるための番号の組。同じ回が2度届いても番号で区別できる
    private data class Active(val status: RingingStatus, val token: Long) {
        val occurrence: RingingOccurrence get() = status.occurrence
    }

    private var active: Active? = null

    // 最後に払い出した番号。回ごとに1ずつ増やし、同じ番号を2度使わない
    private var lastToken = 0L

    // 書き込みが終わっていない記録の件数。0になるまでサービスを畳まない
    private var pendingRecords = 0

    /** 鳴動の状態。鳴っていなければnull。アプリの入口が鳴動画面を開くかどうかの判断に使う */
    val current: StateFlow<RingingStatus?> = currentFlow.asStateFlow()

    /** 鳴っている回があるか */
    val isRinging: Boolean get() = active != null

    /** サービスを畳んでよいか。鳴っている回も、書き込み中の記録も無いときだけtrue */
    val canFinish: Boolean get() = active == null && pendingRecords == 0

    /**
     * occurrenceを鳴っている回にする。前の回があれば、同じタームでも別のタームでも押し出して返す。
     * いま鳴っている回とまったく同じ回が2度届いたときはnullを返し、何も変えない。
     * 押し出すと、同じ予定時刻の記録が「放置」と実際の停止の2行になってしまうため。
     */
    fun start(occurrence: RingingOccurrence): Started? {
        if (active?.occurrence == occurrence) return null
        val replaced = active?.occurrence
        val token = ++lastToken
        val status = RingingStatus(occurrence, requiresChallenge = null)
        active = Active(status, token)
        currentFlow.value = status
        return Started(token, replaced)
    }

    /** タームを読み終えて、tokenの回を止めるのに正解が要るかが分かったときに呼ぶ。その回がもう鳴っていなければ何もしない */
    fun markRequiresChallenge(token: Long, requiresChallenge: Boolean) {
        val current = active ?: return
        if (current.token != token) return
        val status = current.status.copy(requiresChallenge = requiresChallenge)
        active = current.copy(status = status)
        currentFlow.value = status
    }

    /** tokenを受け取った回が、まだ鳴っている回か。後から別の回が始まっていたり止められていたりすればfalse */
    fun isCurrent(token: Long): Boolean = active?.token == token

    /**
     * 鳴っている回を止めて返す。鳴っていなければnullを返し、呼び出し側は何も記録しない。
     * tokenを渡したときは、その回がまだ鳴っている場合だけ止める。自動消音の予約が、後から始まった回を止めないようにするため。
     */
    fun stop(token: Long? = null): RingingOccurrence? {
        val stopped = active ?: return null
        if (token != null && stopped.token != token) return null
        active = null
        currentFlow.value = null
        return stopped.occurrence
    }

    /**
     * 利用者からの停止要求を受け、受け付けたときだけ鳴っている回を止めて返す。
     * 鳴っていない、問題を出す回なのに正解ではない、指定した回と別の回が鳴っている、のいずれかならnullを返す。
     * alarmIdは「このタームが鳴っていれば止める」要求(タームの終了)で、別のタームの鳴動を止めないために渡す。
     * triggerAtMillisも渡すと、その回のときだけ止める。鳴動画面で正解した直後に別の回へ切り替わっていたとき、
     * 切り替わった後の回をミッションなしで止めないため。
     */
    fun stopOnRequest(
        method: StopMethod?,
        alarmId: Long? = null,
        triggerAtMillis: Long? = null,
    ): RingingOccurrence? {
        val current = active ?: return null
        if (alarmId != null && current.occurrence.alarmId != alarmId) return null
        if (triggerAtMillis != null && current.occurrence.triggerAtMillis != triggerAtMillis) return null
        if (!current.status.acceptsStop(method)) return null
        return stop()
    }

    /** 止まった回の記録と次回の予約を書き始めるときに呼ぶ。終わったら必ず[finishRecord]を呼ぶ */
    fun beginRecord() {
        pendingRecords++
    }

    /** [beginRecord]で始めた書き込みが、成功か失敗かにかかわらず終わったときに呼ぶ */
    fun finishRecord() {
        pendingRecords = (pendingRecords - 1).coerceAtLeast(0)
    }

    /**
     * サービスが破棄されたときに、鳴っている回を消す。
     * 外へ見せる置き場所はサービスより長く残るため、消さないと鳴っていないのに鳴動画面を開いてしまう。
     */
    fun reset() {
        active = null
        pendingRecords = 0
        currentFlow.value = null
    }
}
