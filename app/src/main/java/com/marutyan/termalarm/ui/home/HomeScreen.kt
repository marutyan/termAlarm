package com.marutyan.termalarm.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.canEndTodaySession
import com.marutyan.termalarm.domain.scheduleSummary
import com.marutyan.termalarm.ui.common.DAYS_MONDAY_FIRST
import com.marutyan.termalarm.ui.common.SCREEN_HORIZONTAL_PADDING
import com.marutyan.termalarm.ui.common.TOP_BAR_CONTENT_GAP
import com.marutyan.termalarm.ui.common.TermAlarmSwitch
import com.marutyan.termalarm.ui.common.TermAlarmTopBar
import com.marutyan.termalarm.ui.common.clockTimePattern
import com.marutyan.termalarm.ui.common.dashedBorder
import com.marutyan.termalarm.ui.common.dayShortLabel
import com.marutyan.termalarm.ui.common.formatClockMinutes
import com.marutyan.termalarm.ui.permission.ExactAlarmPermissionBanner
import com.marutyan.termalarm.ui.permission.FullScreenIntentPermissionBanner
import com.marutyan.termalarm.ui.permission.NotificationPermissionBanner
import com.marutyan.termalarm.ui.theme.IbmPlexMono
import com.marutyan.termalarm.ui.theme.customColors
import java.time.DayOfWeek
import java.time.ZonedDateTime

/**
 * ホーム画面の最上位Composable。
 * 11個の主要要素を上から順に配置し、進行中タームや登録件数に応じて適切に出し分ける。
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    modifier: Modifier = Modifier,
    onAddTerm: () -> Unit = {},
    onEditTerm: (Long) -> Unit = {},
    onEndTodayTerm: (Long) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenPrivacyPolicy: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
) {
    val terms by viewModel.terms.collectAsStateWithLifecycle()

    // 追加した直後に一番下まで送られないよう、件数が増えたら上へ戻す。
    // 追加のボタンが一覧の下にあり、シートを閉じたときにそこへ焦点が戻るのが原因
    val scrollState = rememberScrollState()
    var previousTermCount by rememberSaveable { mutableIntStateOf(terms.size) }
    LaunchedEffect(terms.size) {
        if (terms.size > previousTermCount) scrollState.animateScrollTo(0)
        previousTermCount = terms.size
    }
    // 鳴動は分の単位でしか起きないため、次の鳴動や終了できるかの判定は分が変わったときだけ計算し直す。
    // 秒まで動く時計は HomeClock の中だけで描き直す
    val now = rememberCurrentMinute()
    val timePattern = remember { clockTimePattern(false) }

    // 画面上部の帯。スクロールの外へ置き、どの画面でも同じ位置に固定する
    Column(modifier = modifier.fillMaxSize()) {
        TermAlarmTopBar(
            onOpenSettings = onOpenSettings,
            onOpenPrivacyPolicy = onOpenPrivacyPolicy,
            onOpenAbout = onOpenAbout,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = SCREEN_HORIZONTAL_PADDING, end = SCREEN_HORIZONTAL_PADDING, bottom = 24.dp),
        ) {
            Spacer(modifier = Modifier.height(TOP_BAR_CONTENT_GAP))

            // 1〜2. 現在時刻と日付
            HomeClock(timePattern = timePattern)

            // 権限バナー（通知権限・正確なアラーム権限）。足りないものがあれば縦に並べ、足りているときは余白も作らない
            NotificationPermissionBanner()
            ExactAlarmPermissionBanner()
            FullScreenIntentPermissionBanner()

            // 3. 34dp空ける
            Spacer(modifier = Modifier.height(34.dp))

            // 4〜8. 次に鳴るターム。進行中のタームがある場合のみ表示する
            NextTriggerSection(
                terms = terms,
                now = now,
                timePattern = timePattern,
                onEndTodayTerm = onEndTodayTerm,
            )

            // 9. 「ターム」の小見出し（タームが1件以上ある場合のみ表示）
            if (terms.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.home_section_terms),
                    style = TextStyle(
                        fontFamily = IbmPlexMono,
                        fontSize = 13.sp,
                        letterSpacing = 0.15.em,
                        color = MaterialTheme.customColors.subtleText,
                    ),
                    modifier = Modifier.padding(bottom = 11.dp),
                )
            }

            // 10. タームのカード一覧
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                terms.forEach { schedule ->
                    TermCard(
                        schedule = schedule,
                        timePattern = timePattern,
                        now = now,
                        onEndTodayTerm = onEndTodayTerm,
                        onToggleEnabled = { enabled ->
                            viewModel.toggleEnabled(schedule, enabled)
                        },
                        onToggleDay = { day -> viewModel.toggleDay(schedule.id, day) },
                        onClick = { onEditTerm(schedule.id) },
                    )
                }

                // 11. 「タームを追加」。高さ52dp、破線の枠
                AddTermButton(onClick = onAddTerm)
            }
        }
    }
}

/** カードの曜日の丸の大きさ。設計図 design/Main.dc.html の26dpより、文字を読みやすくするため大きくしている。 */
private val TERM_DAY_CIRCLE_SIZE = 32.dp

