package com.marutyan.termalarm.ui.timer

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.TimerRunState
import com.marutyan.termalarm.domain.TimerState
import com.marutyan.termalarm.domain.isTimerOverdue
import com.marutyan.termalarm.domain.remainingMillis
import com.marutyan.termalarm.domain.timerRemainingFraction
import com.marutyan.termalarm.ui.theme.IbmPlexMono

/**
 * リセットの記号の形。24の座標系で描いた、輪をひと回りして戻る矢印。
 * 設定した長さへ戻すことを表す。線ではなく塗りで描くため、小さくしても潰れない。
 */
private const val TIMER_RESET_PATH =
    "M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 -8,8s3.58,8 8,8c3.73,0 6.84,-2.55 7.73,-6" +
        "h-2.08c-0.82,2.33 -3.04,4 -5.65,4 -3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6c1.66,0 3.14,0.69 4.22,1.78" +
        "L13,11h7V4L17.65,6.35z"

/**
 * 端末の「アニメーションを減らす」または「アニメーションの無効化」が有効になっているかを判定する。
 * 動きに弱い利用者に配慮し、アニメーションの抑制設定を検知するために用いる。
 */
fun isReduceMotionEnabled(context: Context): Boolean {
    return try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f,
        ) == 0f
    } catch (_: Exception) {
        false
    }
}

/**
 * タイマーの円形プログレスの進捗割合(0f..1f)を計算・提供する。
 * 通常時は毎フレームなめらかに減らし、端末の「アニメーションを減らす」設定時は1秒ごとの更新にとどめる。
 * 呼び出し元全体の再構成を防ぐためStateを返し、Canvasの描画処理内でのみ値を読み出す。
 */
@Composable
fun rememberTimerProgress(
    timer: TimerState,
    nowElapsed: Long,
    nowWall: Long,
    reduceMotion: Boolean,
): State<Float> {
    if (timer.totalMillis <= 0L) {
        return rememberUpdatedState(0f)
    }
    if (timer.runState != TimerRunState.RUNNING || reduceMotion) {
        return rememberUpdatedState(timerRemainingFraction(timer, nowElapsed, nowWall))
    }

    val progressState = remember(timer.id, timer.anchorElapsedRealtime, timer.runState) {
        mutableFloatStateOf(timerRemainingFraction(timer, nowElapsed, nowWall))
    }

    LaunchedEffect(timer.id, timer.anchorElapsedRealtime, timer.runState, timer.totalMillis) {
        while (true) {
            var reachedZero = false
            withFrameMillis {
                val currentElapsed = SystemClock.elapsedRealtime()
                val currentWall = System.currentTimeMillis()
                val remaining = remainingMillis(timer, currentElapsed, currentWall)
                progressState.floatValue = timerRemainingFraction(timer, currentElapsed, currentWall)
                if (remaining <= 0L) {
                    reachedZero = true
                }
            }
            if (reachedZero) {
                break
            }
        }
    }

    return progressState
}

/**
 * 一時停止・再開・停止の状態に応じた27dpの印を描画するComposable。
 * 動作中は一時停止(縦2本線)、一時停止中は再開(三角)、完了時は停止(四角)を表示する。
 * 純正時計アプリの実測値27dpに基づく。
 */
