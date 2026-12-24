package com.marutyan.termalarm.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.marutyan.termalarm.R
import java.time.DayOfWeek

/** 画面に曜日を並べる順(月曜から日曜)。ホーム・アラーム・編集の各画面で同じ並びにするために置く。 */
val DAYS_MONDAY_FIRST: List<DayOfWeek> = listOf(
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
    DayOfWeek.SATURDAY,
    DayOfWeek.SUNDAY,
)

/** 曜日の1文字の表記(「月」など)。各画面で同じ文字列を引くためにまとめる。 */
@Composable
fun dayShortLabel(day: DayOfWeek): String = stringResource(
    when (day) {
        DayOfWeek.MONDAY -> R.string.day_monday_short
        DayOfWeek.TUESDAY -> R.string.day_tuesday_short
        DayOfWeek.WEDNESDAY -> R.string.day_wednesday_short
        DayOfWeek.THURSDAY -> R.string.day_thursday_short
        DayOfWeek.FRIDAY -> R.string.day_friday_short
        DayOfWeek.SATURDAY -> R.string.day_saturday_short
        DayOfWeek.SUNDAY -> R.string.day_sunday_short
    },
)
