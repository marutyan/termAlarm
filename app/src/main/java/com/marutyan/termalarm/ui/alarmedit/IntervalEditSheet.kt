package com.marutyan.termalarm.ui.alarmedit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.calculateOccurrenceOffsets
import com.marutyan.termalarm.domain.occurrenceCount
import com.marutyan.termalarm.ui.common.clockTimePattern
import com.marutyan.termalarm.ui.common.formatClockMinutes
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily

/**
 * 鳴動時刻のオフセットリストから1行に収まるプレビュー文字列を生成する内部関数。
 * 鳴動回数が多い場合は途中を「…」で省略し、ポップアップ内でスクロールせずに1行で視認できるようにフォーマットする。
 */
internal fun formatOccurrenceTimesPreview(times: List<String>): String {
    if (times.isEmpty()) return ""
    if (times.size <= 5) return times.joinToString(", ")
    return "${times.take(4).joinToString(", ")} \u2026 ${times.last()}"
}

/**
 * 間隔設定（等間隔・加速）を行うポップアップComposable。
 * ミッション選択ダイアログと同様のポップアップ形式で画面中央に表示し、
 * よく使う分数のチップ選択や加速設定時の開始・終了間隔、鳴動時刻プレビューおよび決定・キャンセル操作を提供する。
 */
