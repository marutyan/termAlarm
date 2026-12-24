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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.ChallengeLevel
import com.marutyan.termalarm.domain.ChallengeTiming
import com.marutyan.termalarm.ui.common.DAYS_MONDAY_FIRST
import com.marutyan.termalarm.ui.common.TermAlarmSwitch
import com.marutyan.termalarm.ui.common.dayShortLabel
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily
import java.time.DayOfWeek
import kotlin.math.floor

// 編集画面の部品。AlarmEditScreenの並びを上から追いやすくするため、繰り返す見た目をここへ分ける。

/** 曜日の丸の理想の直径。7つが並ぶ幅が無い端末では、幅に合わせて小さくする。 */
private val DAY_CIRCLE_IDEAL_SIZE = 44.dp

/** 編集画面の大きな時刻の文字の標準の大きさ(sp)。標準の文字サイズでは、幅が足りればこの大きさで出す。 */
private const val EDIT_TIME_BASE_FONT_SIZE_SP = 40f

/**
 * 時刻の文字を縮めるときの下限(sp)。標準の大きさ(40sp)の半分とする。
 * 半分より小さくすると、押す的としても数字としても小さすぎ、他の時刻の表示と比べて読みにくくなるため、
 * ここで縮めるのをやめて終了時刻を次の行へ送る。spで持つので、端末の文字の拡大に合わせて下限も大きくなる。
 */
private const val EDIT_TIME_MIN_FONT_SIZE_SP = EDIT_TIME_BASE_FONT_SIZE_SP / 2

/** 編集画面の大きな時刻の文字の見た目。表示と、時刻の行に入りきるかの幅の計算で同じものを使う。 */
private val EDIT_TIME_TEXT_STYLE = TextStyle(
    fontFamily = ibmPlexMonoFontFamily(200),
    fontSize = EDIT_TIME_BASE_FONT_SIZE_SP.sp,
    lineHeight = EDIT_TIME_BASE_FONT_SIZE_SP.sp,
    letterSpacing = (-0.04).em,
    fontFeatureSettings = "tnum",
)

/** 時刻の文字の左右の余白。押したときの波紋が文字に貼り付かないように取る。 */
private val EDIT_TIME_TEXT_HORIZONTAL_PADDING = 4.dp

/** 開始時刻・「–」・終了時刻の間の隙間。 */
private val EDIT_TIME_RANGE_GAP = 9.dp

/** 「–」の見た目。幅の計算でも使う。 */
private val EDIT_TIME_DASH_FONT_SIZE = 20.sp

/** 有効・無効スイッチの押せる範囲の幅。TermAlarmSwitchの既定の大きさ(48dp)と合わせる。 */
private val EDIT_SWITCH_TOUCH_WIDTH = 48.dp

/** 時刻とスイッチを1行に並べるときに最低限空ける隙間。 */
private val EDIT_TIME_SWITCH_MIN_GAP = 12.dp

/**
 * 編集画面の大きな時刻の文字。押すと時刻を選ぶダイアログを開く。
 * 開始・終了・通常アラームの1つの時刻で同じ見た目にするためにまとめる。
 * 数字だけではどの時刻か分からないため、[contentDescription]を読み上げる名前にする。
 * [fontSizeSp]は幅が足りないときに縮めた大きさ。折り返すと時刻が読めなくなるため、1行のまま出す。
 */
@Composable
internal fun EditTimeText(
    text: String,
    contentDescription: String,
    onClick: () -> Unit,
    fontSizeSp: Float = EDIT_TIME_BASE_FONT_SIZE_SP,
) {
    Text(
        text = text,
        style = EDIT_TIME_TEXT_STYLE.copy(fontSize = fontSizeSp.sp, lineHeight = fontSizeSp.sp),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .semantics { this.contentDescription = contentDescription }
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = EDIT_TIME_TEXT_HORIZONTAL_PADDING, vertical = 2.dp),
    )
}

