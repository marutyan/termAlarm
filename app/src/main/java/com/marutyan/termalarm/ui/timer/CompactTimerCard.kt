package com.marutyan.termalarm.ui.timer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.TimerState
import com.marutyan.termalarm.domain.timerDisplayText
import com.marutyan.termalarm.domain.userLabelOrNull
import com.marutyan.termalarm.ui.theme.IbmPlexMono
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.isReduceMotionEnabled
import com.marutyan.termalarm.ui.theme.pressScaleEffect
import com.marutyan.termalarm.ui.theme.timerColorAnimationSpec

/**
 * 2件以上のタイマーがある場合に2列で表示する小型カードComposable。
 * 純正時計アプリの実測値(幅213dp、高さ287dp、角丸24dp、直径160dpの円、高さ48dpのボタン等)に基づき、
 * 画面幅から計算された動的な幅と高さで描画する。
 * 動作中は主役の色(primaryContainer)で塗りつぶした円、停止中は線だけの円とリセットボタンを表示し、
 * 複数タイマーの一覧性と操作性を両立する役割を持つ。
 *
 * @param timer 対象のタイマー状態
 * @param cardWidth 計算されたカードの幅
 * @param cardHeight 計算されたカードの高さ
 * @param nowElapsed 基準経過時刻(elapsedRealtime)
 * @param nowWall 基準壁時計時刻(wallClockMillis)
 * @param onPause 一時停止要求時のコールバック
 * @param onResume 再開要求時のコールバック
 * @param onReset リセット(やり直し)要求時のコールバック
 * @param onExtend 1分延長要求時のコールバック
 * @param onDelete 削除要求時のコールバック
 * @param modifier 外部から適用するModifier
 */
