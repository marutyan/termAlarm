package com.marutyan.termalarm.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.calculateOccurrenceOffsets
import com.marutyan.termalarm.domain.canEndTodaySession
import com.marutyan.termalarm.domain.nextTrigger
import com.marutyan.termalarm.domain.occurrenceCount
import com.marutyan.termalarm.domain.remainingOccurrenceCount
import com.marutyan.termalarm.domain.sessionStartDate
import com.marutyan.termalarm.ui.common.formatRangeAndInterval
import com.marutyan.termalarm.ui.theme.IbmPlexMono
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.homeNextTriggerExpandSpec
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily
import com.marutyan.termalarm.ui.timer.isReduceMotionEnabled
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * ホームの「次の鳴動」のまとまり(4〜8)。有効なタームのうち最も近く鳴るものを出す。
 * 鳴るものが無くなったら上へ畳み、畳む間は直前の内容を出し続けて中身が消えて見えないようにする。
 *
 * @param now 分の単位で進む現在時刻。秒ごとに渡すと、毎秒すべてのタームの次の鳴動を計算し直してしまう。
 */
@Composable
internal fun NextTriggerSection(
    terms: List<AlarmSchedule>,
    now: ZonedDateTime,
    timePattern: String,
    onEndTodayTerm: (Long) -> Unit,
) {
    // 次に鳴動予定のタームを抽出する。有効で次回鳴動があるものの中で最も近いものを採用する。
    val activeSchedule = remember(terms, now) {
        terms.filter { it.enabled && nextTrigger(it, now) != null }
            .minByOrNull { schedule ->
                nextTrigger(schedule, now)?.toEpochSecond() ?: Long.MAX_VALUE
            }
    }
    val nextTriggerTime = remember(activeSchedule, now) { activeSchedule?.let { nextTrigger(it, now) } }

    val context = LocalContext.current
    val reduceMotion = remember(context) { isReduceMotionEnabled(context) }

    val isNextTriggerVisible = activeSchedule != null && nextTriggerTime != null
    var lastActiveSchedule by remember { mutableStateOf<AlarmSchedule?>(null) }
    var lastNextTriggerTime by remember { mutableStateOf<ZonedDateTime?>(null) }
    if (activeSchedule != null && nextTriggerTime != null) {
        lastActiveSchedule = activeSchedule
        lastNextTriggerTime = nextTriggerTime
    }
    val currentSchedule = activeSchedule ?: lastActiveSchedule
    val currentNextTriggerTime = nextTriggerTime ?: lastNextTriggerTime

    // 出入り時は上から開閉して下の一覧を滑らかに動かす
    AnimatedVisibility(
        visible = isNextTriggerVisible,
        enter = if (reduceMotion) {
            EnterTransition.None
        } else {
            expandVertically(
                animationSpec = homeNextTriggerExpandSpec(),
                expandFrom = Alignment.Top,
            )
        },
        exit = if (reduceMotion) {
            ExitTransition.None
        } else {
            shrinkVertically(
                animationSpec = homeNextTriggerExpandSpec(),
                shrinkTowards = Alignment.Top,
            )
        },
    ) {
        if (currentSchedule != null && currentNextTriggerTime != null) {
            NextTriggerContent(
                schedule = currentSchedule,
                nextTriggerTime = currentNextTriggerTime,
                now = now,
                timePattern = timePattern,
                onEndTodayTerm = onEndTodayTerm,
            )
        }
    }
}