/**
 * 時刻の行の決め方。時刻の文字の大きさ(sp)と、終了時刻を次の行へ送るか。
 * スイッチはどちらの場合も1行目の右端に置く。
 */
internal data class EditTimeRowArrangement(val timeFontSizeSp: Float, val endOnNextLine: Boolean)

/**
 * 時刻の文字を、幅に入る最大の大きさにする。標準の大きさより大きくはしない。下限でも入らなければnullを返す。
 * 文字の幅は大きさに比例するため、標準の大きさで測った幅から比で求め、0.5sp刻みへ切り下げて端数の誤差で溢れないようにする。
 *
 * @param availableWidth 使える幅
 * @param scalableWidthAtBase 標準の大きさで測った時刻の文字の幅の合計。文字の大きさに比例して変わる
 * @param fixedWidth 文字の大きさで変わらない幅（余白、隙間、「–」）
 */
internal fun fitEditTimeFontSize(
    availableWidth: Float,
    scalableWidthAtBase: Float,
    fixedWidth: Float,
    baseSizeSp: Float = EDIT_TIME_BASE_FONT_SIZE_SP,
    minSizeSp: Float = EDIT_TIME_MIN_FONT_SIZE_SP,
): Float? {
    if (scalableWidthAtBase <= 0f) return baseSizeSp
    val fitted = baseSizeSp * (availableWidth - fixedWidth) / scalableWidthAtBase
    val size = floor(minOf(fitted, baseSizeSp) * 2f) / 2f
    return size.takeIf { it >= minSizeSp }
}

/**
 * 時刻の行の決め方を幅から決める。画面から切り離し、境目の判断を単体テストで確かめられるようにする。
 * 幅はどれも同じ単位(px)で、時刻の文字の幅は標準の大きさで測った値を渡す。
 *
 * 1. スイッチの分を除いた幅に、開始〜終了（通常アラームは時刻1つ）が1行で入る大きさまで時刻を縮める。
 * 2. 下限でも入らないときだけ、終了時刻を次の行へ送る。1行目は「開始 –」とスイッチ、2行目は終了時刻だけになる。
 *    開始と終了で大きさが違うと読みにくいため、両方の行に入る小さい方へ揃える。
 *
 * @param availableWidth 時刻の行全体の幅
 * @param switchWidth スイッチの押せる範囲と、時刻との隙間を足した幅
 * @param endWidthAtBase 終了時刻の幅。通常アラームはnull
 * @param timePadding 時刻の文字1つあたりの左右の余白の合計
 * @param rangeGap 時刻と「–」の間の隙間1つ分
 */
internal fun chooseEditTimeRowArrangement(
    availableWidth: Float,
    switchWidth: Float,
    startWidthAtBase: Float,
    endWidthAtBase: Float?,
    dashWidth: Float,
    timePadding: Float,
    rangeGap: Float,
): EditTimeRowArrangement {
    val firstLineWidth = availableWidth - switchWidth
    if (endWidthAtBase == null) {
        val size = fitEditTimeFontSize(firstLineWidth, startWidthAtBase, timePadding)
        return EditTimeRowArrangement(size ?: EDIT_TIME_MIN_FONT_SIZE_SP, endOnNextLine = false)
    }
    fitEditTimeFontSize(
        availableWidth = firstLineWidth,
        scalableWidthAtBase = startWidthAtBase + endWidthAtBase,
        fixedWidth = timePadding * 2 + rangeGap * 2 + dashWidth,
    )?.let { return EditTimeRowArrangement(it, endOnNextLine = false) }

    val firstLine = fitEditTimeFontSize(firstLineWidth, startWidthAtBase, timePadding + rangeGap + dashWidth)
    val secondLine = fitEditTimeFontSize(availableWidth, endWidthAtBase, timePadding)
    val size = minOf(firstLine ?: EDIT_TIME_MIN_FONT_SIZE_SP, secondLine ?: EDIT_TIME_MIN_FONT_SIZE_SP)
    return EditTimeRowArrangement(size, endOnNextLine = true)
}

