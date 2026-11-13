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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.ArithmeticOperator
import com.marutyan.termalarm.domain.GameQuestion
import com.marutyan.termalarm.domain.ShapeKind
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily

/**
 * ゲームの種類名を示すバッジラベル。
 * 画面中央の出題領域の上部に配置し、ユーザーにゲームの種別を明示するために用いる。
 */
@Composable
internal fun GameKindBadge(
    title: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = title,
            style = TextStyle(
                fontFamily = ibmPlexMonoFontFamily(400),
                fontSize = 13.sp,
                letterSpacing = 0.08.em,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )
    }
}

/**
 * テンキー入力中の数値を表示する枠線コンポーネント。
 * 計算や図形数えゲームで入力された回答を大きく明瞭に表示するために用いる。
 */
@Composable
internal fun AnswerDisplay(
    answer: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = answer.ifEmpty { "_" },
            style = TextStyle(
                fontFamily = ibmPlexMonoFontFamily(300),
                fontSize = 24.sp,
                fontFeatureSettings = "tnum",
                color = if (answer.isEmpty()) MaterialTheme.customColors.subtleText else MaterialTheme.colorScheme.onSurface,
            ),
        )
    }
}

// テンキーの1文字消すキーと確定キーに表示する記号
private const val KEY_BACKSPACE = "\u232B"
private const val KEY_CONFIRM = "\u2713"

/**
 * 0〜9、バックスペース、確定キーを配置したテンキーComposable。
 * 押しやすい44dp以上の領域を確保し、数値回答の入力を提供するために用いる。
 */