/**
 * 「次の鳴動」の中身。ラベル、次の時刻と残り回数、範囲と間隔、鳴動の目盛、「このタームを終了」を縦に並べる。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NextTriggerContent(
    schedule: AlarmSchedule,
    nextTriggerTime: ZonedDateTime,
    now: ZonedDateTime,
    timePattern: String,
    onEndTodayTerm: (Long) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val totalOccurrences = occurrenceCount(schedule)
        val remainingOccurrences = remainingOccurrenceCount(schedule, nextTriggerTime) + 1

        // 4. 「次の鳴動」のラベル。字間0.15em、薄い文字の色
        Text(
            text = stringResource(R.string.home_next_trigger_label),
            style = TextStyle(
                fontFamily = IbmPlexMono,
                fontSize = 13.sp,
                letterSpacing = 0.15.em,
                color = MaterialTheme.customColors.subtleText,
            ),
        )

        Spacer(modifier = Modifier.height(8.dp))

        // 5. 次の鳴動時刻。44sp、太さ300、主役の色。右に「残り22回」を13sp
        val nextTimeString = remember(nextTriggerTime, timePattern) {
            nextTriggerTime.format(DateTimeFormatter.ofPattern(timePattern, Locale.getDefault()))
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = nextTimeString,
                modifier = Modifier.alignByBaseline(),
                style = TextStyle(
                    fontFamily = ibmPlexMonoFontFamily(300),
                    fontWeight = FontWeight.W300,
                    fontSize = 44.sp,
                    lineHeight = 44.sp,
                    fontFeatureSettings = "tnum",
                    letterSpacing = (-0.035).em,
                    color = MaterialTheme.colorScheme.primary,
                ),
            )
            Text(
                text = stringResource(R.string.home_remaining_count, remainingOccurrences),
                modifier = Modifier.alignByBaseline(),
                style = TextStyle(
                    fontSize = 14.5.sp,
                    color = MaterialTheme.customColors.subtleText,
                ),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 6. 範囲と間隔。13.5sp、副次の文字の色
        val rangeAndInterval = remember(schedule, timePattern) {
            formatRangeAndInterval(schedule, timePattern)
        }
        Text(
            text = rangeAndInterval,
            style = TextStyle(
                fontFamily = IbmPlexMono,
                fontSize = 15.sp,
                fontFeatureSettings = "tnum",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )

        Spacer(modifier = Modifier.height(4.dp))

        // 7. 鳴動の目盛。高さ12dp。鳴り終わった回・いま鳴っている回・これからの回で色を分ける
        OccurrenceScale(
            schedule = schedule,
            nextTriggerTime = nextTriggerTime,
            totalOccurrences = totalOccurrences,
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp),
        )

        // 8. 「このタームを終了」。セッションが開始済みで当日終了が可能な場合のみ表示する
        if (canEndTodaySession(schedule, now)) {
            Spacer(modifier = Modifier.height(12.dp))

            val subtleTextColor = MaterialTheme.customColors.subtleText
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        onClick = { onEndTodayTerm(schedule.id) },
                    ),
            ) {
                Canvas(modifier = Modifier.size(17.dp)) {
                    val strokeWidth = 1.7.dp.toPx()
                    val scale = size.width / 24f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        color = subtleTextColor,
                        radius = 9f * scale,
                        center = center,
                        style = Stroke(width = strokeWidth),
                    )
                    drawLine(
                        color = subtleTextColor,
                        start = Offset(8.5f * scale, 8.5f * scale),
                        end = Offset(15.5f * scale, 15.5f * scale),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                }
                Text(
                    text = stringResource(R.string.home_end_term),
                    style = TextStyle(
                        fontSize = 15.sp,
                        color = subtleTextColor,
                    ),
                )
            }
        }

        // 「次の鳴動」のまとまりと「ターム」の小見出しを、はっきり別の段として見せる
        Spacer(modifier = Modifier.height(26.dp))
    }
}

/**
 * 鳴動の進行状況を示す目盛コンポーネント。
 * 経過済み・現在・未到来の各スロットを色分けして水平方向に並べる。
 */
@Composable
private fun OccurrenceScale(
    schedule: AlarmSchedule,
    nextTriggerTime: ZonedDateTime,
    totalOccurrences: Int,
    modifier: Modifier = Modifier,
) {
    val offsets = remember(schedule) { calculateOccurrenceOffsets(schedule) }
    val sessionStart = remember(schedule, nextTriggerTime) { sessionStartDate(schedule, nextTriggerTime) }
    val sessionStartDateTime = remember(sessionStart, schedule) {
        LocalDateTime.of(sessionStart, LocalTime.MIDNIGHT).plusMinutes(schedule.startMinutes.toLong())
    }
    val nextElapsedMinutes = remember(sessionStartDateTime, nextTriggerTime) {
        Duration.between(sessionStartDateTime, nextTriggerTime.toLocalDateTime()).toMinutes().toInt()
    }

    val pastColor = MaterialTheme.customColors.scalePast
    val currentColor = MaterialTheme.colorScheme.primary
    val upcomingColor = MaterialTheme.customColors.scaleUpcoming

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until totalOccurrences) {
            val offset = offsets.getOrElse(i) { 0 }
            val slotColor = when {
                offset < nextElapsedMinutes -> pastColor
                offset == nextElapsedMinutes -> currentColor
                else -> upcomingColor
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(slotColor),
            )
        }
    }
}