/**
 * 時刻の範囲（通常アラームは時刻1つ）と有効・無効スイッチの行。スイッチはいつも1行目の右端に置く。
 *
 * 標準の文字サイズで幅が足りれば今までどおりの大きさで並べる。文字を大きくしたり画面が狭かったりして入りきらないときは、
 * 時刻の文字をスイッチの分を除いた幅に入るまで縮める。下限まで縮めても入らなければ、終了時刻を次の行へ送る。
 * 入るかどうかは、実際の幅と時刻の文字を測った幅で決める。
 */
@Composable
internal fun EditTimeRow(
    isSingleAlarm: Boolean,
    startText: String,
    endText: String,
    onStartClick: () -> Unit,
    onEndClick: () -> Unit,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // 「–」の見た目。幅を測るときと表示するときで同じものを使い、測った幅と実際の幅をずらさない
    val dashStyle = LocalTextStyle.current.copy(fontSize = EDIT_TIME_DASH_FONT_SIZE)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val arrangement = remember(isSingleAlarm, startText, endText, density, dashStyle, constraints.maxWidth) {
            // 標準の大きさで測った文字の幅。縮めたときの幅はこれに比例する
            fun measuredWidth(text: String, style: TextStyle): Float =
                textMeasurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toFloat()
            with(density) {
                chooseEditTimeRowArrangement(
                    availableWidth = constraints.maxWidth.toFloat(),
                    switchWidth = (EDIT_SWITCH_TOUCH_WIDTH + EDIT_TIME_SWITCH_MIN_GAP).toPx(),
                    startWidthAtBase = measuredWidth(startText, EDIT_TIME_TEXT_STYLE),
                    endWidthAtBase = if (isSingleAlarm) null else measuredWidth(endText, EDIT_TIME_TEXT_STYLE),
                    dashWidth = if (isSingleAlarm) 0f else measuredWidth("–", dashStyle),
                    timePadding = (EDIT_TIME_TEXT_HORIZONTAL_PADDING * 2).toPx(),
                    rangeGap = EDIT_TIME_RANGE_GAP.toPx(),
                )
            }
        }

        // 数字だけではどの時刻か分からないため、読み上げる名前を付ける
        val startDescription = stringResource(
            if (isSingleAlarm) R.string.alarm_edit_time_description else R.string.term_edit_start_time_description,
            startText,
        )
        val endDescription = stringResource(R.string.term_edit_end_time_description, endText)
        // 絵だけでは何のスイッチか分からないため、読み上げる名前を付ける（画面には出さない）
        val enabledLabel = stringResource(
            if (isSingleAlarm) R.string.alarm_edit_enabled_label else R.string.term_edit_enabled_label,
        )
        val fontSizeSp = arrangement.timeFontSizeSp

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(EDIT_TIME_RANGE_GAP),
                ) {
                    EditTimeText(
                        text = startText,
                        contentDescription = startDescription,
                        onClick = onStartClick,
                        fontSizeSp = fontSizeSp,
                    )
                    if (!isSingleAlarm) {
                        // 前後の時刻を「開始時刻」「終了時刻」と読むため、区切りの記号は読ませない
                        Text(
                            text = "–",
                            style = dashStyle,
                            color = MaterialTheme.customColors.subtleText,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                        if (!arrangement.endOnNextLine) {
                            EditTimeText(
                                text = endText,
                                contentDescription = endDescription,
                                onClick = onEndClick,
                                fontSizeSp = fontSizeSp,
                            )
                        }
                    }
                }
                TermAlarmSwitch(
                    checked = enabled,
                    onCheckedChange = onEnabledChange,
                    modifier = Modifier.semantics { contentDescription = enabledLabel },
                    offTrackColor = MaterialTheme.colorScheme.outlineVariant,
                    animated = true,
                )
            }
            if (!isSingleAlarm && arrangement.endOnNextLine) {
                EditTimeText(
                    text = endText,
                    contentDescription = endDescription,
                    onClick = onEndClick,
                    fontSizeSp = fontSizeSp,
                )
            }
        }
    }
}

