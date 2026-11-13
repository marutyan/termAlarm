package com.marutyan.termalarm.ui.termend

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.marutyan.termalarm.alarm.AlarmSchedulerStore
import com.marutyan.termalarm.alarm.ScheduleStore
import com.marutyan.termalarm.alarm.RingingActivity
import com.marutyan.termalarm.alarm.RingingOccurrence
import com.marutyan.termalarm.alarm.RingingService
import com.marutyan.termalarm.alarm.termEndSessionTime
import com.marutyan.termalarm.domain.StopMethod
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.remainingOccurrenceCount
import com.marutyan.termalarm.ui.alarmedit.TermEndIcon
import com.marutyan.termalarm.ui.common.formatClockMinutes
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily
import java.time.ZonedDateTime
import com.marutyan.termalarm.domain.challengeQuestionCount
import kotlinx.coroutines.launch

/**
 * 当日分のターム鳴動を終了する確認ポップアップComposable。
 * 対象タームの時刻範囲と残り回数を表示し、出題設定時はミニゲームへ遷移、非出題時はその場でScheduleStore.endSessionを実行する。
 * 鳴動画面の「タームを終了」から開いたときは、鳴動を止めずにここへ来る。終了させたらそのタームの鳴動を止め、
 * やめたら鳴動画面へ戻す（docs/SPEC.md「鳴動画面の操作」）。
 */
@Composable
fun TermEndDialog(
    schedule: AlarmSchedule,
    now: ZonedDateTime,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onStartChallenge: (Long) -> Unit = {},
    scheduleStore: ScheduleStore? = null,
    // 鳴動画面の「タームを終了」から来たときに鳴っていた回。終えるセッションをこの回で決める。
    // 確認の途中で鳴動が止まっても、日をまたいだ二度寝チェックの元のセッションを終えられるようにするため
    endTermFlowOccurrence: RingingOccurrence? = null,
) {
    val context = LocalContext.current.applicationContext
    // 終了の保存と予約の入れ直しを対にして行う窓口。他の画面と同じ経路を通す。
    // テストでは本体のDBと予約を触らないよう、差し替えた窓口を渡す
    val store = remember(context, scheduleStore) { scheduleStore ?: AlarmSchedulerStore(context) }
    val coroutineScope = rememberCoroutineScope()
    // やめたとき。このタームが鳴っていれば鳴動は続くので、止める手段のある鳴動画面へ戻す
    val cancel = {
        onDismiss()
        RingingActivity.openIfRinging(context, schedule.id)
    }
    val remainingCount = remember(schedule, now) {
        remainingOccurrenceCount(schedule, now)
    }
    val timePattern = remember { com.marutyan.termalarm.ui.common.clockTimePattern(false) }
    val timeRangeText = remember(schedule, timePattern) {
        val start = formatClockMinutes(schedule.startMinutes, timePattern)
        val end = formatClockMinutes(schedule.endMinutes, timePattern)
        "$start \u2013 $end"
    }

    Dialog(
        onDismissRequest = cancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 26.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.customColors.scaleUpcoming,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(start = 22.dp, top = 24.dp, end = 22.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 見出し（アイコン + 「タームを終了する」）
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = TermEndIcon,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.customColors.subtleText,
                        )
                        Text(
                            text = stringResource(R.string.term_end_title),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    // ターム情報カード（時刻範囲 + 残り回数）
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = timeRangeText,
                                fontSize = 17.sp,
                                fontFamily = ibmPlexMonoFontFamily(400),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.term_end_remaining_note, remainingCount),
                                fontSize = 13.sp,
                                color = MaterialTheme.customColors.subtleText,
                            )
                        }
                    }

                    // 説明文
                    Text(
                        text = stringResource(R.string.term_end_description),
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // ボタン行（やめる・終了する）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // やめるボタン
                        Box(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(),
                                    onClick = cancel,
                                )
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.term_end_cancel),
                                fontSize = 14.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        // 終了するボタン
                        Box(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(),
                                    onClick = {
                                        val questionCount = challengeQuestionCount(schedule, 1.0)
                                        if (questionCount > 0) {
                                            onStartChallenge(schedule.id)
                                            onDismiss()
                                        } else {
                                            coroutineScope.launch {
                                                // 保存だけだと、既に入っている今日の次の1回がそのまま鳴る
                                                // 鳴動画面から来たならその回、そうでなくてもこのタームが鳴っていれば鳴っている回の
                                                // セッションを終える。日をまたいだ直後の二度寝チェックから終えたとき、今夜のセッションを飛ばさないため
                                                val endAt = termEndSessionTime(
                                                    schedule,
                                                    endTermFlowOccurrence ?: RingingService.currentRinging.value?.occurrence,
                                                    now,
                                                )
                                                store.endSession(schedule.id, endAt)
                                                // 問題を出さないタームなので、解かずに止めた扱い(TAP)で鳴動を止める。
                                                // 終了を保存してから止めるのは、止めたときの予約の入れ直しに終了を反映させるため
                                                RingingService.stopTermIfRinging(context, schedule.id, StopMethod.TAP)
                                                onDismiss()
                                            }
                                        }
                                    },
                                )
                                .padding(horizontal = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.term_end_confirm),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}
