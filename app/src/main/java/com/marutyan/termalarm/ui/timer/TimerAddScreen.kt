package com.marutyan.termalarm.ui.timer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.ui.common.TOP_BAR_CONTENT_GAP
import com.marutyan.termalarm.ui.common.TermAlarmTopBar
import com.marutyan.termalarm.R
import com.marutyan.termalarm.ui.theme.IbmPlexMono
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.pressScaleEffect

/** 入力画面の中身の最大幅。広い画面で数字キーが左右へ離れすぎないように抑える。 */
private val CONTENT_MAX_WIDTH = 400.dp

/** 入力画面の左右の余白。他の画面の左右の余白と揃える。 */
private val CONTENT_HORIZONTAL_PADDING = 20.dp

/** すぐ選べる長さのボタンの高さ。 */
private val QUICK_PRESET_BUTTON_HEIGHT = 56.dp

/** すぐ選べる長さのボタンどうしの間隔。 */
private val QUICK_PRESET_SPACING = 8.dp

/** 開始ボタンの最小の高さ。幅360dp・高さ800dpの画面でも数字キーの最後の行まで収めるために抑える。 */
private val START_BUTTON_MIN_HEIGHT = 64.dp

/** 数字キーの各行の最小の高さ。押せる範囲44dp以上を保ちつつ、画面に収まるよう抑える。 */
private val KEYPAD_ROW_MIN_HEIGHT = 56.dp

/** 大きな数字の最大の文字サイズ。狭い画面や文字の拡大では、入りきるまで小さくする。 */
private val DIGITS_MAX_FONT_SIZE = 84.sp

/** 閉じる操作の行の高さ。押せる範囲44dpを保つ。 */
private val CLOSE_ROW_HEIGHT = 44.dp

/**
 * タイマー新規追加画面。中央揃えの列に、大きな数字表示、すぐ選べる長さのボタン、幅広の開始ボタン、
 * 地のないテンキーを上から順に配置する。タイマーが1件以上あるときだけ、上の帯の下に閉じる操作の行を置く。
 *
 * @param onStart 設定した時分秒でタイマーを開始するコールバック。
 * @param onClose 入力を中断して前画面へ戻るコールバック。nullの場合は戻る操作を提供しない。
 */