@Composable
fun TimerActionIcon(
    runState: TimerRunState,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(TIMER_ACTION_ICON_SIZE)) {
        when (runState) {
            TimerRunState.RUNNING -> {
                // 一時停止の印: 縦2本線
                val strokeWidth = 3.24.dp.toPx()
                val x1 = size.width * (9f / 24f)
                val x2 = size.width * (15f / 24f)
                val y1 = size.height * (5f / 24f)
                val y2 = size.height * (19f / 24f)
                drawLine(
                    color = color,
                    start = Offset(x1, y1),
                    end = Offset(x1, y2),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = color,
                    start = Offset(x2, y1),
                    end = Offset(x2, y2),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
            }
            TimerRunState.PAUSED -> {
                // 再開の印: 右向き三角
                val path = Path().apply {
                    moveTo(size.width * (7f / 24f), size.height * (4f / 24f))
                    lineTo(size.width * (19f / 24f), size.height * (12f / 24f))
                    lineTo(size.width * (7f / 24f), size.height * (20f / 24f))
                    close()
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(
                        width = 2.7.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
            TimerRunState.FINISHED -> {
                // 停止の印: 四角 (■)
                val squareSize = size.width * (12f / 24f)
                val left = (size.width - squareSize) / 2f
                val top = (size.height - squareSize) / 2f
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(squareSize, squareSize),
                    cornerRadius = CornerRadius(2.7.dp.toPx(), 2.7.dp.toPx()),
                )
            }
        }
    }
}

/**
 * リセット操作を表す円形矢印アイコンを描画するComposable。
 * 経過時間を最初の設定時間へ巻き戻す手応えを伝えるために用いる。
 * 純正時計アプリの実測値に基づくリセットボタン内に適した大きさで描画する。
 */
@Composable
fun TimerResetIcon(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val path = remember { PathParser().parsePathString(TIMER_RESET_PATH).toPath() }
    Canvas(modifier = modifier.size(26.dp)) {
        // 24の座標系で描かれた形なので、実際の大きさへ合わせて全体を拡大する
        scale(scale = size.width / 24f, pivot = Offset.Zero) {
            drawPath(path = path, color = color)
        }
    }
}

/**
 * タイマーの設定時間(ミリ秒)を「3分」「8分」「1時間」のような日本語表記に整形する。
 * カード上部の時間ラベル表示に用いる。
 */
@Composable
internal fun formatTimerDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60

    return buildString {
        if (hours > 0) {
            append(stringResource(R.string.timer_duration_hours, hours))
        }
        if (minutes > 0) {
            append(stringResource(R.string.timer_duration_minutes, minutes))
        }
        if (seconds > 0 || (hours == 0L && minutes == 0L)) {
            append(stringResource(R.string.timer_duration_seconds, seconds))
        }
    }
}

/**
 * カードの見せ方を決める状態。大きいカードと小さいカードで同じ判定を使う。
 *
 * 残りが尽きたら、保存された状態が鳴動中へ変わるのを待たずに鳴り終わった見せ方へ移る。
 * 状態が変わるのはサービスが気づいた後で数秒遅れることがあり、その間画面が固まって見えるため。
 */
internal data class TimerCardStatus(
    val isFinished: Boolean, // 0を過ぎている(鳴動中か、鳴動中へ移る直前)
    val isRunning: Boolean, // 動作中で、まだ0になっていない
    val isPaused: Boolean, // 一時停止中(設定した長さへ戻したものも含む)
) {
    // 円の中央を押したときの操作の読み上げ文言。鳴動中は停止、動作中は一時停止、止まっていれば再開
    @get:StringRes
    val centerActionLabelRes: Int
        get() = when {
            isFinished -> R.string.timer_stop
            isRunning -> R.string.timer_pause
            else -> R.string.timer_resume
        }

    // 円の中央を押したときの操作。鳴動中の停止は、設定した長さへ戻して一覧に残す(リセットと同じ)
    fun centerAction(onPause: () -> Unit, onResume: () -> Unit, onReset: () -> Unit): () -> Unit = {
        when {
            isFinished -> onReset()
            isRunning -> onPause()
            else -> onResume()
        }
    }
}

// いまの時刻でのカードの見せ方を求める
internal fun timerCardStatusOf(timer: TimerState, nowElapsed: Long, nowWall: Long): TimerCardStatus {
    val isFinished = isTimerOverdue(timer, nowElapsed, nowWall)
    return TimerCardStatus(
        isFinished = isFinished,
        isRunning = timer.runState == TimerRunState.RUNNING && !isFinished,
        isPaused = timer.runState == TimerRunState.PAUSED && !isFinished,
    )
}

/**
 * 「+1:00」ボタンの文字。大きいカードと小さいカードで、文字の大きさだけが違う。
 * 動いている(動作中か鳴動中)ときは濃く、止まっているときは控えめな色にする。
 */
@Composable
internal fun ExtendButtonLabel(
    status: TimerCardStatus,
    fontSize: TextUnit,
    colorAnimationSpec: AnimationSpec<Color>,
    animationLabel: String,
) {
    val targetColor = if (status.isRunning || status.isFinished) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val color by animateColorAsState(
        targetValue = targetColor,
        animationSpec = colorAnimationSpec,
        label = animationLabel,
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Text(
            text = stringResource(R.string.timer_extend_one_minute_button),
            style = TextStyle(
                fontFamily = IbmPlexMono,
                fontSize = fontSize,
            ),
            color = color,
        )
    }
}

// リセットボタンの丸の中身。リセットの記号を中央に置く。大きさと色はカードごとに違う
@Composable
internal fun ResetButtonIcon(color: Color, iconSize: Dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        TimerResetIcon(color = color, modifier = Modifier.size(iconSize))
    }
}