/** 曜日を押せる範囲の横幅。丸より広げて指で狙いやすくする。7つが収まらない幅では、幅を7等分した値まで縮める。 */
private val TERM_DAY_TOUCH_WIDTH = 42.dp

/** 曜日を押せる範囲の高さ。丸の外側にも余裕を持たせて押し外しを減らす。 */
private val TERM_DAY_TOUCH_HEIGHT = 44.dp

/**
 * 個別のターム情報を表示するカードComposable。
 * 左端の帯、時刻範囲、曜日の丸、要約、有効無効スイッチを包含する。
 */
@Composable
private fun TermCard(
    schedule: AlarmSchedule,
    timePattern: String,
    now: ZonedDateTime,
    onEndTodayTerm: (Long) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleDay: (DayOfWeek) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val surfaceContainer = MaterialTheme.colorScheme.surfaceContainer
    val primaryColor = MaterialTheme.colorScheme.primary
    val subtleTextColor = MaterialTheme.customColors.subtleText

    val accentColor = if (schedule.enabled) primaryColor else MaterialTheme.colorScheme.outline
    val timeColor = if (schedule.enabled) MaterialTheme.colorScheme.onSurface else subtleTextColor

    val startStr = remember(schedule.startMinutes, timePattern) {
        formatClockMinutes(schedule.startMinutes, timePattern)
    }
    val endStr = remember(schedule.endMinutes, timePattern) {
        formatClockMinutes(schedule.endMinutes, timePattern)
    }
    val timeRangeText = "$startStr \u2013 $endStr"
    val summaryText = remember(schedule) { scheduleSummary(schedule) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(surfaceContainer, RoundedCornerShape(3.dp))
            .drawBehind {
                val strokeWidth = 1.dp.toPx()
                val half = strokeWidth / 2f
                val r = 3.dp.toPx()
                drawRoundRect(
                    color = outlineVariant,
                    topLeft = Offset(half, half),
                    size = Size(size.width - strokeWidth, size.height - strokeWidth),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = strokeWidth),
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
            )
            // 上下の余白は中身の側へ付ける。行に付けると左の帯もそのぶん短くなる
            .padding(end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左端の4dpの帯
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(
                    color = accentColor,
                    shape = RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp),
                ),
        )

        Spacer(modifier = Modifier.width(12.dp))

        // 中央コンテンツ
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            // 時刻の範囲
            Text(
                text = timeRangeText,
                style = TextStyle(
                    fontFamily = IbmPlexMono,
                    fontSize = 27.sp,
                    lineHeight = 30.sp,
                    fontFeatureSettings = "tnum",
                    color = timeColor,
                ),
            )

            // 曜日の丸。カードの上でそのまま押して繰り返す曜日を切り替える。
            // 幅の狭い端末では7つが収まるよう、押せる範囲を幅の7等分まで縮め、丸もその幅を超えないようにする。
            // カードは高さを中身から決める(IntrinsicSize)ため、幅を測るBoxWithConstraintsは使えず、weightで分ける
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DAYS_MONDAY_FIRST.forEach { day ->
                    TermDayCircle(
                        label = dayShortLabel(day),
                        selected = day in schedule.repeatDays,
                        termEnabled = schedule.enabled,
                        onToggle = { onToggleDay(day) },
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }

            // 間隔と回数
            Text(
                text = summaryText,
                style = TextStyle(
                    fontSize = 14.5.sp,
                    color = subtleTextColor,
                ),
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        // 右端の切り替えスイッチ 40×24dp
        val switchDesc = stringResource(R.string.home_term_switch_description, timeRangeText)
        TermAlarmSwitch(
            checked = schedule.enabled,
            onCheckedChange = { enabled ->
                // 鳴動中のタームを誤って無効化すると、その日の残りの鳴動がまとめて終了してしまう。
                // そのためセッション進行中にスイッチを切る場合は、即時無効化せず既存の確認ダイアログへ誘導する。
                if (!enabled && canEndTodaySession(schedule, now)) {
                    onEndTodayTerm(schedule.id)
                } else {
                    onToggleEnabled(enabled)
                }
            },
            modifier = Modifier.semantics { contentDescription = switchDesc },
            trackWidth = 40.dp,
            trackHeight = 24.dp,
        )
    }
}

/**
 * カードの曜日の丸1つ。押すとその曜日を繰り返しに入れたり外したりする。
 * 選んだかどうかをTalkBackへ伝えるため、チェックボックスとして状態を持たせる。
 */
@Composable
private fun TermDayCircle(
    label: String,
    selected: Boolean,
    termEnabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val subtleTextColor = MaterialTheme.customColors.subtleText
    val circleBg = when {
        selected && termEnabled -> primaryColor
        selected && !termEnabled -> subtleTextColor
        else -> Color.Transparent
    }
    val circleFg = when {
        selected && termEnabled -> MaterialTheme.colorScheme.surface
        selected && !termEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> subtleTextColor
    }

    val dayDesc = stringResource(R.string.home_term_day_description, label)
    Box(
        // 幅が足りないときは、親から渡される最大幅まで縮む
        modifier = modifier
            .size(width = TERM_DAY_TOUCH_WIDTH, height = TERM_DAY_TOUCH_HEIGHT)
            .semantics { contentDescription = dayDesc }
            .toggleable(
                value = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 22.dp),
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            // 押せる範囲が丸より狭くなったときも楕円にならないよう、幅に合わせた正方形にする
            modifier = Modifier
                .widthIn(max = TERM_DAY_CIRCLE_SIZE)
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(circleBg, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = TextStyle(
                    fontSize = 15.sp,
                    color = circleFg,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                ),
            )
        }
    }
}

/**
 * ターム追加操作を受け付ける破線枠ボタンComposable。
 */
@Composable
private fun AddTermButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val outlineColor = MaterialTheme.colorScheme.outline
    val subtleTextColor = MaterialTheme.customColors.subtleText

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .dashedBorder(
                width = 1.dp,
                color = outlineColor,
                cornerRadius = 3.dp,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(modifier = Modifier.size(15.dp)) {
            val strokeWidth = 1.8.dp.toPx()
            val halfW = size.width / 2f
            val halfH = size.height / 2f
            drawLine(
                color = subtleTextColor,
                start = Offset(halfW, 2.5.dp.toPx()),
                end = Offset(halfW, size.height - 2.5.dp.toPx()),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = subtleTextColor,
                start = Offset(2.5.dp.toPx(), halfH),
                end = Offset(size.width - 2.5.dp.toPx(), halfH),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = stringResource(R.string.home_add_term),
            style = TextStyle(
                fontSize = 14.5.sp,
                color = subtleTextColor,
            ),
        )
    }
}
