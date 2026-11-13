package com.marutyan.termalarm.ui.skipgame

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.GameQuestion
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily
import kotlinx.coroutines.delay

// 順にタップと神経衰弱で、1行に並べるタイルの数
private const val GRID_COLUMNS = 3

// 神経衰弱で、そろわなかった2枚を伏せるまで見せておく時間（ミリ秒）
private const val MISMATCH_REVEAL_MILLIS = 800L

/**
 * 順にタップゲーム（GameQuestion.SequentialTap）の画面Composable。
 * design/RingingChallenge.dc.htmlに基づき、1〜12のタイルを昇順にタップさせるために用いる。
 */
@Composable
internal fun SequentialTapGameContent(
    question: GameQuestion.SequentialTap,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var nextExpected by rememberSaveable(question) { mutableIntStateOf(1) }
    var tappedOrder by rememberSaveable(question) { mutableStateOf(listOf<Int>()) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        // 上部ガイド行: 「1から12を昇順に押す」と進捗「3 / 12」
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.sequential_tap_prompt),
                style = TextStyle(
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
            Text(
                text = "${tappedOrder.size} / ${question.shuffledNumbers.size}",
                style = TextStyle(
                    fontFamily = ibmPlexMonoFontFamily(400),
                    fontSize = 13.sp,
                    fontFeatureSettings = "tnum",
                    color = MaterialTheme.colorScheme.primary,
                ),
            )
        }

        // 3列のタイルグリッド。行の数は出題された数から決まる (design/RingingChallenge.dc.html準拠: 高さ78dp、枠線1dp、角丸3dp)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (rowNumbers in question.shuffledNumbers.chunked(GRID_COLUMNS)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (number in rowNumbers) {
                        val isPressed = number in tappedOrder

                        val bgColor = if (isPressed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background
                        val borderColor = if (isPressed) MaterialTheme.customColors.scalePast else MaterialTheme.colorScheme.outline
                        val textColor = if (isPressed) MaterialTheme.customColors.scalePast else MaterialTheme.colorScheme.onSurface

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 78.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(bgColor)
                                .border(1.dp, borderColor, RoundedCornerShape(3.dp))
                            .clickable(
                                enabled = !isPressed,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(),
                                onClick = {
                                    if (number == nextExpected) {
                                        val updated = tappedOrder + number
                                        tappedOrder = updated
                                        if (updated.size == question.shuffledNumbers.size) {
                                            onSubmit(updated.joinToString(","))
                                        } else {
                                            nextExpected += 1
                                        }
                                    } else {
                                        // 順序を誤ったのでやり直し通知
                                        tappedOrder = emptyList()
                                        nextExpected = 1
                                        onSubmit("wrong")
                                    }
                                },
                            ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = number.toString(),
                                style = TextStyle(
                                    fontFamily = ibmPlexMonoFontFamily(300),
                                    fontSize = 28.sp,
                                    fontFeatureSettings = "tnum",
                                    color = textColor,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 光った順を再現ゲーム（GameQuestion.SequenceRecall）の画面Composable。
 * 出題時に1〜9のセルを順次点灯させ、消灯後に入力順を受け付けてカンマ区切りで回答を提出するために用いる。
 */
@Composable
internal fun SequenceRecallGameContent(
    question: GameQuestion.SequenceRecall,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeLitNumber by remember { mutableStateOf<Int?>(null) }
    // 光ったことを読み上げで伝える言葉。見た目には出さない
    val litStateText = stringResource(R.string.sequence_recall_lit_state)
    var isShowingSequence by remember { mutableStateOf(true) }
    var userTappedOrder by rememberSaveable(question) { mutableStateOf(listOf<Int>()) }

    LaunchedEffect(question) {
        userTappedOrder = emptyList()
        isShowingSequence = true
        delay(600L)
        for (num in question.sequence) {
            activeLitNumber = num
            delay(500L)
            activeLitNumber = null
            delay(250L)
        }
        isShowingSequence = false
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        // 上部ガイド行
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isShowingSequence) {
                    stringResource(R.string.sequence_recall_prompt_wait)
                } else {
                    stringResource(R.string.sequence_recall_prompt_input)
                },
                style = TextStyle(
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
            Text(
                text = "${userTappedOrder.size} / ${question.sequence.size}",
                style = TextStyle(
                    fontFamily = ibmPlexMonoFontFamily(400),
                    fontSize = 13.sp,
                    fontFeatureSettings = "tnum",
                    color = MaterialTheme.colorScheme.primary,
                ),
            )
        }

        // 3×3の1〜9セルグリッド
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (row in 0..2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (col in 0..2) {
                        val num = row * 3 + col + 1
                        val isLit = (activeLitNumber == num)

                        val bgColor = if (isLit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
                        val borderColor = if (isLit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        val textColor = if (isLit) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 68.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bgColor)
                                .border(1.dp, borderColor, RoundedCornerShape(6.dp))
                                // 点灯は色だけで示しているため、読み上げでも光った数字が分かるよう状態の変化を知らせる
                                .semantics {
                                    liveRegion = LiveRegionMode.Polite
                                    if (isLit) stateDescription = litStateText
                                }
                                .clickable(
                                    enabled = !isShowingSequence,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(),
                                    onClick = {
                                        val updated = userTappedOrder + num
                                        userTappedOrder = updated
                                        if (updated.size >= question.sequence.size) {
                                            onSubmit(updated.joinToString(","))
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = num.toString(),
                                style = TextStyle(
                                    fontFamily = ibmPlexMonoFontFamily(300),
                                    fontSize = 26.sp,
                                    fontFeatureSettings = "tnum",
                                    color = textColor,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 神経衰弱ゲーム（GameQuestion.MemoryPairs）の画面Composable。
 * 3列の伏せ札をめくり、絵柄の一致を判定して全ペアそろえた時点で正解を提出するために用いる。
 */
@Composable
internal fun MemoryPairsGameContent(
    question: GameQuestion.MemoryPairs,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var matchedIndices by rememberSaveable(question) { mutableStateOf(setOf<Int>()) }
    var selectedIndices by rememberSaveable(question) { mutableStateOf(listOf<Int>()) }
    // 不一致の2枚を見せている間は、次の札をめくらせない
    val isWaitingMismatch = selectedIndices.size == 2

    // 不一致の2枚は少し見せてから伏せる。開いている札の状態から決めるため、画面の回転などで作り直されても伏せ直しが続く
    LaunchedEffect(selectedIndices) {
        if (selectedIndices.size == 2) {
            delay(MISMATCH_REVEAL_MILLIS)
            selectedIndices = emptyList()
        }
    }

    val glyphs = remember { listOf("\u2605", "\u25CF", "\u25B2", "\u25A0", "\u25C6", "\u2660") } // ★, ●, ▲, ■, ◆, ♠

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 上部ガイド行
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.memory_pairs_prompt),
                style = TextStyle(
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
            Text(
                text = stringResource(R.string.memory_pairs_progress, matchedIndices.size / 2, question.pairCount),
                style = TextStyle(
                    fontFamily = ibmPlexMonoFontFamily(400),
                    fontSize = 13.sp,
                    fontFeatureSettings = "tnum",
                    color = MaterialTheme.colorScheme.primary,
                ),
            )
        }

        // 3列のカードグリッド。行の数は札の枚数から決まる
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (rowIndices in question.cards.indices.chunked(GRID_COLUMNS)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (index in rowIndices) {
                        val cardId = question.cards[index]
                        val isMatched = index in matchedIndices
                        val isSelected = index in selectedIndices

                        val bgColor = when {
                            isMatched -> MaterialTheme.colorScheme.primaryContainer
                            isSelected -> MaterialTheme.colorScheme.surfaceContainer
                            else -> MaterialTheme.colorScheme.background
                        }
                        val borderColor = when {
                            isMatched -> MaterialTheme.customColors.scalePast
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        }
                        val textColor = when {
                            isMatched -> MaterialTheme.customColors.scalePast
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.customColors.subtleText
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 60.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bgColor)
                                .border(1.dp, borderColor, RoundedCornerShape(6.dp))
                                .clickable(
                                    enabled = !isMatched && !isSelected && !isWaitingMismatch,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(),
                                    onClick = {
                                        val newSelected = selectedIndices + index
                                        val firstIdx = newSelected[0]
                                        if (newSelected.size == 2 && question.cards[firstIdx] == question.cards[index]) {
                                            // 一致した2枚は表のまま残す
                                            val newMatched = matchedIndices + firstIdx + index
                                            matchedIndices = newMatched
                                            selectedIndices = emptyList()
                                            if (newMatched.size == question.cards.size) {
                                                onSubmit(question.correctAnswer)
                                            }
                                        } else {
                                            // 1枚目、または不一致の2枚目。不一致なら上のLaunchedEffectが伏せ直す
                                            selectedIndices = newSelected
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (isMatched || isSelected) glyphs.getOrElse(cardId) { "?" } else "?",
                                style = TextStyle(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = textColor,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 色と文字ゲーム（GameQuestion.ColorWord）の画面Composable。
 * 意味と文字色が異なる単語を提示し、文字の色を選択肢から正しく選ばせるために用いる。
 */
@Composable
internal fun ColorWordGameContent(
    question: GameQuestion.ColorWord,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        GameKindBadge(title = stringResource(R.string.game_kind_color_word))

        Text(
            text = stringResource(R.string.color_word_prompt),
            style = TextStyle(
                fontSize = 13.sp,
                color = MaterialTheme.customColors.subtleText,
            ),
        )

        // 文字の意味と表示色が異なる語を大きく表示
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                .padding(vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = question.word,
                style = TextStyle(
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Bold,
                    // 色は出題データが持っている。画面側で名前から引き直さない
                    color = Color(question.displayColor.rgb),
                ),
            )
        }

        // 選択肢（2列グリッドで並べる）
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val chunkedChoices = question.choices.chunked(2)
            for (pair in chunkedChoices) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (choice in pair) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(),
                                    onClick = { onSubmit(choice) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = choice,
                                style = TextStyle(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

