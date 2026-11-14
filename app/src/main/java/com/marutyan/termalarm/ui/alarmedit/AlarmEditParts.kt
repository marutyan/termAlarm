package com.marutyan.termalarm.ui.alarmedit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.ChallengeLevel
import com.marutyan.termalarm.domain.ChallengeTiming
import com.marutyan.termalarm.ui.common.DAYS_MONDAY_FIRST
import com.marutyan.termalarm.ui.common.dayShortLabel
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily
import java.time.DayOfWeek

// 編集画面の部品。AlarmEditScreenの並びを上から追いやすくするため、繰り返す見た目をここへ分ける。

/** 曜日の丸の理想の直径。7つが並ぶ幅が無い端末では、幅に合わせて小さくする。 */
private val DAY_CIRCLE_IDEAL_SIZE = 44.dp

/**
 * 編集画面の大きな時刻の文字。押すと時刻を選ぶダイアログを開く。
 * 開始・終了・通常アラームの1つの時刻で同じ見た目にするためにまとめる。
 * 数字だけではどの時刻か分からないため、[contentDescription]を読み上げる名前にする。
 */
@Composable
internal fun EditTimeText(text: String, contentDescription: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = TextStyle(
            fontFamily = ibmPlexMonoFontFamily(200),
            fontSize = 40.sp,
            lineHeight = 40.sp,
            letterSpacing = (-0.04).em,
            fontFeatureSettings = "tnum",
        ),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .semantics { this.contentDescription = contentDescription }
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/**
 * 繰り返す曜日を選ぶ7つの丸。月から日の順で均等に並べる。
 * 押せる範囲は44dp以上を保ち、見た目の丸は幅が足りない端末だけ小さくする。
 */
@Composable
internal fun EditDayRow(repeatDays: Set<DayOfWeek>, onToggleDay: (DayOfWeek) -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // 7つの丸が44dpで収まるか判定（44dp * 7 = 308dp）
        val circleVisualSize = if (maxWidth >= DAY_CIRCLE_IDEAL_SIZE * 7) {
            DAY_CIRCLE_IDEAL_SIZE
        } else {
            (maxWidth / 7).coerceAtLeast(28.dp)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DAYS_MONDAY_FIRST.forEach { day ->
                val isSelected = day in repeatDays
                // 外側は最低44dp×44dpのタップ当たり判定を保証する。選んだかどうかをTalkBackへ伝えるためtoggleableにする
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .toggleable(
                            value = isSelected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false, radius = 22.dp),
                            role = Role.Checkbox,
                            onValueChange = { onToggleDay(day) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(circleVisualSize)
                            .clip(CircleShape)
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = dayShortLabel(day),
                            fontSize = 14.sp,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 設定カードの1行（左にアイコンと見出し、右に今の値と矢印）。高さ58dp。押すとその設定のダイアログを開く。
 *
 * 値は残りの幅に右寄せで収め、長いときは1行で省略する。
 * 見出しに残りの幅を与えると、長いラベルのときに見出しが幅0まで潰れるため、見出しは中身の幅のままにする。
 */
@Composable
internal fun EditSettingRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
    valueFontFamily: FontFamily? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.customColors.subtleText,
        )
        Text(
            text = title,
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontFamily = valueFontFamily,
            color = MaterialTheme.customColors.subtleText,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = TermChevronRightIcon,
            contentDescription = null,
            modifier = Modifier.size(17.dp),
            tint = MaterialTheme.customColors.subtleText,
        )
    }
}

/** 設定カードの行と行の間の区切り線。 */
@Composable
internal fun EditSettingDivider() {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.surface),
    )
}

/** 間隔の行に出す今の値。例:「等間隔 5分」「加速 10→3分」。 */
@Composable
internal fun intervalSummaryText(state: AlarmEditUiState): String =
    if (state.isVariableInterval) {
        stringResource(R.string.term_edit_interval_accelerate_summary, state.startIntervalMinutes, state.endIntervalMinutes)
    } else {
        stringResource(R.string.term_edit_interval_constant_summary, state.startIntervalMinutes)
    }

/** ミッションの行に出す今の値。例:「なし」「ターム終了時のみ · Easy」。 */
@Composable
internal fun challengeSummaryText(timing: ChallengeTiming, level: ChallengeLevel): String {
    val timingLabel = when (timing) {
        ChallengeTiming.NEVER -> return stringResource(R.string.challenge_timing_never)
        ChallengeTiming.END_ONLY -> stringResource(R.string.challenge_timing_end_only)
        ChallengeTiming.EVERY_TIME -> stringResource(R.string.challenge_timing_every_time)
    }
    val levelLabel = stringResource(
        if (level == ChallengeLevel.HARD) R.string.challenge_level_hard else R.string.challenge_level_easy,
    )
    return stringResource(R.string.challenge_summary_format, timingLabel, levelLabel)
}

/** 保存できない理由の文言。ViewModelは種類だけを持ち、文言はここで決める。 */
@Composable
internal fun validationErrorText(error: AlarmEditValidationError): String = stringResource(
    when (error) {
        AlarmEditValidationError.INTERVAL_NOT_POSITIVE -> R.string.term_edit_error_interval_not_positive
        AlarmEditValidationError.INTERVAL_TOO_LARGE -> R.string.term_edit_error_interval_too_large
        AlarmEditValidationError.SAME_START_AND_END -> R.string.term_edit_error_same_start_end
    },
)

/**
 * 角の丸い押せるボタン（削除・保存）。高さ52dp以上。
 * [enabled]がfalseの間は押しても何も起きない。保存中の二度押しを防ぐために使う。
 */
@Composable
internal fun EditPillButton(
    text: String,
    containerColor: Color,
    contentColor: Color,
    horizontalPadding: Dp,
    onClick: () -> Unit,
    enabled: Boolean = true,
    fontSize: TextUnit = 14.5.sp,
    fontWeight: FontWeight? = null,
) {
    Box(
        modifier = Modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(containerColor)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = contentColor,
        )
    }
}
