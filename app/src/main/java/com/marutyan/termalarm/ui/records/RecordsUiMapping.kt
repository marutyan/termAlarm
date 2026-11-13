package com.marutyan.termalarm.ui.records

import com.marutyan.termalarm.domain.SessionRecord
import com.marutyan.termalarm.domain.wakeDurationMinutes
import com.marutyan.termalarm.domain.wakeOccurrence
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

// 起床とみなした回がこの回数以上なら、週グラフの棒と日別一覧の回数を警告色にする
private const val WARNING_OCCURRENCE = 9

// 週グラフの棒が最大の高さになる起床回数。これを超える回数は最大の高さで止める
private const val BAR_FULL_OCCURRENCE = 12f

// 起床記録がある日の棒の最低の高さ比率。回数が少なくても棒が見えるようにする
private const val DONE_BAR_MIN_RATIO = 0.05f

// 記録が無い日（過去で記録なし、または未来）の細線の高さ比率。2dp相当
private const val EMPTY_BAR_RATIO = 0.02f

// 今日でまだ記録が無い日の点線の高さ比率。26dp相当
private const val TODAY_PENDING_BAR_RATIO = 0.3f

// 週グラフの曜日ラベル。週は月曜始まり
private val DAY_LABELS = listOf("月", "火", "水", "木", "金", "土", "日")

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
 * 日付ごとのセッションはassociateByで1件に絞っているため、同じ日に複数のタームがあると後のものだけが残る。
 */
internal fun buildWeeklyBars(
    week: DateRange,
    today: LocalDate,
    weekSessions: List<SessionRecord>,
): List<WeeklyBarUiModel> {
    val sessionsByDate = weekSessions.associateBy { it.sessionStart }
    return DAY_LABELS.mapIndexed { dayOffset, dayLabel ->
        val date = week.from.plusDays(dayOffset.toLong())
        val occurrence = sessionsByDate[date]?.let { wakeOccurrence(it) }
        weeklyBar(dayLabel, date, today, occurrence)
    }
}

/**
 * 1日分の棒を作る。今日までに起床記録がある日は回数の棒、今日で記録が無ければ点線、
 * それ以外（記録の無い過去の日と未来の日）は細線にする。
 */
private fun weeklyBar(
    dayLabel: String,
    date: LocalDate,
    today: LocalDate,
    occurrence: Int?,
): WeeklyBarUiModel {
    val isToday = date == today
    return when {
        occurrence != null && !date.isAfter(today) -> WeeklyBarUiModel(
            dayOfWeekText = dayLabel,
            valueText = occurrence.toString(),
            heightRatio = (occurrence / BAR_FULL_OCCURRENCE).coerceIn(DONE_BAR_MIN_RATIO, 1f),
            isDone = true,
            isToday = isToday,
            isFuture = false,
            isWarningColor = isWarningOccurrence(occurrence),
        )
        isToday -> WeeklyBarUiModel(
            dayOfWeekText = dayLabel,
            valueText = "…",
            heightRatio = TODAY_PENDING_BAR_RATIO,
            isDone = false,
            isToday = true,
            isFuture = false,
            isWarningColor = false,
        )
        // 記録の無い過去の日も、未来の日と同じ細線で描く
        else -> WeeklyBarUiModel(
            dayOfWeekText = dayLabel,
            valueText = "",
            heightRatio = EMPTY_BAR_RATIO,
            isDone = false,
            isToday = false,
            isFuture = true,
            isWarningColor = false,
        )
    }
}

/**
 * 日別一覧の行を、開始日の新しい順に作る。
 */
internal fun buildDailyRows(sessions: List<SessionRecord>): List<DailyRowUiModel> {
    val dateFormatter = DateTimeFormatter.ofPattern("MM.dd E", Locale.JAPANESE)
    return sessions
        .sortedByDescending { it.sessionStart }
        .map { dailyRow(it, dateFormatter) }
}

/**
 * 1セッション分の行を作る。起床とみなした回が無く鳴動の記録だけある日は「放置」と出す。
 */
private fun dailyRow(session: SessionRecord, dateFormatter: DateTimeFormatter): DailyRowUiModel {
    val occurrence = wakeOccurrence(session)
    val duration = wakeDurationMinutes(session)
    val occurrenceText = when {
        occurrence != null -> "${occurrence}回目"
        session.rings.isNotEmpty() -> "放置"
        else -> "—"
    }
    return DailyRowUiModel(
        dateText = session.sessionStart.format(dateFormatter),
        occurrenceText = occurrenceText,
        durationText = duration?.let { "${it}分" } ?: "—",
        isWarningOccurrence = isWarningOccurrence(occurrence),
        isOngoing = false,
    )
}
