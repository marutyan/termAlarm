package com.marutyan.termalarm.ui.records

import com.marutyan.termalarm.alarm.RingingOccurrence
import com.marutyan.termalarm.alarm.wakeCheckSessionStart
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.RingingSession
import com.marutyan.termalarm.domain.SessionRecord
import com.marutyan.termalarm.domain.isSessionOngoing
import com.marutyan.termalarm.domain.sessionStartDate
import com.marutyan.termalarm.domain.wakeDurationMinutes
import com.marutyan.termalarm.domain.wakeOccurrence
import com.marutyan.termalarm.ui.common.formatClockMinutes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

// 起床とみなした回がこの回数以上なら、週グラフの棒と日別一覧の回数を警告色にする
private const val WARNING_OCCURRENCE = 9

// 週グラフの棒が最大の高さになる起床回数。これを超える回数は最大の高さで止める
private const val BAR_FULL_OCCURRENCE = 12f

// 起床記録がある日の棒の最低の高さ比率。回数が少なくても棒が見えるようにする
private const val DONE_BAR_MIN_RATIO = 0.05f

// 記録が無い日（鳴らなかった過去の日、または未来）の細線の高さ比率。2dp相当
private const val EMPTY_BAR_RATIO = 0.02f

// 今日でまだ記録が無い日の点線の高さ比率。26dp相当
private const val TODAY_PENDING_BAR_RATIO = 0.3f

// 起床とみなせなかった（最後の回を放置した）セッションの表記。週グラフの棒と日別一覧で同じ言葉を使う
private const val ABANDONED_TEXT = "放置"

// 結果がまだ決まっていない（進行中の）セッションの日別一覧での表記
private const val ONGOING_TEXT = "進行中"

// 記録や値が無いことを表す表記
private const val NO_VALUE_TEXT = "—"

// 週グラフの曜日ラベル。週は月曜始まり
private val DAY_LABELS = listOf("月", "火", "水", "木", "金", "土", "日")

/**
 * セッションの判定に使う、セッションの外から来る情報。
 * schedulesByIdはタームのIDから設定を引く表、nowは現在時刻、clockPatternは時刻の書式、
 * ringingSessionはいま鳴っている回のセッション（何も鳴っていなければnull）。
 */
internal data class SessionContext(
    val schedulesById: Map<Long, AlarmSchedule>,
    val now: ZonedDateTime,
    val clockPattern: String,
    val ringingSession: RingingSession?,
)

/**
 * いま鳴っている回が、どのタームのどの開始日のセッションに属するかを求める。
 * 通常の回は鳴動時刻からsessionStartDateで、二度寝チェックはwakeCheckSessionStartで求める。
 * 二度寝チェックは範囲の外で鳴るため、鳴動時刻からそのまま求めると別の日のセッションになることがあるため。
 * 何も鳴っていない、またはその回のタームが見つからなければnullを返す。
 */
internal fun ringingSessionOf(
    occurrence: RingingOccurrence?,
    schedulesById: Map<Long, AlarmSchedule>,
    zone: ZoneId,
): RingingSession? {
    if (occurrence == null) return null
    val schedule = schedulesById[occurrence.alarmId] ?: return null
    val ringingAt = occurrence.occurrenceAt(zone)
    val sessionStart = if (occurrence.isWakeCheck) {
        wakeCheckSessionStart(schedule, ringingAt)
    } else {
        sessionStartDate(schedule, ringingAt)
    }
    return RingingSession(occurrence.alarmId, sessionStart)
}

/**
 * 1つのセッションに、画面で使う判定を添えたもの。
 * isOngoingは結果がまだ決まっていないか（domainのisSessionOngoing）、termNameは一覧に出すタームの名前（タームが削除されていればnull）。
 */
internal data class SessionEntry(
    val session: SessionRecord,
    val isOngoing: Boolean,
    val termName: String?,
)

/**
 * セッションごとに、そのタームの設定から進行中かとタームの名前を求めて添える。
 */
