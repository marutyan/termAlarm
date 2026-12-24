package com.marutyan.termalarm.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.AppTheme
import com.marutyan.termalarm.ui.theme.BlackPrimary
import com.marutyan.termalarm.ui.theme.BlackSurface
import com.marutyan.termalarm.ui.theme.DynamicThemePreviewColors
import com.marutyan.termalarm.ui.theme.IbmPlexMono
import com.marutyan.termalarm.ui.theme.LightPrimary
import com.marutyan.termalarm.ui.theme.LightSurface
import com.marutyan.termalarm.ui.theme.NavyPrimary
import com.marutyan.termalarm.ui.theme.NavySurface
import com.marutyan.termalarm.ui.theme.customColors

/**
 * カードの中で行と行の間に引く1dpの区切り線を、行の下端に描く。
 * 設定画面とミニゲーム一覧の行で同じ線を使うため、ここだけで描く。最後の行ではvisibleをfalseにする。
 */
internal fun Modifier.rowDivider(color: Color, visible: Boolean): Modifier = drawBehind {
    if (visible) {
        val strokeWidth = 1.dp.toPx()
        // 線の太さの半分だけ上へずらし、行の下端の内側に収める
        val y = size.height - strokeWidth / 2f
        drawLine(
            color = color,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = strokeWidth,
        )
    }
}

/**
 * 設定画面のセクション見出しテキスト。
 * 等幅フォントで控えめな大文字トラッキングを設定して表示する。
 */
@Composable
internal fun SettingsSectionHeader(
    text: String,
    topPadding: Dp = 4.dp,
) {
    Text(
        text = text,
        style = TextStyle(
            fontFamily = IbmPlexMono,
            fontSize = 13.sp,
            letterSpacing = 0.15.em,
            color = MaterialTheme.customColors.subtleText,
        ),
        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = topPadding, bottom = 2.dp),
    )
}

/**
 * 各セクションの項目を束ねる角丸カードコンテナ。
 * カード背景と角丸14dpを適用して内部要素をグループ化する。
 */
@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

/**
 * アイコン、項目名、値、矢印アイコンからなる設定の基本行。
 * 44dp以上の操作領域を保ち、タップ時にダイアログや遷移アクションを呼ぶ。
 */
@Composable
internal fun SettingsRow(
    icon: ImageVector,
    title: String,
    value: String?,
    isLast: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtleTextColor = MaterialTheme.customColors.subtleText
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
            )
            .rowDivider(MaterialTheme.colorScheme.background, visible = !isLast)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 左アイコン
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = subtleTextColor,
        )

        // 項目名
        Text(
            text = title,
            style = TextStyle(fontSize = 15.sp, color = onSurfaceColor),
            modifier = Modifier.weight(1f),
        )

        // 値
        if (value != null) {
            Text(
                text = value,
                style = TextStyle(
                    fontSize = 14.sp,
                    color = subtleTextColor,
                ),
            )
        }

        // 矢印chevron
        ChevronRightIcon()
    }
}

/**
 * バイブレーション等のON/OFFを切り替えるスイッチ行コンポーネント。
 * design/Settings.dc.html記載の44dp×26dp角丸トグルスイッチ意匠を再現する。
 * スイッチは絵で描いているため、行をtoggleableにして、読み上げにスイッチであることとオン・オフを伝える。
 */
@Composable
internal fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    isChecked: Boolean,
    isLast: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtleTextColor = MaterialTheme.customColors.subtleText
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val outlineVariantColor = MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .toggleable(
                value = isChecked,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .rowDivider(MaterialTheme.colorScheme.background, visible = !isLast)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = subtleTextColor,
        )

        Text(
            text = title,
            style = TextStyle(fontSize = 15.sp, color = onSurfaceColor),
            modifier = Modifier.weight(1f),
        )

        // カスタムトグルスイッチ (44dp x 26dp, 角丸13dp)
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(26.dp)
                .background(
                    color = if (isChecked) primaryColor else outlineVariantColor,
                    shape = RoundedCornerShape(13.dp),
                )
                .padding(3.dp),
            contentAlignment = if (isChecked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .background(
                        color = if (isChecked) surfaceColor else subtleTextColor,
                        shape = CircleShape,
                    ),
            )
        }
    }
}

