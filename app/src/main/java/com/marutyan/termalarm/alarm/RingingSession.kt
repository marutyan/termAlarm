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
 * atで鳴っている回が、そのセッションの何回目か（0始まり）を返す。
 * 鳴動画面の表示、解除チャレンジの有無、記録の「何回目か」が同じ回を指すよう、計算をここへまとめる。
 * 範囲の外で鳴る二度寝チェックでは残りが0回になるため、最後の回として扱われる。
 */
fun ringingOccurrenceIndex(schedule: AlarmSchedule, at: ZonedDateTime): Int =
    // 全回数から「この回より後に残っている回数」と「この回自身」を引いた数が、この回より前に鳴った回数になる
    (occurrenceCount(schedule) - remainingOccurrenceCount(schedule, at) - 1).coerceAtLeast(0)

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
)

/**
 * 止まった回の記録に書く値を求める。
 * 時刻の基準は必ず止まった回(occurrence)の鳴動時刻にする。別のタームへ引き継ぐときに後の回の時刻で数えると、
 * セッションの開始日と何回目かが後の回のものになってしまうため。
 *
 * @param isTimeout 利用者が止めずに鳴り止んだか。trueなら停止時刻を残さない
 * @param explicitStopMethod 停止方法が呼び出し側で決まっているときの値(StopMethodの名前)。nullなら解除チャレンジの有無から決める
 */
fun ringRecordValues(
    schedule: AlarmSchedule,
    occurrence: RingingOccurrence,
    isTimeout: Boolean,
    explicitStopMethod: String?,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): RingRecordValues {
    val at = occurrence.occurrenceAt(zone)
    val occurrenceIndex = ringingOccurrenceIndex(schedule, at)
    val stopMethod = explicitStopMethod ?: when {
        isTimeout -> StopMethod.AUTO_SILENCED.name
        challengeQuestionCount(schedule, occurrenceIndex) > 0 -> StopMethod.CHALLENGE.name
        else -> StopMethod.TAP.name
    }
    return RingRecordValues(
        alarmId = occurrence.alarmId,
        sessionStartEpochDay = sessionStartDate(schedule, at).toEpochDay(),
        scheduledAt = occurrence.triggerAtMillis,
        stoppedAt = if (isTimeout) null else nowMillis,
        stopMethod = stopMethod,
        occurrenceIndex = occurrenceIndex,
    )
}

/**
 * いまどの回が鳴っているかを持ち、鳴動の切り替えと停止の順序を決める。Androidに依存しないので単体テストで確かめられる。
 *
 * 新しい回が鳴り始めるときは、前の回がどのタームでも必ず押し出して返す。押し出された回は放置として記録する。
 * 止める操作は鳴っている回を1度だけ返し、画面と通知の両方から届いても記録が二重にならないようにする。
 * 鳴り始めの準備は時間がかかるため、準備を始めた回に番号を渡し、準備を終えた時点でまだ現在の回かを番号で確かめさせる。
 * 記録の書き込み中にサービスを畳むと書き込みが打ち切られるため、鳴っている回も書き込み中の記録も無いときだけ畳めると答える。
 *
 * スレッドに対して安全ではない。呼び出し側(RingingService)はメインスレッドからだけ操作する。
 *
 * @param currentFlow 鳴っている回を外へ見せる置き場所。サービスの外(アプリの入口)からも読めるよう、呼び出し側が渡す
 */
class RingingSessionTracker(
    private val currentFlow: MutableStateFlow<RingingOccurrence?> = MutableStateFlow(null),
) {

    /** [start]の結果。tokenは準備を終えたときに[isCurrent]で使う番号、replacedは押し出された前の回 */
    data class Started(val token: Long, val replaced: RingingOccurrence?)

    // 鳴っている回と、その回を後から見分けるための番号の組。同じ回が2度届いても番号で区別できる
    private data class Active(val occurrence: RingingOccurrence, val token: Long)

    private var active: Active? = null

    // 最後に払い出した番号。回ごとに1ずつ増やし、同じ番号を2度使わない
    private var lastToken = 0L

    // 書き込みが終わっていない記録の件数。0になるまでサービスを畳まない
    private var pendingRecords = 0

    /** 鳴っている回。鳴っていなければnull。アプリの入口が鳴動画面を開くかどうかの判断に使う */
    val current: StateFlow<RingingOccurrence?> = currentFlow.asStateFlow()

    /** 鳴っている回があるか */
    val isRinging: Boolean get() = active != null

    /** サービスを畳んでよいか。鳴っている回も、書き込み中の記録も無いときだけtrue */
    val canFinish: Boolean get() = active == null && pendingRecords == 0

    /** occurrenceを鳴っている回にする。前の回があれば、同じタームでも別のタームでも押し出して返す */
    fun start(occurrence: RingingOccurrence): Started {
        val replaced = active?.occurrence
        val token = ++lastToken
        active = Active(occurrence, token)
        currentFlow.value = occurrence
        return Started(token, replaced)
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