@Composable
fun CompactTimerCard(
    timer: TimerState,
    cardWidth: Dp,
    cardHeight: Dp,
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
    val isPaused = status.isPaused

    // 動作中(RUNNING/FINISHED)は主役の色の暗めの面(primaryContainer)、停止中は控えめな面(surfaceContainer)
    val targetContainerColor = if (isRunning || isFinished) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val containerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = if (reduceMotion) snap() else timerColorAnimationSpec(),
        label = "CompactTimerContainerColor",
    )

    // 円の描画色。動作中はprimaryで塗りつぶし、停止中はprimaryの線で描く
    val targetCircleColor = MaterialTheme.colorScheme.primary
    val circleColor by animateColorAsState(
        targetValue = targetCircleColor,
        animationSpec = if (reduceMotion) snap() else timerColorAnimationSpec(),
        label = "CompactTimerCircleColor",
    )

    // 円の中の文字・印の色。動作中はonPrimary、停止中はonSurface
    val targetTextColor = if (isRunning || isFinished) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val textColor by animateColorAsState(
        targetValue = targetTextColor,
        animationSpec = if (reduceMotion) snap() else timerColorAnimationSpec(),
        label = "CompactTimerTextColor",
    )

    // 見出しやアイコンの補助色。動作中はonPrimaryの控えめな透過、停止中はsubtleText
    val targetSubtleColor = if (isRunning || isFinished) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
    } else {
        MaterialTheme.customColors.subtleText
    }
    val subtleColor by animateColorAsState(
        targetValue = targetSubtleColor,
        animationSpec = if (reduceMotion) snap() else timerColorAnimationSpec(),
        label = "CompactTimerSubtleColor",
    )

    val circleSize = cardWidth * COMPACT_TIMER_RING_SIZE_RATIO
    val circleTopOffset = cardHeight * COMPACT_TIMER_RING_TOP_OFFSET_RATIO
    val buttonWidth = cardWidth * COMPACT_TIMER_EXTEND_BUTTON_WIDTH_RATIO
    val buttonHeight = cardWidth * COMPACT_TIMER_EXTEND_BUTTON_HEIGHT_RATIO
    val ringToButtonGap = cardWidth * COMPACT_TIMER_RING_TO_BUTTON_GAP_RATIO
    val buttonToBottomGap = cardWidth * COMPACT_TIMER_BUTTON_TO_BOTTOM_GAP_RATIO

    // 操作ボタンの押せる範囲を44dp以上確保するため、見た目の高さを保ちつつ上下の余白を案分して調整する
    val touchTargetHeight = maxOf(buttonHeight, COMPACT_TIMER_MIN_TOUCH_TARGET_SIZE)
    val extraTouchHeight = (touchTargetHeight - buttonHeight).coerceAtLeast(0.dp)
    val adjustedTopGap = (ringToButtonGap - extraTouchHeight / 2).coerceAtLeast(0.dp)
    val adjustedBottomGap = (buttonToBottomGap - extraTouchHeight / 2).coerceAtLeast(0.dp)

    Card(
        modifier = modifier
            .width(cardWidth)
            .height(cardHeight),
        shape = RoundedCornerShape(COMPACT_TIMER_CARD_CORNER_RADIUS),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 1. 上の見出し行: 左にタイマーの名前 (右端は44dpの閉じるボタン領域を確保)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(circleTopOffset)
                        .padding(start = 16.dp, end = COMPACT_TIMER_MIN_TOUCH_TARGET_SIZE),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val formattedDuration = formatTimerDuration(timer.totalMillis)
                    val userLabel = timer.userLabelOrNull()
                    val labelText = userLabel ?: formattedDuration
                    Text(
                        text = labelText,
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                            color = subtleColor,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // 2. まん中の円 (直径: カード幅の0.75倍) と 残り時間・印
                val actionDesc = stringResource(status.centerActionLabelRes)
                val toggleAction = status.centerAction(onPause = onPause, onResume = onResume, onReset = onReset)
                val centerInteraction = remember { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .size(circleSize)
                        .clickable(
                            interactionSource = centerInteraction,
                            indication = ripple(bounded = false, radius = 45.dp),
                            onClick = toggleAction,
                        )
                        .semantics { contentDescription = actionDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = COMPACT_TIMER_RING_STROKE_WIDTH.toPx()
                        val radius = (size.minDimension - strokePx) / 2f

                        if (isRunning || isFinished) {
                            // 動作中: 円を主役の色で塗りつぶす
                            drawCircle(
                                color = circleColor,
                                radius = size.minDimension / 2f,
                                center = center,
                            )
                        } else {
                            // 止まっているとき: 円は線だけ（太さ 7dp）で描く
                            drawCircle(
                                color = circleColor,
                                radius = radius,
                                center = center,
                                style = Stroke(width = strokePx),
                            )
                        }
                    }

                    // 円の中の残り時間テキスト
                    Text(
                        text = timerDisplayText(timer, nowElapsed, nowWall),
                        style = TextStyle(
                            fontFamily = IbmPlexMono,
                            fontWeight = FontWeight.W200,
                            fontSize = 32.sp,
                            lineHeight = 36.sp,
                            letterSpacing = (-0.02).em,
                            fontFeatureSettings = "tnum",
                        ),
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = 16.sp,
                            maxFontSize = 32.sp,
                            stepSize = 1.sp,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        color = textColor,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )

                    // 一時停止・再開・停止の印
                    TimerActionIcon(
                        runState = timer.runState,
                        color = textColor,
                        modifier = Modifier
                            .size(COMPACT_TIMER_ACTION_ICON_SIZE)
                            .offset(y = COMPACT_TIMER_ACTION_ICON_CENTER_OFFSET),
                    )
                }

                // 円の下端からボタンまでの余白 (実測20dp相当の比率)
                Spacer(modifier = Modifier.height(adjustedTopGap))

                // 3. 下のボタン行: 「+1:00」と、止まっているときだけ右へ小さく出す「リセット」
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(touchTargetHeight),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // +1:00 ボタン: 見た目の高さをbuttonHeightとしつつ、タップ領域はtouchTargetHeight(44dp以上)を確保
                    val extendInteraction = remember { MutableInteractionSource() }
                    val extendDesc = stringResource(R.string.timer_extend_one_minute_button)

                    Box(
                        modifier = Modifier
                            .width(buttonWidth)
                            .height(touchTargetHeight)
                            .clickable(
                                interactionSource = extendInteraction,
                                indication = ripple(bounded = false, radius = buttonWidth / 2),
                                onClick = onExtend,
                            )
                            .semantics { contentDescription = extendDesc },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(buttonHeight / 2),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .width(buttonWidth)
                                .height(buttonHeight)
                                .pressScaleEffect(extendInteraction),
                        ) {
                            ExtendButtonLabel(
                                status = status,
                                fontSize = 14.sp,
                                colorAnimationSpec = if (reduceMotion) snap() else timerColorAnimationSpec(),
                                animationLabel = "CompactTimerExtendTextColor",
                            )
                        }
                    }

                    // リセットボタン: 止まっているとき(PAUSED)だけ +1:00 の右へ小さく出す
                    if (isPaused) {
                        val resetInteraction = remember { MutableInteractionSource() }
                        val resetDesc = stringResource(R.string.timer_reset)
                        val resetIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                        val animatedResetIconColor by animateColorAsState(
                            targetValue = resetIconColor,
                            animationSpec = if (reduceMotion) snap() else timerColorAnimationSpec(),
                            label = "CompactTimerResetIconColor",
                        )

                        Box(
                            modifier = Modifier
                                .size(touchTargetHeight)
                                .clickable(
                                    interactionSource = resetInteraction,
                                    indication = ripple(bounded = false, radius = touchTargetHeight / 2),
                                    onClick = onReset,
                                )
                                .semantics { contentDescription = resetDesc },
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .size(buttonHeight)
                                    .pressScaleEffect(resetInteraction),
                            ) {
                                ResetButtonIcon(color = animatedResetIconColor, iconSize = 20.dp)
                            }
                        }
                    }
                }

                // カード下端までの余白 (実測14dp相当の比率)
                Spacer(modifier = Modifier.height(adjustedBottomGap))
            }

            // 右上の閉じる「×」ボタン:
            // 見出し行の狭い高さ(約31dp〜36dp)に制限されず44dpのタップ領域を確保するため、カード右上に配置する
            val deleteInteraction = remember { MutableInteractionSource() }
            // 鳴動中でも「×」はタイマーを消す。止めて残すのは円の中央の役目
            val deleteDesc = stringResource(R.string.timer_delete)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(COMPACT_TIMER_MIN_TOUCH_TARGET_SIZE)
                    .clickable(
                        interactionSource = deleteInteraction,
                        indication = ripple(bounded = false, radius = 20.dp),
                        onClick = onDelete,
                    )
                    .semantics { contentDescription = deleteDesc },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = null,
                    tint = subtleColor,
                    modifier = Modifier
                        .size(20.dp)
                        .offset(y = (circleTopOffset - COMPACT_TIMER_MIN_TOUCH_TARGET_SIZE) / 2),
                )
            }
        }
    }
}