@Composable
internal fun NumericKeypad(
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onConfirmKey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keys = remember { listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", KEY_BACKSPACE, "0", KEY_CONFIRM) }
    // 記号だけのキーは読み上げで意味が伝わらないため、言葉の説明を付ける
    val backspaceDescription = stringResource(R.string.game_keypad_backspace)
    val confirmDescription = stringResource(R.string.decide)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (rowIndex in 0..3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (colIndex in 0..2) {
                    val key = keys[rowIndex * 3 + colIndex]
                    val keyDescription = when (key) {
                        KEY_BACKSPACE -> backspaceDescription
                        KEY_CONFIRM -> confirmDescription
                        else -> null
                    }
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
                                onClick = {
                                    when (key) {
                                        KEY_BACKSPACE -> onBackspace()
                                        KEY_CONFIRM -> onConfirmKey()
                                        else -> onDigit(key)
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = key,
                            style = TextStyle(
                                fontFamily = ibmPlexMonoFontFamily(300),
                                fontSize = 20.sp,
                                fontFeatureSettings = "tnum",
                                color = if (key == KEY_CONFIRM) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = if (keyDescription != null) {
                                Modifier.semantics { contentDescription = keyDescription }
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 計算ゲーム（GameQuestion.Arithmetic）の出題と入力を行うComposable。
 * 四則演算の式を大きく提示し、テンキーで答えを入力させるために用いる。
 */
@Composable
internal fun ArithmeticGameContent(
    question: GameQuestion.Arithmetic,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var answer by rememberSaveable(question) { mutableStateOf("") }
    val operatorSymbol = arithmeticSymbol(question.operator)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        GameKindBadge(title = stringResource(R.string.game_kind_arithmetic))

        // 式の表示（IBM Plex Mono 36sp）
        Text(
            text = "${question.left} $operatorSymbol ${question.right}",
            style = TextStyle(
                fontFamily = ibmPlexMonoFontFamily(300),
                fontSize = 36.sp,
                fontFeatureSettings = "tnum",
                letterSpacing = (-0.02).em,
                color = MaterialTheme.colorScheme.onSurface,
            ),
        )

        AnswerDisplay(answer = answer)

        NumericKeypad(
            onDigit = { digit -> if (answer.length < 6) answer += digit },
            onBackspace = { if (answer.isNotEmpty()) answer = answer.dropLast(1) },
            onConfirmKey = { if (answer.isNotEmpty()) onSubmit(answer) },
        )
    }
}

/**
 * 図形を数えるゲーム（GameQuestion.CountShapes）の出題と入力を行うComposable。
 * グリッドに並んだ混在図形から指定された種類の個数をテンキーで入力させるために用いる。
 */
@Composable
internal fun CountShapesGameContent(
    question: GameQuestion.CountShapes,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var answer by rememberSaveable(question) { mutableStateOf("") }
    val targetGlyph = shapeGlyphLabel(question.target)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GameKindBadge(title = stringResource(R.string.game_kind_count_shapes))

        Text(
            text = stringResource(R.string.count_shapes_prompt, targetGlyph),
            style = TextStyle(
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface,
            ),
        )

        // 出題された図形を4列のグリッドで配置する。行の数は図形の数から決まる
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (rowShapes in question.shapes.chunked(COUNT_SHAPES_COLUMNS)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (shape in rowShapes) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = shapeGlyphLabel(shape),
                                style = TextStyle(
                                    fontSize = 18.sp,
                                    color = if (shape == question.target) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                ),
                            )
                        }
                    }
                }
            }
        }

        AnswerDisplay(answer = answer)

        NumericKeypad(
            onDigit = { digit -> if (answer.length < 4) answer += digit },
            onBackspace = { if (answer.isNotEmpty()) answer = answer.dropLast(1) },
            onConfirmKey = { if (answer.isNotEmpty()) onSubmit(answer) },
        )
    }
}

/**
 * 書き写しゲーム（GameQuestion.Transcribe）の出題と入力を行うComposable。
 * 画面に提示された英数字8文字をテキスト入力欄へ正確に入力させるために用いる。
 */
@Composable
internal fun TranscribeGameContent(
    question: GameQuestion.Transcribe,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    TextEntryGameContent(
        kindTitle = stringResource(R.string.game_kind_transcribe),
        prompt = stringResource(R.string.transcribe_prompt),
        shownText = question.text,
        isMirrored = false,
        onSubmit = onSubmit,
        modifier = modifier,
    )
}

/**
 * 鏡文字ゲーム（GameQuestion.MirrorText）の出題と入力を行うComposable。
 * 描画時に水平方向（scaleX = -1f）へ反転させた英数字を読み取って入力させるために用いる。
 */
@Composable
internal fun MirrorTextGameContent(
    question: GameQuestion.MirrorText,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    TextEntryGameContent(
        kindTitle = stringResource(R.string.game_kind_mirror_text),
        prompt = stringResource(R.string.mirror_text_prompt),
        shownText = question.text,
        isMirrored = true,
        onSubmit = onSubmit,
        modifier = modifier,
    )
}

/**
 * 英数字を見せて入力させるゲームの共通画面。書き写しと鏡文字は、見せ方（反転するか）と文言だけが違う。
 *
 * 日本語入力のまま全角で打たれると不正解になるため、英数字のキーボードを求め、大文字と自動修正なしを指定する。
 * それでも全角で入った場合に備え、判定側でも半角へそろえている。
 */
@Composable
private fun TextEntryGameContent(
    kindTitle: String,
    prompt: String,
    shownText: String,
    isMirrored: Boolean,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var answer by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        GameKindBadge(title = kindTitle)

        Text(
            text = prompt,
            style = TextStyle(
                fontSize = 13.sp,
                color = MaterialTheme.customColors.subtleText,
            ),
        )

        // 提示文字列（大きく表示）。鏡文字では水平方向に反転描画（scaleX = -1f）する。
        // 大きい文字の設定で幅が足りないときだけ縮めて1行に収める
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                .padding(vertical = 18.dp, horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = shownText,
                modifier = if (isMirrored) Modifier.graphicsLayer(scaleX = -1f) else Modifier,
                style = TextStyle(
                    fontFamily = ibmPlexMonoFontFamily(400),
                    fontSize = 28.sp,
                    letterSpacing = 0.12.em,
                    fontFeatureSettings = "tnum",
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 16.sp,
                    maxFontSize = 28.sp,
                    stepSize = 1.sp,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }

        OutlinedTextField(
            value = answer,
            onValueChange = { answer = it.uppercase() },
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = ibmPlexMonoFontFamily(400),
                fontSize = 20.sp,
                letterSpacing = 0.08.em,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { if (answer.isNotEmpty()) onSubmit(answer) }),
            modifier = Modifier.fillMaxWidth(),
        )

        // 決定ボタン
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (answer.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
                .clickable(
                    enabled = answer.isNotEmpty(),
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(),
                    onClick = { onSubmit(answer) },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.decide),
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (answer.isNotEmpty()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.customColors.subtleText,
                ),
            )
        }
    }
}

// 図形を数えるゲームで、1行に並べる図形の数
private const val COUNT_SHAPES_COLUMNS = 4

/**
 * 演算の種類を、式に出す記号へ変える。引き算は数字の幅に合うダッシュ（–）を使う。
 */
private fun arithmeticSymbol(operator: ArithmeticOperator): String = when (operator) {
    ArithmeticOperator.PLUS -> "+"
    ArithmeticOperator.MINUS -> "\u2013" // –
    ArithmeticOperator.TIMES -> "\u00D7" // ×
    ArithmeticOperator.DIVIDE -> "\u00F7" // ÷
}

/**
 * ShapeKindに対応するUnicode記号文字列を返すヘルパー関数。
 * 画面上で図形を簡潔かつ確実に視覚化するために用いる。
 */
private fun shapeGlyphLabel(kind: ShapeKind): String = when (kind) {
    ShapeKind.CIRCLE -> "\u25CF" // ●
    ShapeKind.SQUARE -> "\u25A0" // ■
    ShapeKind.TRIANGLE -> "\u25B2" // ▲
    ShapeKind.STAR -> "\u2605" // ★
}
