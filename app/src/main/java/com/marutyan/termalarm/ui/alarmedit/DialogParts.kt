package com.marutyan.termalarm.ui.alarmedit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R

// 編集画面から開くダイアログ(間隔・ミッション・ラベル)で共通に使う部品。

// 押せない「決定」の不透明度。Material 3の無効な部品と同じ値にする
private const val DISABLED_ALPHA = 0.38f

/**
 * 枠付きの選択肢（等間隔/加速、間隔のチップ、Easy/Hard など）。
 * 選ばれていると枠を主役の色にし、背景を[selectedColor]で塗る。
 * 選ばれているかをTalkBackへ伝えるため、ラジオボタンとして選択の状態を持たせる。
 */
@Composable
internal fun SelectableChip(
    selected: Boolean,
    onClick: () -> Unit,
    shape: Shape,
    selectedColor: Color,
    unselectedColor: Color,
    unselectedBorderColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) selectedColor else unselectedColor)
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else unselectedBorderColor,
                shape = shape,
            )
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * ダイアログ下端の「キャンセル」と「決定」。右寄せで横に並べる。
 * 文字が大きく、2つが折り返さずに横に並ばないときだけ、決定を上、キャンセルを下にして全幅で縦に積む。
 * ボタンの文字を折り返すと「決定」が2行に割れて読みにくいため、文字は折り返さない。
 * [decideEnabled]がfalseの間は「決定」を薄くし、押しても何も起きないようにする。
 */
@Composable
internal fun CancelDecideButtons(
    onCancel: () -> Unit,
    onDecide: () -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    decideEnabled: Boolean = true,
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            // 高さは最低44dpにとどめ、大きい文字のときは文字に合わせて伸ばす。固定すると文字の上下が切れる
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        role = Role.Button,
                        onClick = onCancel,
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.cancel),
                    fontSize = 14.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .alpha(if (decideEnabled) 1f else DISABLED_ALPHA)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(
                        enabled = decideEnabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        role = Role.Button,
                        onClick = onDecide,
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.decide),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
    ) { measurables, constraints ->
        val (cancelMeasurable, decideMeasurable) = measurables
        val width = constraints.maxWidth
        val spacingPx = spacing.roundToPx()
        val cancelWidth = cancelMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        val decideWidth = decideMeasurable.maxIntrinsicWidth(Constraints.Infinity)

        if (fitsSideBySide(cancelWidth, decideWidth, spacingPx, width)) {
            // 横に並ぶ: キャンセル、決定の順に右寄せ。高さの違いは中央で揃える
            val cancel = cancelMeasurable.measure(Constraints(maxWidth = cancelWidth))
            val decide = decideMeasurable.measure(Constraints(maxWidth = decideWidth))
            val height = maxOf(cancel.height, decide.height, constraints.minHeight)
            layout(width, height) {
                val decideX = width - decide.width
                decide.place(decideX, (height - decide.height) / 2)
                cancel.place(decideX - spacingPx - cancel.width, (height - cancel.height) / 2)
            }
        } else {
            // 並ばない: 主な操作の決定を上、キャンセルを下にして、どちらも全幅にする
            val fullWidth = Constraints.fixedWidth(width)
            val decide = decideMeasurable.measure(fullWidth)
            val cancel = cancelMeasurable.measure(fullWidth)
            val height = maxOf(decide.height + spacingPx + cancel.height, constraints.minHeight)
            layout(width, height) {
                decide.place(0, 0)
                cancel.place(0, decide.height + spacingPx)
            }
        }
    }
}