@Composable
fun TimerAddScreen(
    onStart: (hours: Int, minutes: Int, seconds: Int) -> Unit,
    onClose: (() -> Unit)?,
    onOpenSettings: () -> Unit = {},
    onOpenPrivacyPolicy: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (onClose != null) BackHandler(onBack = onClose)

    // 入力された数字列（最大6桁）。電子レンジと同様に右から順に詰まる。
    var inputDigits by rememberSaveable { mutableStateOf("") }

    // 6桁にゼロパディングして時・分・秒を右から2桁ずつ解釈する。
    val padded = inputDigits.padStart(TIMER_INPUT_MAX_DIGITS, '0')
    val hours = padded.substring(0, 2).toInt()
    val minutes = padded.substring(2, 4).toInt()
    val seconds = padded.substring(4, 6).toInt()

    val isStartEnabled = inputDigits.isNotEmpty() && (hours > 0 || minutes > 0 || seconds > 0)

    Column(modifier = modifier.fillMaxSize()) {
        // 他の画面と同じ帯。ここだけ無いと、タイマーが0件のときアプリ名が消えてしまう
        TermAlarmTopBar(
            onOpenSettings = onOpenSettings,
            onOpenPrivacyPolicy = onOpenPrivacyPolicy,
            onOpenAbout = onOpenAbout,
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = CONTENT_MAX_WIDTH)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (onClose != null) {
                    // 一覧へ戻る出口。戻る操作を知らない人にも見える位置へ置く。
                    // 大きな数字は字面の上に余白を持つため、間に隙間は足さない
                    TimerAddCloseRow(onClose = onClose)
                } else {
                    Spacer(modifier = Modifier.height(TOP_BAR_CONTENT_GAP))
                }

                Column(
                    modifier = Modifier.padding(horizontal = CONTENT_HORIZONTAL_PADDING),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 1. 大きな数字の行
                    TimerBigDigitsRow(
                        padded = padded,
                        inputLength = inputDigits.length,
                        hours = hours,
                        minutes = minutes,
                        seconds = seconds,
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // 単位ラベルの行（時間、分、秒、16sp、薄い色）
                    TimerUnitLabelsRow()

                    Spacer(modifier = Modifier.height(16.dp))

                    // 2. すぐ選べる長さのボタン（1分、5分、10分、15分）
                    TimerQuickPresetsRow(
                        onSelectMinutes = { presetMinutes ->
                            onStart(0, presetMinutes, 0)
                        },
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // 3. 開始のボタン（中身幅いっぱい、角は高さの半分で丸める）
                    TimerStartButton(
                        isStartEnabled = isStartEnabled,
                        onClick = { onStart(hours, minutes, seconds) },
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // 4. 数字キー（地のない数字だけの並び）
                    // 押したときの入力の変え方はTimerKeypadInput.ktにまとめてある
                    TimerKeypad(
                        onDigit = { digit -> inputDigits = appendTimerDigit(inputDigits, digit) },
                        onZero = { inputDigits = appendTimerZero(inputDigits) },
                        onDoubleZero = { inputDigits = appendTimerDoubleZero(inputDigits) },
                        onBackspace = { inputDigits = deleteLastTimerDigit(inputDigits) },
                        onClearAll = { inputDigits = "" },
                    )
                }
            }
        }
    }
}

/**
 * 追加画面の左上に置く閉じる操作の行。押すと戻る操作と同じく一覧へ戻る。
 * タイマーが1件以上あるときだけ出す。0件のときは戻る先の一覧が無いため。
 */
@Composable
private fun TimerAddCloseRow(onClose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CLOSE_ROW_HEIGHT)
            // 閉じるアイコンの見た目の左端を、下の中身の左端(20dp)へ揃える
            .padding(start = 10.dp, end = CONTENT_HORIZONTAL_PADDING),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(CLOSE_ROW_HEIGHT)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(),
                    role = Role.Button,
                    onClick = onClose,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.close),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.customColors.subtleText,
            )
        }
        Text(
            text = stringResource(R.string.timer_add),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 大きな数字の行。3つの等しい幅の列に時・分・秒を中央揃えで配置する。
 * 入力された桁は通常色、未入力の桁は薄い色で描画する。
 */
@Composable
private fun TimerBigDigitsRow(
    padded: String,
    inputLength: Int,
    hours: Int,
    minutes: Int,
    seconds: Int,
) {
    val description = stringResource(R.string.timer_time_description, hours, minutes, seconds)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = description
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 時間の2桁
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            DigitsPair(
                digit1 = padded[0],
                isDigit1Entered = 0 >= (6 - inputLength),
                digit2 = padded[1],
                isDigit2Entered = 1 >= (6 - inputLength),
            )
        }
        // 分の2桁
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            DigitsPair(
                digit1 = padded[2],
                isDigit1Entered = 2 >= (6 - inputLength),
                digit2 = padded[3],
                isDigit2Entered = 3 >= (6 - inputLength),
            )
        }
        // 秒の2桁
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            DigitsPair(
                digit1 = padded[4],
                isDigit1Entered = 4 >= (6 - inputLength),
                digit2 = padded[5],
                isDigit2Entered = 5 >= (6 - inputLength),
            )
        }
    }
}

/**
 * 各単位（時・分・秒）の2桁を描画するComposable。
 * [DIGITS_MAX_FONT_SIZE]を上限とし、狭い画面や文字拡大でも収まるよう40spまで自動縮小する。
 * 細め（W300）、等幅数字(tabular nums)を適用する。
 */
@Composable
private fun DigitsPair(
    digit1: Char,
    isDigit1Entered: Boolean,
    digit2: Char,
    isDigit2Entered: Boolean,
) {
    val activeColor = MaterialTheme.colorScheme.onSurface
    val inactiveColor = MaterialTheme.colorScheme.outline
    val annotatedDigits = remember(digit1, isDigit1Entered, digit2, isDigit2Entered, activeColor, inactiveColor) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = if (isDigit1Entered) activeColor else inactiveColor)) {
                append(digit1)
            }
            withStyle(SpanStyle(color = if (isDigit2Entered) activeColor else inactiveColor)) {
                append(digit2)
            }
        }
    }
    val textStyle = TextStyle(
        fontFamily = IbmPlexMono,
        fontWeight = FontWeight.W300,
        fontSize = DIGITS_MAX_FONT_SIZE,
        fontFeatureSettings = "tnum",
    )

    Text(
        text = annotatedDigits,
        style = textStyle,
        autoSize = TextAutoSize.StepBased(
            minFontSize = 40.sp,
            maxFontSize = DIGITS_MAX_FONT_SIZE,
            stepSize = 1.sp,
        ),
        maxLines = 1,
        softWrap = false,
    )
}

/**
 * 数字の下に配置する単位ラベル行。「時間」「分」「秒」を3つの等しい幅の列の中央に置く。
 * 文字サイズは16spとする。
 */
@Composable
private fun TimerUnitLabelsRow() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.timer_unit_hours),
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.timer_unit_minutes),
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.timer_unit_seconds),
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/**
 * すぐ選べる長さのボタン行（1分、5分、10分、15分）。
 * タップするとその長さのタイマーが即座に開始される。4つを等しい幅で並べ、角は高さの半分で丸める。
 */