/**
 * 編集シートの上端の段（高さ48dp）。中央に持ち手、左端に閉じる操作を置く。
 * 保存とは別の出口を、シートの高さを増やさずに常に見える位置へ置くため、持ち手と同じ段に並べる。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditSheetTopBar(onCloseClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        BottomSheetDefaults.DragHandle(modifier = Modifier.align(Alignment.Center))
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                // 閉じるアイコンの見た目の左端を、下の中身の左端(20dp)へ揃える
                .padding(start = 8.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(),
                    role = Role.Button,
                    onClick = onCloseClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.close),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.customColors.subtleText,
            )
        }
    }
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
 * 設定カードの1行（左にアイコンと見出し、右に今の値と矢印）。高さ58dp以上。押すとその設定のダイアログを開く。
 *
 * 見出しと値が1行に入るときは値を右寄せで横に置く。入らないときは値を見出しの下の行へ回し、
 * 省略記号で切らずに折り返して全部を見せる（docs/SPEC.md「文字の拡大に耐える作り」）。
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
        TitleValueLayout(
            gap = 14.dp,
            modifier = Modifier.weight(1f),
        ) {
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
            )
        }
        Icon(
            imageVector = TermChevronRightIcon,
            contentDescription = null,
            modifier = Modifier.size(17.dp),
            tint = MaterialTheme.customColors.subtleText,
        )
    }
}

/**
 * 2つの要素を、折り返さずに隙間を空けて横に並べられるか。
 * 設定行で値を横に置くか下の行へ回すか、ダイアログのボタンを横に並べるか縦に積むかの判断に使う。
 * 画面から切り離し、境目を単体テストで確かめられるようにする。幅はどれも同じ単位(px)で渡す。
 */
internal fun fitsSideBySide(firstWidth: Int, secondWidth: Int, gap: Int, availableWidth: Int): Boolean =
    firstWidth + gap + secondWidth <= availableWidth

/**
 * 見出しと値の2つを並べる。見出しの幅と値の幅の合計が入るときは横に並べて値を右端へ寄せ、
 * 入らないときは値を見出しの下へ置いて全幅で折り返す。
 * 幅の判断は、文字を折り返さずに並べたときの実際の幅（最大の固有幅）で行う。
 *
 * @param gap 横に並べるときの見出しと値の最小の隙間
 * @param content 見出し、値の順に2つの要素を置く
 */
@Composable
private fun TitleValueLayout(
    gap: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val (titleMeasurable, valueMeasurable) = measurables
        val width = constraints.maxWidth
        val gapPx = gap.roundToPx()
        val titleWidth = titleMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        val valueWidth = valueMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        val childConstraints = Constraints(maxWidth = width)

        if (fitsSideBySide(titleWidth, valueWidth, gapPx, width)) {
            // 1行に入る: 見出しは左、値は右端。高さの違いは中央で揃える
            val title = titleMeasurable.measure(childConstraints)
            val value = valueMeasurable.measure(Constraints(maxWidth = width - title.width - gapPx))
            val height = maxOf(title.height, value.height, constraints.minHeight)
            layout(width, height) {
                title.place(0, (height - title.height) / 2)
                value.place(width - value.width, (height - value.height) / 2)
            }
        } else {
            // 入らない: 値を見出しの下の行へ回す
            val title = titleMeasurable.measure(childConstraints)
            val value = valueMeasurable.measure(childConstraints)
            val height = maxOf(title.height + value.height, constraints.minHeight)
            layout(width, height) {
                title.place(0, 0)
                value.place(0, title.height)
            }
        }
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