internal fun toSessionEntries(sessions: List<SessionRecord>, context: SessionContext): List<SessionEntry> =
    sessions.map { session ->
        val schedule = context.schedulesById[session.alarmId]
        SessionEntry(
            session = session,
            isOngoing = isSessionOngoing(session, schedule, context.now, context.ringingSession),
            termName = schedule?.let { termName(it, context.clockPattern) },
        )
    }

/**
 * 平均と前の期間との差の母数にするセッションを返す。進行中のセッションは結果が決まっていないので除く。
 * 同じ日に複数のタームがあれば、それぞれを1件として数える。
 */
internal fun finishedSessions(entries: List<SessionEntry>): List<SessionRecord> =
    entries.filterNot { it.isOngoing }.map { it.session }

/**
 * 一覧に出すタームの名前を返す。ラベルが空でなければラベル、空なら「7:00 – 9:00」のような時刻の範囲にする。
 */
internal fun termName(schedule: AlarmSchedule, clockPattern: String): String =
    schedule.label.ifBlank {
        "${formatClockMinutes(schedule.startMinutes, clockPattern)} – ${formatClockMinutes(schedule.endMinutes, clockPattern)}"
    }

/**
 * 集計に使う日付の範囲（両端を含む）。
 */
internal data class DateRange(val from: LocalDate, val to: LocalDate)

/**
 * 今日を含む週（月曜〜日曜）を返す。週グラフと「今週」の集計範囲に使う。
 */
internal fun weekOf(today: LocalDate): DateRange {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return DateRange(monday, monday.plusDays(6))
}

/**
 * 選んだ期間の集計範囲を返す。今週は月曜〜日曜、直近30日は今日を含む30日間。
 */
internal fun periodRange(period: RecordsPeriod, today: LocalDate): DateRange = when (period) {
    RecordsPeriod.THIS_WEEK -> weekOf(today)
    RecordsPeriod.LAST_30_DAYS -> DateRange(today.minusDays(29), today)
}

/**
 * 比べる直前の同じ長さの期間を返す。今週なら先週の月〜日、直近30日ならその前の30日間。
 * 平均起床回数の差を出すために使う。
 */
internal fun previousPeriodRange(period: RecordsPeriod, today: LocalDate): DateRange = when (period) {
    RecordsPeriod.THIS_WEEK -> weekOf(today).let { DateRange(it.from.minusWeeks(1), it.to.minusWeeks(1)) }
    RecordsPeriod.LAST_30_DAYS -> DateRange(today.minusDays(59), today.minusDays(30))
}

/**
 * 週の日付範囲の表示文字列（例 "09.07 – 09.13"）を作る。
 */
internal fun weekRangeText(week: DateRange): String {
    val formatter = DateTimeFormatter.ofPattern("MM.dd", Locale.getDefault())
    return "${week.from.format(formatter)} – ${week.to.format(formatter)}"
}

/**
 * 起床とみなした回が警告色の対象かを判定する。記録が無い（null）場合は対象外。
 */
internal fun isWarningOccurrence(occurrence: Int?): Boolean =
    occurrence != null && occurrence >= WARNING_OCCURRENCE

/**
 * 週グラフの7本（月曜〜日曜）の棒を作る。
 * 同じ日に複数のタームがあれば、範囲の開始が最も早いタームのセッションを出す。
 */
internal fun buildWeeklyBars(
    week: DateRange,
    today: LocalDate,
    weekEntries: List<SessionEntry>,
): List<WeeklyBarUiModel> {
    val entryByDate = weekEntries
        .groupBy { it.session.sessionStart }
        .mapValues { (_, entries) -> entries.minBy { it.session.rangeStartAt } }
    return DAY_LABELS.mapIndexed { dayOffset, dayLabel ->
        val date = week.from.plusDays(dayOffset.toLong())
        weeklyBar(dayLabel, date, today, entryByDate[date])
    }
}

/**
 * 1日分の棒を作る。
 * 未来の日と鳴らなかった過去の日は細線、今日でまだ記録が無い日と進行中のセッションの日は点線の「…」、
 * 起床した日は回数の棒、鳴ったのに起床とみなせなかった日は警告色の「放置」の棒にする。
 */
