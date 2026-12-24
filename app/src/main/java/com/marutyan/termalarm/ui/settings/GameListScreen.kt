package com.marutyan.termalarm.ui.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.GameType
import com.marutyan.termalarm.domain.canToggleGame
import com.marutyan.termalarm.domain.isGameAvailableOnDevice
import com.marutyan.termalarm.ui.theme.HeadlineStyle
import com.marutyan.termalarm.ui.theme.customColors

/**
 * 出題するミニゲーム一覧画面に表示する各項目の定義情報。
 * GameType、表示名リソース、短い説明リソースを保持する。
 * この端末で選べるかどうかはdomainの[isGameAvailableOnDevice]だけで決め、ここには重ねて持たない。
 */
private data class GameListItemInfo(
    val type: GameType,
    val nameRes: Int,
    val noteRes: Int,
)

// 一覧に並べる順と、各種類の表示名・補足説明
private val GAME_ITEMS = listOf(
    GameListItemInfo(GameType.ARITHMETIC, R.string.game_kind_arithmetic, R.string.game_note_arithmetic),
    GameListItemInfo(GameType.SEQUENTIAL_TAP, R.string.game_kind_sequential_tap, R.string.game_note_sequential_tap),
    GameListItemInfo(GameType.TRANSCRIBE, R.string.game_kind_transcribe, R.string.game_note_transcribe),
    GameListItemInfo(GameType.MIRROR_TEXT, R.string.game_kind_mirror_text, R.string.game_note_mirror_text),
    GameListItemInfo(GameType.SEQUENCE_RECALL, R.string.game_kind_sequence_recall, R.string.game_note_sequence_recall),
    GameListItemInfo(GameType.MEMORY_PAIRS, R.string.game_kind_memory_pairs, R.string.game_note_memory_pairs),
    GameListItemInfo(GameType.COUNT_SHAPES, R.string.game_kind_count_shapes, R.string.game_note_count_shapes),
    GameListItemInfo(GameType.COLOR_WORD, R.string.game_kind_color_word, R.string.game_note_color_word),
    GameListItemInfo(GameType.SHAKE_DEVICE, R.string.game_kind_shake_device, R.string.game_note_shake_device),
    GameListItemInfo(GameType.WALK, R.string.game_kind_walk, R.string.game_note_walk),
)

/**
 * 出題するミニゲームを選択する画面。design/GameList.dc.htmlの設計に基づき、
 * 10種類のミニゲームを並べてチェックボックスで選択・解除を提供する。
 * 加速度センサーの有無に応じた選択可否と、この端末で出題できる種類を0にさせない制約は、domainの[canToggleGame]に従う。
 */
@Composable
fun GameListScreen(
    viewModel: SettingsViewModel,
    hasShakeSensor: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val enabledGames = settings.enabledGames
    val context = LocalContext.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                top = statusBarTop + 24.dp,
                start = 18.dp,
                end = 18.dp,
                bottom = 32.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 戻るボタンと見出し「ミニゲーム」
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = MaterialTheme.customColors.subtleText,
                )
            }
            Text(
                text = stringResource(R.string.game_list_title),
                style = TextStyle(
                    fontFamily = HeadlineStyle.fontFamily,
                    fontWeight = FontWeight.W300,
                    fontSize = 24.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }

        // 説明文
        Text(
            text = stringResource(R.string.game_list_subtitle),
            style = TextStyle(
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.customColors.subtleText,
            ),
        )

        // ゲームカード一覧
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                GAME_ITEMS.forEachIndexed { index, item ->
                    val isSensorAvailable = isGameAvailableOnDevice(item.type, hasShakeSensor)
                    // 出題できる最後の1つは外させない。押しても選択は変えず、外せない理由をToastで知らせる
                    val canToggle = canToggleGame(enabledGames, item.type, hasShakeSensor)

                    GameItemRow(
                        name = stringResource(item.nameRes),
                        note = stringResource(item.noteRes),
                        isChecked = item.type in enabledGames,
                        isEnabled = isSensorAvailable,
                        isLastRow = index == GAME_ITEMS.size - 1,
                        onClick = {
                            if (canToggle) {
                                viewModel.toggleGame(item.type, hasShakeSensor)
                            } else {
                                // この端末で選べない行は押せないため、ここへ来るのは最後の1つを外そうとしたときだけ
                                Toast.makeText(context, R.string.game_list_last_one_toast, Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * ミニゲーム選択画面の1行分の項目コンポーネント。
 * チェックボックス、ゲーム名、短い補足説明を描画し、タップでトグル操作を呼び出す。
 * チェックボックスは絵で描いているため、行をtoggleableにして、読み上げにチェックの有無を伝える。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameItemRow(
    name: String,
    note: String,
    isChecked: Boolean,
    isEnabled: Boolean,
    isLastRow: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outline
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val subtleTextColor = MaterialTheme.customColors.subtleText

    val textColor = when {
        !isEnabled -> subtleTextColor.copy(alpha = 0.5f)
        isChecked -> onSurfaceColor
        else -> subtleTextColor
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .toggleable(
                value = isChecked,
                enabled = isEnabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Checkbox,
                onValueChange = { onClick() },
            )
            .rowDivider(MaterialTheme.colorScheme.background, visible = !isLastRow)
            .padding(horizontal = 15.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        // チェックボックス
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(
                    color = if (isChecked && isEnabled) primaryColor else Color.Transparent,
                    shape = RoundedCornerShape(6.dp),
                )
                .border(
                    width = if (isChecked && isEnabled) 1.dp else 2.dp,
                    color = if (isChecked && isEnabled) primaryColor else if (isEnabled) outlineColor else outlineColor.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(6.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isChecked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = if (isEnabled) surfaceColor else subtleTextColor.copy(alpha = 0.5f),
                )
            }
        }

        // ゲーム名と補足説明。標準の文字では1行に並べ、補足を右端へ寄せる。
        // 大きい文字で入りきらないときだけ補足を次の行へ送り、名前が潰れないようにする。
        // 名前にweightを付けると、折り返しの判定で最小の幅として扱われ、今までどおり潰れてしまうため付けない
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            // ゲーム名。右の余白は、1行に並んだときの補足との間隔(以前の13dp)を保つため
            Text(
                text = name,
                style = TextStyle(
                    fontSize = 14.5.sp,
                    color = textColor,
                ),
                modifier = Modifier.padding(end = 13.dp),
            )

            // 補足説明
            Text(
                text = note,
                style = TextStyle(
                    fontSize = 13.sp,
                    color = if (isEnabled) subtleTextColor else subtleTextColor.copy(alpha = 0.4f),
                ),
            )
        }
    }
}
