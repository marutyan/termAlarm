package com.marutyan.termalarm.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 鳴動の停止方法を表す列挙型。
 * チャレンジ正解、押して停止、放置による自動消音の別を記録し、起床傾向の分析に用いる。
 */
enum class StopMethod {
    /** 問題に正解して停止した */
    CHALLENGE,

    /** 問題を出さない設定で、押して停止した */
    TAP,

    /** 放置され、一定時間後に自動で鳴り止んだ */
    AUTO_SILENCED,
}

/**
 * 鳴動1回ごとの記録を表すモデル。
 * 予定時刻や実際の停止時刻、停止方法、セッション内の回数を保持し、実績の集計に用いる。
 */
data class RingRecord(
    val scheduledAt: ZonedDateTime, // 鳴るはずだった時刻
    val stoppedAt: ZonedDateTime?, // 実際に止めた時刻。放置して自動消音されたなら null
    val stopMethod: StopMethod, // 止め方
    val occurrenceIndex: Int, // そのセッションの何回目か。0始まり
    val isWakeCheck: Boolean = false, // 二度寝チェックの鳴動か。ターム内の通常の回ならfalse
)

/**
 * 1つのセッション全体の記録を表すモデル。
 * セッション開始日、範囲開始時刻、各鳴動の記録列を保持し、セッション単位の起床実績集計に用いる。
 */
data class SessionRecord(
    val alarmId: Long, // どのタームの記録か。同じ日に複数のタームがあると、これが無いと見分けられない
    val sessionStart: LocalDate, // セッションの開始日
    val rangeStartAt: ZonedDateTime, // 範囲の開始時刻。記録した時点の事実であり、後から設定を変えても動かない
    val rings: List<RingRecord>, // そのセッションの通常の回の記録。occurrenceIndex の昇順。二度寝チェックは含めない
    val wakeChecks: List<RingRecord> = emptyList(), // 二度寝チェックの記録。起床の集計には使わず、データとして残すだけ
)

/**
 * 複数セッションにわたる起床実績の平均値を表すモデル。
 * 起床とみなした回の平均と所要分数の平均を保持する。
 */
data class WakeAverages(
    val averageOccurrence: Double,
    val averageDurationMinutes: Double,
)

/**
 * そのセッションで起床とみなした回の記録を返す。起床とみなせなければnullを返す。
 * 最後の回を止めていればその回を起床とみなす。最後の回が放置（AUTO_SILENCED）なら、
 * 途中で止めた回があっても起床なしとする。止めた後にまた寝ていたことになり、数字を良く見せないため（SPEC「数字を良く見せるための加工はしない」）。
 */
private fun wakeRing(session: SessionRecord): RingRecord? =
    session.rings.lastOrNull()?.takeIf { it.stopMethod != StopMethod.AUTO_SILENCED && it.stoppedAt != null }

/**
 * そのセッションで「起床とみなした回」が何回目か（1始まり）を求める。起床とみなせなければnullを返す。
 */
fun wakeOccurrence(session: SessionRecord): Int? =
    wakeRing(session)?.let { it.occurrenceIndex + 1 }

/**
 * 範囲の開始から起床までの所要分数（分単位）を求める。
 * rangeStartAt から「起床とみなした回」の stoppedAt までの分数を計算する。起床とみなせなければ null を返す。
 */
fun wakeDurationMinutes(session: SessionRecord): Long? {
    val stoppedAt = wakeRing(session)?.stoppedAt ?: return null
    return Duration.between(session.rangeStartAt, stoppedAt).toMinutes()
}

/**
 * タームの設定から、開始日sessionStartのセッションの範囲が終わる時刻を求める。
 * 終了時刻が開始時刻より前なら日をまたぐタームとして翌日の終了時刻にする（ScheduleCalculatorの日またぎの判定と同じ規則）。
 */
fun sessionRangeEndAt(schedule: AlarmSchedule, sessionStart: LocalDate, zone: ZoneId): ZonedDateTime {
    val endDate = if (crossesMidnight(schedule)) sessionStart.plusDays(1) else sessionStart
    return LocalDateTime.of(endDate, LocalTime.MIDNIGHT)
        .plusMinutes(schedule.endMinutes.toLong())
        .atZone(zone)
}

/**
 * そのセッションの結果がnowの時点でまだ決まっていない（進行中）かを返す。進行中のセッションは平均から除き、一覧では進行中と出す。
 *
 * scheduleはそのセッションのターム。タームが削除されて分からない（null）場合は、進行中ではないとみなす。
 * 「タームを終了」したセッション（skippedSessionStartがそのセッションの開始日）は、起きてタームを終えたので進行中としない。
 * 範囲の終了時刻より前は進行中とする。終了時刻を過ぎても、最後の回の記録がまだ無ければ進行中とする。
 * 最後の回は止めるか自動消音されるまで記録されないため、その間に集計すると最後の回が抜けた結果になってしまう。
 * silenceAfterMinutes（自動消音までの分数）があれば、終了時刻にその分数を足した時刻を進行中の上限とする。
 * 記録が書かれないまま終わった場合（端末の電源が切れていたなど）に、いつまでも進行中のまま残らないようにするため。
 * nullなら自動消音されないが、同じ理由で終了時刻から[ONGOING_LIMIT_WITHOUT_SILENCE_HOURS]時間を上限にする。
 * 終了時刻と回数はいまのタームの設定から求めるため、範囲を後から変えると判定もそれに従う。
 */
fun isSessionOngoing(
    session: SessionRecord,
    schedule: AlarmSchedule?,
    now: ZonedDateTime,
    silenceAfterMinutes: Int?,
): Boolean {
    if (schedule == null) return false
    if (schedule.skippedSessionStart == session.sessionStart) return false
    val rangeEndAt = sessionRangeEndAt(schedule, session.sessionStart, now.zone)
    if (now.isBefore(rangeEndAt)) return true
    // occurrenceIndexは0始まりなので、最後の回はoccurrenceCount - 1
    val lastOccurrenceIndex = occurrenceCount(schedule) - 1
    if (session.rings.any { it.occurrenceIndex >= lastOccurrenceIndex }) return false
    val limitAt = if (silenceAfterMinutes == null) {
        rangeEndAt.plusHours(ONGOING_LIMIT_WITHOUT_SILENCE_HOURS)
    } else {
        rangeEndAt.plusMinutes(silenceAfterMinutes.toLong())
    }
    return now.isBefore(limitAt)
}

// 自動消音しない設定で、最後の回の記録が無いセッションを進行中とみなす上限（範囲の終了時刻からの時間）。
// 鳴り続けていても1日あれば止められているはずで、それ以上は記録が失われたとみなして集計へ戻す
private const val ONGOING_LIMIT_WITHOUT_SILENCE_HOURS = 24L

/**
 * 複数セッションについて「起床とみなした回」の平均と「所要分数」の平均を求める。
 * 起床とみなした回が無いセッション（最後の回を放置した日など）は平均から除く。対象が1件も無ければ null を返す。
 * 進行中のセッションを除くのは呼び出し側の役目とする。
 */
fun averageWakeMetrics(sessions: List<SessionRecord>): WakeAverages? {
    val occurrences = mutableListOf<Int>()
    val durations = mutableListOf<Long>()

    for (session in sessions) {
        val occ = wakeOccurrence(session) ?: continue
        val dur = wakeDurationMinutes(session) ?: continue
        occurrences.add(occ)
        durations.add(dur)
    }

    if (occurrences.isEmpty()) return null
    return WakeAverages(
        averageOccurrence = occurrences.average(),
        averageDurationMinutes = durations.average(),
    )
}