@Composable
private fun TimerQuickPresetsRow(
    onSelectMinutes: (Int) -> Unit,
) {
    val presets = listOf(
        1 to stringResource(R.string.timer_quick_1m),
        5 to stringResource(R.string.timer_quick_5m),
        10 to stringResource(R.string.timer_quick_10m),
        15 to stringResource(R.string.timer_quick_15m),
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(QUICK_PRESET_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((minutes, label) in presets) {
            val interactionSource = remember { MutableInteractionSource() }
            Surface(
                onClick = { onSelectMinutes(minutes) },
                shape = RoundedCornerShape(percent = 50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                interactionSource = interactionSource,
                modifier = Modifier
                    .weight(1f)
                    .height(QUICK_PRESET_BUTTON_HEIGHT)
                    .pressScaleEffect(interactionSource),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text(
                        text = label,
                        style = TextStyle(
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * 開始ボタン。コンテンツ幅いっぱいの横長ボタンで、数字が未入力のときは無効状態となる。
 * 角は高さの半分で丸める。
 */
@Composable
private fun TimerStartButton(
    isStartEnabled: Boolean,
    onClick: () -> Unit,
) {
    val startInteractionSource = remember { MutableInteractionSource() }
    val containerColor = if (isStartEnabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isStartEnabled) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val startLabel = stringResource(R.string.timer_start)
    Surface(
        onClick = onClick,
        enabled = isStartEnabled,
        shape = RoundedCornerShape(percent = 50),
        color = containerColor,
        contentColor = contentColor,
        interactionSource = startInteractionSource,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = START_BUTTON_MIN_HEIGHT)
            .pressScaleEffect(startInteractionSource)
            .semantics { contentDescription = startLabel },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize(),
        ) {
            Text(
                text = stringResource(R.string.timer_start),
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

/**
 * 地のない数字だけの並びによるテンキー。
 * 4行3列で各列は1/6、1/2、5/6の位置に中央揃えされ、押下時のみ円形リップルが表示される。
 */
@Composable
private fun TimerKeypad(
    onDigit: (Char) -> Unit,
    onZero: () -> Unit,
    onDoubleZero: () -> Unit,
    onBackspace: () -> Unit,
    onClearAll: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1行目: 1 2 3
        KeypadRow {
            KeypadNumberKey(text = stringResource(R.string.timer_key_1), onClick = { onDigit('1') })
            KeypadNumberKey(text = stringResource(R.string.timer_key_2), onClick = { onDigit('2') })
            KeypadNumberKey(text = stringResource(R.string.timer_key_3), onClick = { onDigit('3') })
        }
        // 2行目: 4 5 6
        KeypadRow {
            KeypadNumberKey(text = stringResource(R.string.timer_key_4), onClick = { onDigit('4') })
            KeypadNumberKey(text = stringResource(R.string.timer_key_5), onClick = { onDigit('5') })
            KeypadNumberKey(text = stringResource(R.string.timer_key_6), onClick = { onDigit('6') })
        }
        // 3行目: 7 8 9
        KeypadRow {
            KeypadNumberKey(text = stringResource(R.string.timer_key_7), onClick = { onDigit('7') })
            KeypadNumberKey(text = stringResource(R.string.timer_key_8), onClick = { onDigit('8') })
            KeypadNumberKey(text = stringResource(R.string.timer_key_9), onClick = { onDigit('9') })
        }
        // 4行目: 00 0 ⌫
        KeypadRow {
            KeypadNumberKey(text = stringResource(R.string.timer_key_00), onClick = onDoubleZero)
            KeypadNumberKey(text = stringResource(R.string.timer_key_0), onClick = onZero)
            KeypadNumberKey(
                text = stringResource(R.string.timer_key_backspace),
                contentDescription = stringResource(R.string.timer_backspace),
                onClick = onBackspace,
                onLongClick = onClearAll,
            )
        }
    }
}

/**
 * テンキーの1行分のコンテナ。行の最小高さ[KEYPAD_ROW_MIN_HEIGHT]を確保する。
 */
@Composable
private fun KeypadRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = KEYPAD_ROW_MIN_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * テンキーの1つのキー。
 * 背景を描画せず数字のみを配置し、タップ時のみ円形リップル効果を表示する。
 * 文字サイズは34spとする。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.KeypadNumberKey(
    text: String,
    onClick: () -> Unit,
    contentDescription: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = KEYPAD_ROW_MIN_HEIGHT)
            .combinedClickable(
                interactionSource = interactionSource,
                // 波紋が上下の行のキーへはみ出さないよう、行の高さの半分に収める
                indication = ripple(bounded = false, radius = KEYPAD_ROW_MIN_HEIGHT / 2),
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontSize = 34.sp,
                color = MaterialTheme.colorScheme.onSurface,
            ),
        )
    }
}
