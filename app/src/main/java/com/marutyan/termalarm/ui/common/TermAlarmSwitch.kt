package com.marutyan.termalarm.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.marutyan.termalarm.ui.theme.customColors

// つまみと枠の間の余白。つまみの直径は枠の高さからこの2倍を引いた値になる
private val SWITCH_TRACK_PADDING = 3.dp

/**
 * デザインに合わせた小さなスイッチ。ホーム・アラーム・編集の3画面で、大きさと配色だけ変えて使う。
 * 見た目は枠と丸いつまみだけで、オンとオフの状態はTalkBackへスイッチとして伝える。
 *
 * @param onCheckedChange 押されたときに呼ぶ。nullなら押せる範囲を持たない見た目だけのスイッチになり、
 *   行全体を1つの切り替えとして読ませたいとき、その行の側で切り替えを受け持つために使う。
 * @param trackWidth 枠の幅。
 * @param trackHeight 枠の高さ。つまみの直径は高さから上下の余白を引いた値。
 * @param touchSize 押せる範囲の一辺。見た目より広く取り、指で狙いやすくする。
 * @param offTrackColor オフのときの枠の色。
 * @param animated trueなら150ミリ秒かけてつまみと色を動かす。falseなら即座に切り替える。
 */
@Composable
fun TermAlarmSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    trackWidth: Dp = 44.dp,
    trackHeight: Dp = 26.dp,
    touchSize: Dp = 48.dp,
    offTrackColor: Color = MaterialTheme.colorScheme.outline,
    animated: Boolean = false,
) {
    val thumbSize = trackHeight - SWITCH_TRACK_PADDING * 2
    // オフは左端、オンは枠の内側の右端。枠の幅から左右の余白とつまみの直径を引いた分だけ動かす
    val thumbTravel = trackWidth - SWITCH_TRACK_PADDING * 2 - thumbSize
    val trackColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else offTrackColor,
        animationSpec = if (animated) tween(150) else snap(),
        label = "switchTrackColor",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.surface else MaterialTheme.customColors.subtleText,
        animationSpec = if (animated) tween(150) else snap(),
        label = "switchThumbColor",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) thumbTravel else 0.dp,
        animationSpec = if (animated) tween(150) else snap(),
        label = "switchThumbOffset",
    )

    val toggleModifier = if (onCheckedChange != null) {
        Modifier.toggleable(
            value = checked,
            interactionSource = remember { MutableInteractionSource() },
            indication = ripple(bounded = false, radius = touchSize / 2),
            role = Role.Switch,
            onValueChange = onCheckedChange,
        )
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(touchSize)
            .then(toggleModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = trackWidth, height = trackHeight)
                .clip(RoundedCornerShape(trackHeight / 2))
                .background(trackColor)
                .padding(SWITCH_TRACK_PADDING),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        }
    }
}