private fun weeklyBar(
    dayLabel: String,
    date: LocalDate,
    today: LocalDate,
    entry: SessionEntry?,
): WeeklyBarUiModel {
    val isToday = date == today
    val occurrence = entry?.session?.let { wakeOccurrence(it) }
    return when {
        date.isAfter(today) -> emptyBar(dayLabel, isFuture = true)
        entry == null && !isToday -> emptyBar(dayLabel, isFuture = false)
        // 日をまたぐタームでは、前日に始まったセッションがまだ進行中のことがある。その棒は今日でなくても「…」を出す
        entry == null || entry.isOngoing -> WeeklyBarUiModel(
            dayOfWeekText = dayLabel,
            valueText = "…",
            heightRatio = TODAY_PENDING_BAR_RATIO,
            isDone = false,
            isToday = isToday,
            isFuture = false,
            isWarningColor = false,
            isOngoing = entry != null,
        )
        occurrence != null -> WeeklyBarUiModel(
            dayOfWeekText = dayLabel,
            valueText = occurrence.toString(),
            heightRatio = (occurrence / BAR_FULL_OCCURRENCE).coerceIn(DONE_BAR_MIN_RATIO, 1f),
            isDone = true,
            isToday = isToday,
            isFuture = false,
            isWarningColor = isWarningOccurrence(occurrence),
            isOngoing = false,
        )
        // 鳴ったのに起床とみなせなかった日。起きられなかった日として、いちばん悪い値と同じ最大の高さで描く
        else -> WeeklyBarUiModel(
            dayOfWeekText = dayLabel,
            valueText = ABANDONED_TEXT,
            heightRatio = 1f,
            isDone = true,
            isToday = isToday,
            isFuture = false,
            isWarningColor = true,
            isOngoing = false,
        )
    }
}

/**
 * 記録の無い日の細線の棒を作る。isFutureで未来の日か、鳴らなかった過去の日かを分ける。
 */
private fun emptyBar(dayLabel: String, isFuture: Boolean): WeeklyBarUiModel = WeeklyBarUiModel(
    dayOfWeekText = dayLabel,
    valueText = "",
    heightRatio = EMPTY_BAR_RATIO,
    isDone = false,
    isToday = false,
    isFuture = isFuture,
    isWarningColor = false,
    isOngoing = false,
)

/**
 * 日別一覧の行を、開始日の新しい順に作る。同じ日の中では範囲の開始が早いタームを先に置く。
 */
internal fun buildDailyRows(entries: List<SessionEntry>): List<DailyRowUiModel> {
    val dateFormatter = DateTimeFormatter.ofPattern("MM.dd E", Locale.JAPANESE)
    return entries
        .sortedWith(compareByDescending<SessionEntry> { it.session.sessionStart }.thenBy { it.session.rangeStartAt })
        .map { dailyRow(it, dateFormatter) }
}

/**
 * 1セッション分の行を作る。進行中なら「進行中」、
 * 起床とみなした回が無く鳴動の記録だけある日は「放置」と出す。
 */
private fun dailyRow(entry: SessionEntry, dateFormatter: DateTimeFormatter): DailyRowUiModel {
    val session = entry.session
    val dateText = session.sessionStart.format(dateFormatter)
    if (entry.isOngoing) {
        return DailyRowUiModel(
            dateText = dateText,
            termName = entry.termName,
            occurrenceText = ONGOING_TEXT,
            durationText = NO_VALUE_TEXT,
            isWarningOccurrence = false,
            isOngoing = true,
        )
    }
    val occurrence = wakeOccurrence(session)
    val duration = wakeDurationMinutes(session)
    val occurrenceText = when {
        occurrence != null -> "${occurrence}回目"
        session.rings.isNotEmpty() -> ABANDONED_TEXT
        else -> NO_VALUE_TEXT
    }
    return DailyRowUiModel(
        dateText = dateText,
        termName = entry.termName,
        occurrenceText = occurrenceText,
        durationText = duration?.let { "${it}分" } ?: NO_VALUE_TEXT,
        isWarningOccurrence = isWarningOccurrence(occurrence),
        isOngoing = false,
    )
}