/**
 * 配色テーマの選択行コンポーネント。
 * 丸プレビューを並べて表示し、丸を直接タップして切り替える。
 */
@Composable
internal fun SettingsThemeRow(
    selectedTheme: AppTheme,
    onSelectTheme: (AppTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtleTextColor = MaterialTheme.customColors.subtleText
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val isDynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    // この行だけは行全体を押させない。丸をその場で切り替えるため、押し先が二つになると紛らわしい
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = SettingsThemeIcon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = subtleTextColor,
        )

        Text(
            text = stringResource(R.string.settings_theme_item_title),
            style = TextStyle(fontSize = 15.sp, color = onSurfaceColor),
            modifier = Modifier.weight(1f),
        )

        // 配色の丸プレビュー
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThemeCircle(
                brush = remember { halfSplitBrush(NavySurface, NavyPrimary) },
                label = stringResource(R.string.settings_theme_navy),
                isSelected = selectedTheme == AppTheme.NAVY,
                onClick = { onSelectTheme(AppTheme.NAVY) },
            )
            ThemeCircle(
                brush = remember { halfSplitBrush(BlackSurface, BlackPrimary) },
                label = stringResource(R.string.settings_theme_black),
                isSelected = selectedTheme == AppTheme.BLACK,
                onClick = { onSelectTheme(AppTheme.BLACK) },
            )
            ThemeCircle(
                brush = remember { halfSplitBrush(LightSurface, LightPrimary) },
                label = stringResource(R.string.settings_theme_light),
                isSelected = selectedTheme == AppTheme.LIGHT,
                onClick = { onSelectTheme(AppTheme.LIGHT) },
            )
            if (isDynamicAvailable) {
                // 端末の色は壁紙連携を連想させる3色グラデーションで示す
                ThemeCircle(
                    brush = remember { Brush.linearGradient(colors = DynamicThemePreviewColors) },
                    label = stringResource(R.string.settings_theme_dynamic),
                    isSelected = selectedTheme == AppTheme.DYNAMIC,
                    onClick = { onSelectTheme(AppTheme.DYNAMIC) },
                )
            }
        }
    }
}

/**
 * 配色を選ぶ円の大きさ。
 * 行の上でそのまま押して切り替えるため、指で狙える大きさにする。
 */
private val THEME_CIRCLE_SIZE = 28.dp

/**
 * 単色配色の円を、左上を背景色、右下を主役色に斜めに塗り分けるBrush。
 * 背景色だけだと、黒(#0A0A0A)と紺(#0B1530)が明るい画面ではほぼ同じに見えて区別できない。
 * 同じ位置で色を止めて境目をはっきり出す。
 */
private fun halfSplitBrush(surfaceColor: Color, accentColor: Color): Brush =
    Brush.linearGradient(
        0f to surfaceColor,
        0.5f to surfaceColor,
        0.5f to accentColor,
        1f to accentColor,
    )

/**
 * 配色テーマの円。押すとその配色へ切り替わる。
 * 選択中は主役色2dpの枠線で示す。塗りは配色ごとのbrushで渡す。
 */
@Composable
private fun ThemeCircle(
    brush: Brush,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outline

    Box(
        modifier = modifier
            .size(THEME_CIRCLE_SIZE)
            // 丸は色だけなので、読み上げには配色の名前と選ばれているかを渡す
            .semantics {
                contentDescription = label
                role = Role.RadioButton
                selected = isSelected
            }
            .background(brush, CircleShape)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) primaryColor else outlineColor,
                shape = CircleShape,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 16.dp),
                onClick = onClick,
            ),
    )
}

/**
 * 設定行の右端に配置されるchevron-right意匠。
 */
@Composable
private fun ChevronRightIcon() {
    Icon(
        imageVector = SettingsChevronRightIcon,
        contentDescription = null,
        modifier = Modifier.size(17.dp),
        tint = MaterialTheme.customColors.subtleText,
    )
}
