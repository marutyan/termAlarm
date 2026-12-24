package com.marutyan.termalarm.ui.timer

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.TimerRunState
import com.marutyan.termalarm.domain.TimerState
import com.marutyan.termalarm.domain.isTimerActive
import com.marutyan.termalarm.domain.remainingMillis
import com.marutyan.termalarm.domain.timerDisplayText
import com.marutyan.termalarm.domain.userLabelOrNull
import com.marutyan.termalarm.ui.theme.IbmPlexMono
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.isReduceMotionEnabled
import com.marutyan.termalarm.ui.theme.pressScaleEffect
import com.marutyan.termalarm.ui.theme.timerColorAnimationSpec

/**
 * 動作中タイマー1件を表示するカードComposable。
 * design/Timer.dc.html の設計に基づき、角丸20dpのカードにラベル、円形リング、中央の残り時間・印、
 * 「＋1:00」ボタンおよびリセットボタンを配置する。
 */
@Composable
fun TimerCard(
    timer: TimerState,
    nowElapsed: Long,
    nowWall: Long,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onReset: () -> Unit,
    onExtend: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { isReduceMotionEnabled(context) }
    val status = timerCardStatusOf(timer, nowElapsed, nowWall)
    val isFinished = status.isFinished
    val isRunning = status.isRunning

    val remaining = remainingMillis(timer, nowElapsed, nowWall)
    val progressState = rememberTimerProgress(
        timer = timer,
        nowElapsed = nowElapsed,
        nowWall = nowWall,
        reduceMotion = reduceMotion,
    )

    // カード背景色。完了時は主役の色に近い primaryContainer へ移り変わる
    val targetContainerColor = if (isFinished) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val containerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = timerColorAnimationSpec(),
        label = "TimerContainerColor",
    )

    // 円形リングの弧の色。一時停止時は沈んだ色 subtleText へ移り変わる
    val targetArcColor = when (timer.runState) {
        TimerRunState.RUNNING -> MaterialTheme.colorScheme.primary
        TimerRunState.PAUSED -> MaterialTheme.customColors.subtleText
        TimerRunState.FINISHED -> MaterialTheme.colorScheme.primary
    }
    val arcColor by animateColorAsState(
        targetValue = targetArcColor,
        animationSpec = timerColorAnimationSpec(),
        label = "TimerArcColor",
    )

    // 残り時間および印の色。完了時は onPrimary、一時停止時は subtleText へ移り変わる
    val targetTextColor = when (timer.runState) {
        TimerRunState.FINISHED -> MaterialTheme.colorScheme.onPrimary
        TimerRunState.RUNNING -> MaterialTheme.colorScheme.onSurface
        TimerRunState.PAUSED -> MaterialTheme.customColors.subtleText
    }
    val textColor by animateColorAsState(
        targetValue = targetTextColor,
        animationSpec = timerColorAnimationSpec(),
        label = "TimerTextColor",
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(TIMER_CARD_CORNER_RADIUS),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 35.5.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 1. 上の行: 左にラベル(16sp、薄い色)、右に閉じる「×」(24dp、タップ領域48dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
            ) {
                val formattedDuration = formatTimerDuration(timer.totalMillis)
                val userLabel = timer.userLabelOrNull()
                val labelText = if (userLabel != null) "$userLabel · $formattedDuration" else formattedDuration
                Text(
                    text = labelText,
                    style = TextStyle(
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        color = MaterialTheme.customColors.subtleText,
                    ),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(end = TIMER_CARD_CLOSE_BUTTON_SIZE),
                )

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(TIMER_CARD_CLOSE_BUTTON_SIZE),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        // 鳴動中でも「×」はタイマーを消す。止めて残すのは円の中央の役目
                        contentDescription = stringResource(R.string.timer_delete),
                        tint = MaterialTheme.customColors.subtleText,
                        modifier = Modifier.size(TIMER_CARD_CLOSE_ICON_SIZE),
                    )
                }
            }

            // ラベル行からリング上端(77.8dp)までの間隔
            Spacer(modifier = Modifier.height(18.3.dp))

            // 2. 円形のリング(直径304.7dp、線幅11.2dp) と 3. 中央の残り時間・印
            Box(
                modifier = Modifier.size(TIMER_RING_SIZE),
                contentAlignment = Alignment.Center,
            ) {
                val outlineColor = MaterialTheme.colorScheme.outline
                val primaryColor = MaterialTheme.colorScheme.primary

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = TIMER_RING_STROKE_WIDTH.toPx()
                    val radius = (size.minDimension - strokePx) / 2f
                    val arcTopLeft = Offset(strokePx / 2f, strokePx / 2f)
                    val arcSize = Size(radius * 2f, radius * 2f)

                    if (isFinished) {
                        // 完了時はリングの内側を主役の色で塗りつぶす
                        drawCircle(
                            color = primaryColor,
                            radius = radius + strokePx / 2f,
                            center = center,
                        )
                    } else {
                        // 下地の円: 地とはっきり見分けがつく輪郭の色(outline)
                        drawCircle(
                            color = outlineColor,
                            radius = radius,
                            center = center,
                            style = Stroke(width = strokePx),
                        )

                        // 残りぶんの弧: 主役の色。12時の位置(-90度)から時計回りに描き、減っていく
                        val progress = progressState.value
                        if (progress > 0.001f) {
                            val sweepAngle = 360f * progress
                            drawArc(
                                color = arcColor,
                                startAngle = -90f,
                                sweepAngle = sweepAngle,
                                useCenter = false,
                                topLeft = arcTopLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                        }
                    }
                }

                // リング中央: 残り時間 (54sp, 太さ200, 等幅数字, 28spまで自動縮小) と 一時停止/再開/停止の印 (27dp)
                val actionDesc = stringResource(status.centerActionLabelRes)
                val toggleAction = status.centerAction(onPause = onPause, onResume = onResume, onReset = onReset)
                val centerInteraction = remember { MutableInteractionSource() }

                // 残り時間を円のちょうど中心へ置く。印はその下へ重ねて配置する
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(TIMER_RING_SIZE)
                        .clickable(
                            interactionSource = centerInteraction,
                            indication = ripple(bounded = false, radius = 75.dp),
                            onClick = toggleAction,
                        )
                        .semantics { contentDescription = actionDesc },
                ) {
                    Text(
                        // 通知とステータスバーのチップも同じ文字を出す
                        text = timerDisplayText(timer, nowElapsed, nowWall),
                        style = TextStyle(
                            fontFamily = IbmPlexMono,
                            fontWeight = FontWeight.W200,
                            fontSize = 68.sp,
                            lineHeight = 68.sp,
                            letterSpacing = (-0.03).em,
                            fontFeatureSettings = "tnum",
                        ),
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = 28.sp,
                            maxFontSize = 68.sp,
                            stepSize = 1.sp,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        color = textColor,
                        modifier = Modifier.padding(horizontal = TIMER_RING_STROKE_WIDTH * 2),
                    )

                    TimerActionIcon(
                        runState = timer.runState,
                        color = textColor,
                        modifier = Modifier.offset(y = TIMER_ACTION_ICON_CENTER_OFFSET),
                    )
                }
            }

            // リングからボタン行(上端417.1dp)までの間隔
            // 設定した長さのまま止まっているときは、延長もリセットも意味が無いので出さない。
            // 純正の時計アプリも、停止して元へ戻った状態ではボタンの行ごと消える
            val isAtFullDuration = !isTimerActive(timer, nowElapsed, nowWall)
            if (!isAtFullDuration) {
            Spacer(modifier = Modifier.height(34.6.dp))

            // 4. 下に2つのボタン。「＋1:00」（幅176.2dp、高さ91.2dp、角丸45.6dp）と、リセット（直径85.4dpの円）。間隔11.2dp、中央揃え
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TIMER_BUTTON_ROW_HEIGHT),
                horizontalArrangement = Arrangement.spacedBy(TIMER_BUTTON_SPACING, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // ボタン1: ＋1:00 (幅176.2dp、高さ91.2dp、角丸45.6dp)
                val extendInteraction = remember { MutableInteractionSource() }

                Surface(
                    onClick = onExtend,
                    interactionSource = extendInteraction,
                    shape = RoundedCornerShape(45.6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .width(TIMER_EXTEND_BUTTON_WIDTH)
                        .height(TIMER_BUTTON_ROW_HEIGHT)
                        .pressScaleEffect(extendInteraction),
                ) {
                    ExtendButtonLabel(
                        status = status,
                        fontSize = 19.5.sp,
                        colorAnimationSpec = timerColorAnimationSpec(),
                        animationLabel = "TimerExtendTextColor",
                    )
                }

                // ボタン2: リセット (直径85.4dpの円)。完了時は出さない
                if (!isFinished) {
                    val resetInteraction = remember { MutableInteractionSource() }
                    val resetDesc = stringResource(R.string.timer_reset)
                    val resetIconColor = if (isRunning) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val animatedResetIconColor by animateColorAsState(
                        targetValue = resetIconColor,
                        animationSpec = timerColorAnimationSpec(),
                        label = "TimerResetIconColor",
                    )

                    Surface(
                        onClick = onReset,
                        interactionSource = resetInteraction,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .size(TIMER_RESET_BUTTON_SIZE)
                            .semantics { contentDescription = resetDesc }
                            .pressScaleEffect(resetInteraction),
                    ) {
                        ResetButtonIcon(color = animatedResetIconColor, iconSize = 32.4.dp)
                    }
                }
            }
            }

            // カードの下の余白（実測値26.1dp）
            Spacer(modifier = Modifier.height(TIMER_CARD_BOTTOM_PADDING))
        }
    }
}