@Composable
fun IntervalEditDialog(
    startMinutes: Int,
    endMinutes: Int,
    initialIsVariable: Boolean,
    initialStartInterval: Int,
    initialEndInterval: Int,
    onDismiss: () -> Unit,
    onConfirm: (Boolean, Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isVariable by rememberSaveable { mutableStateOf(initialIsVariable) }
    var startInterval by rememberSaveable { mutableIntStateOf(initialStartInterval) }
    var endInterval by rememberSaveable { mutableIntStateOf(initialEndInterval) }
    // 加速設定時に「開始」を編集中か「終了」を編集中か（true: 開始, false: 終了）
    var editingStartSide by rememberSaveable { mutableStateOf(true) }
    var showCustomIntervalDialog by rememberSaveable { mutableStateOf(false) }

    // 編集画面の保存と同じ変換でプレビューを作る。等間隔のときに終了側の間隔を無視する規則を1か所にするため
    val previewSchedule = remember(startMinutes, endMinutes, isVariable, startInterval, endInterval) {
        AlarmEditUiState(
            startMinutes = startMinutes,
            endMinutes = endMinutes,
            isVariableInterval = isVariable,
            startIntervalMinutes = startInterval,
            endIntervalMinutes = endInterval,
        ).toSchedule(existingSkippedSessionStart = null)
    }
    val count = remember(previewSchedule) { occurrenceCount(previewSchedule) }
    // 1回しか鳴らない組み合わせは保存できないため、ここで「決定」を押せなくする
    val isTooLarge = remember(previewSchedule) { isIntervalTooLarge(previewSchedule) }
    val timePattern = remember { clockTimePattern(false) }
    val timesString = remember(previewSchedule, timePattern) {
        val offsets = calculateOccurrenceOffsets(previewSchedule)
        val formatted = offsets.map { offset -> formatClockMinutes((startMinutes + offset) % 1440, timePattern) }
        formatOccurrenceTimesPreview(formatted)
    }

    // チップや「他」で選んだ値を、いま編集している側へ当てはめる。等間隔なら開始と終了の両方に入れる
    val applyInterval: (Int) -> Unit = { minutes ->
        if (!isVariable) {
            startInterval = minutes
            endInterval = minutes
        } else if (editingStartSide) {
            startInterval = minutes
        } else {
            endInterval = minutes
        }
    }
    val currentEditingValue = if (!isVariable || editingStartSide) startInterval else endInterval

    Dialog(
        onDismissRequest = onDismiss,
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
                    modifier = Modifier.padding(top = 20.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 見出し（アイコン + 「間隔」）
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 22.dp),
                    ) {
                        Icon(
                            imageVector = TermIntervalBarsIcon,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.customColors.subtleText,
                        )
                        Text(
                            text = stringResource(R.string.term_edit_interval_label),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    // 中身。大きい文字で高さが足りないときはこの部分だけを送れるようにし、下のボタン行の高さを残す。
                    // weightが無いと中身が高さを使い切り、ボタンが押せなくなる
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // 「等間隔」と「加速」の選択ボタン（高さ44dp）
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp),
                        ) {
                            IntervalModeButton(
                                text = stringResource(R.string.term_edit_interval_constant),
                                selected = !isVariable,
                                onClick = { isVariable = false },
                            )
                            IntervalModeButton(
                                text = stringResource(R.string.term_edit_interval_accelerate),
                                selected = isVariable,
                                onClick = { isVariable = true },
                            )
                        }

                        // 分数設定カード
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (isVariable) {
                                    // 加速時の開始・終了の分数指定ボックス
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Bottom,
                                    ) {
                                        IntervalSideBox(
                                            label = stringResource(R.string.term_edit_interval_start),
                                            minutes = startInterval,
                                            selected = editingStartSide,
                                            onClick = { editingStartSide = true },
                                            horizontalAlignment = Alignment.Start,
                                        )

                                        // 矢印アイコン
                                        Box(
                                            modifier = Modifier.padding(bottom = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = TermArrowRightIcon,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }

                                        IntervalSideBox(
                                            label = stringResource(R.string.term_edit_interval_end),
                                            minutes = endInterval,
                                            selected = !editingStartSide,
                                            onClick = { editingStartSide = false },
                                            horizontalAlignment = Alignment.End,
                                        )
                                    }
                                }

                                // 分数のボタン（1・3・5 ／ 10・15・他）。幅によらず3列2行で、幅を等分する。
                                // nullは「他」の位置を表す
                                Column(verticalArrangement = Arrangement.spacedBy(INTERVAL_CHIP_GAP)) {
                                    (INTERVAL_PRESETS_MINUTES + null).chunked(INTERVAL_CHIP_COLUMNS).forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(INTERVAL_CHIP_GAP),
                                        ) {
                                            rowItems.forEach { preset ->
                                                if (preset != null) {
                                                    IntervalChip(
                                                        text = preset.toString(),
                                                        selected = currentEditingValue == preset,
                                                        // 既定値のチップは選ぶと主役の色で塗りつぶす
                                                        selectedColor = MaterialTheme.colorScheme.primary,
                                                        selectedTextColor = MaterialTheme.colorScheme.onPrimary,
                                                        onClick = { applyInterval(preset) },
                                                    )
                                                } else {
                                                    // 「他」チップ。既定値以外の間隔のとき選ばれている見た目にする
                                                    IntervalChip(
                                                        text = stringResource(R.string.term_edit_interval_other),
                                                        selected = currentEditingValue !in INTERVAL_PRESETS_MINUTES,
                                                        selectedColor = MaterialTheme.colorScheme.primaryContainer,
                                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                                        onClick = { showCustomIntervalDialog = true },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 実際に鳴る時刻と回数のプレビュー（1行で収める）
                        Column(
                            modifier = Modifier.padding(horizontal = 22.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = timesString,
                                fontSize = 13.sp,
                                fontFamily = ibmPlexMonoFontFamily(400),
                                lineHeight = 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = if (isVariable) {
                                    stringResource(R.string.term_edit_interval_accelerate_note, count)
                                } else {
                                    stringResource(R.string.term_edit_interval_constant_note, count)
                                },
                                fontSize = 13.sp,
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (isTooLarge) {
                                Text(
                                    text = stringResource(R.string.term_edit_error_interval_too_large),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    // ボタン行（キャンセル・決定）
                    CancelDecideButtons(
                        onCancel = onDismiss,
                        onDecide = { onConfirm(isVariable, startInterval, endInterval) },
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 2.dp),
                        decideEnabled = !isTooLarge,
                    )
                }
            }
        }
    }

    // 任意の分数を入力するダイアログ
    if (showCustomIntervalDialog) {
        CustomIntervalDialog(
            initialMinutes = currentEditingValue,
            onDismiss = { showCustomIntervalDialog = false },
            onConfirm = { minutes ->
                applyInterval(minutes)
                showCustomIntervalDialog = false
            },
        )
    }
}

/** 「等間隔」「加速」の切り替えボタン。2つを横に均等に並べる。 */
@Composable
private fun RowScope.IntervalModeButton(text: String, selected: Boolean, onClick: () -> Unit) {
    SelectableChip(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        selectedColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedColor = MaterialTheme.colorScheme.surfaceContainer,
        unselectedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 44.dp),
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 加速のときの開始側・終了側の間隔。押すとその側をチップで変えられるようにする。 */
@Composable
private fun IntervalSideBox(
    label: String,
    minutes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    horizontalAlignment: Alignment.Horizontal,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = horizontalAlignment,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontFamily = ibmPlexMonoFontFamily(400),
            letterSpacing = 0.14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SelectableChip(
            selected = selected,
            onClick = onClick,
            shape = RoundedCornerShape(8.dp),
            selectedColor = MaterialTheme.colorScheme.primaryContainer,
            unselectedColor = Color.Transparent,
            unselectedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, top = 4.dp, end = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "$minutes",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Light,
                    fontFamily = ibmPlexMonoFontFamily(300),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.unit_minutes),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 間隔のチップを並べる列の数。1・3・5 ／ 10・15・他 の2行にする。 */
private const val INTERVAL_CHIP_COLUMNS = 3

/** 間隔のチップどうしの縦横の隙間。枠のある押せるもの同士の間隔12dp以上（docs/SPEC.md）を保つ。 */
private val INTERVAL_CHIP_GAP = 12.dp

/** 間隔のチップの最小の高さ。押せる範囲44dp以上を保ち、文字が大きいときは伸ばす。 */
private val INTERVAL_CHIP_HEIGHT = 44.dp

/** 間隔のチップ。幅は行の中で等分する。既定値のチップと「他」で、選ばれたときの塗り方だけが違う。 */
@Composable
private fun RowScope.IntervalChip(
    text: String,
    selected: Boolean,
    selectedColor: Color,
    selectedTextColor: Color,
    onClick: () -> Unit,
) {
    SelectableChip(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        selectedColor = selectedColor,
        unselectedColor = Color.Transparent,
        unselectedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier
            .weight(1f)
            .heightIn(min = INTERVAL_CHIP_HEIGHT),
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontFamily = ibmPlexMonoFontFamily(400),
            color = if (selected) selectedTextColor else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 「他」から任意の分数を入れるダイアログ。
 * 1〜120分の範囲外や空欄ではOKを押せなくし、範囲を案内する。黙って別の値へ置き換えないため。
 */
@Composable
private fun CustomIntervalDialog(
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var customInput by rememberSaveable { mutableStateOf(initialMinutes.toString()) }
    val parsed = parseCustomIntervalMinutes(customInput)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.term_edit_custom_interval_title)) },
        text = {
            OutlinedTextField(
                value = customInput,
                onValueChange = { customInput = it.filter { ch -> ch.isDigit() } },
                singleLine = true,
                isError = parsed == null,
                supportingText = if (parsed == null) {
                    { Text(stringResource(R.string.term_edit_custom_interval_range, CUSTOM_INTERVAL_MIN, CUSTOM_INTERVAL_MAX)) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                suffix = { Text(stringResource(R.string.unit_minutes)) },
            )
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null,
                onClick = { parsed?.let(onConfirm) },
            ) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
