package com.marutyan.termalarm.ui.skipgame

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R
import com.marutyan.termalarm.domain.GameQuestion
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily
import kotlin.math.sqrt

// 振る動作を検出するための合成加速度しきい値（G単位）
private const val SHAKE_THRESHOLD_G = 2.2f

// 振る動作のしきい値をm/s^2へ直した値。歩くと同じ単位で比べるために換算する
private const val SHAKE_THRESHOLD_MS2 = SHAKE_THRESHOLD_G * SensorManager.GRAVITY_EARTH

// 1回の振りを重複カウントしないための最小時間間隔（ミリ秒）
private const val SHAKE_DEBOUNCE_MILLIS = 400L

// 歩行の1歩を検出するための合成加速度しきい値（m/s^2単位）
private const val WALK_STEP_THRESHOLD_MS2 = 11.5f

// 歩行の1歩を重複カウントしないための最小時間間隔（ミリ秒）
private const val WALK_DEBOUNCE_MILLIS = 300L

/**
 * 端末に加速度センサー（Sensor.TYPE_ACCELEROMETER）が存在するかを判定する。
 * センサーが存在しない端末においてSHAKE_DEVICEやWALKを出題候補から除外するために用いる。
 * 存在しても登録に失敗した場合は、ゲーム画面が[SkipGameViewModel.onAccelerometerUnavailable]で知らせる。
 */
fun hasShakeSensor(context: Context): Boolean {
    val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return false
    return sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
}

/**
 * 端末を振るゲーム（GameQuestion.ShakeDevice）の画面Composable。
 * 加速度センサーで規定の振り回数を検知し、達成した時点で正解を1回だけ提出するために用いる。
 */
@Composable
internal fun ShakeDeviceGameContent(
    question: GameQuestion.ShakeDevice,
    onSubmit: (String) -> Unit,
    onAccelerometerUnavailable: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AccelerometerCountGameContent(
        kindTitle = stringResource(R.string.game_kind_shake_device),
        prompt = stringResource(R.string.shake_device_prompt),
        progressFormatRes = R.string.shake_device_progress,
        requiredCount = question.requiredShakes,
        correctAnswer = question.correctAnswer,
        thresholdMs2 = SHAKE_THRESHOLD_MS2,
        debounceMillis = SHAKE_DEBOUNCE_MILLIS,
        onSubmit = onSubmit,
        onAccelerometerUnavailable = onAccelerometerUnavailable,
        modifier = modifier,
    )
}

/**
 * 歩くゲーム（GameQuestion.Walk）の画面Composable。
 * 権限追加を伴わずに加速度センサーから歩数を検出し、規定歩数に達した時点で正解を1回だけ提出するために用いる。
 */
@Composable
internal fun WalkGameContent(
    question: GameQuestion.Walk,
    onSubmit: (String) -> Unit,
    onAccelerometerUnavailable: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AccelerometerCountGameContent(
        kindTitle = stringResource(R.string.game_kind_walk),
        prompt = stringResource(R.string.walk_prompt),
        progressFormatRes = R.string.walk_progress,
        requiredCount = question.requiredSteps,
        correctAnswer = question.correctAnswer,
        thresholdMs2 = WALK_STEP_THRESHOLD_MS2,
        debounceMillis = WALK_DEBOUNCE_MILLIS,
        onSubmit = onSubmit,
        onAccelerometerUnavailable = onAccelerometerUnavailable,
        modifier = modifier,
    )
}

/**
 * 加速度の大きさがしきい値を超えた回数を数えるゲームの共通画面。振ると歩くは、しきい値と間隔と文言だけが違う。
 *
 * 回数の状態は呼び出し側が出題ごとの番号で作り直す前提で、ここでは問題の値を鍵にしない。
 * 目標に達したら正解を1回だけ送り、それ以降の検出は数えない。
 * センサーが無い、または登録に失敗した場合はonAccelerometerUnavailableで知らせ、別の種類へ出し直してもらう。
 *
 * @param thresholdMs2 1回と数える合成加速度の大きさ（m/s^2、重力を含む）
 * @param debounceMillis 1回の動きを重ねて数えないための最小間隔（ミリ秒）
 */
@Composable
private fun AccelerometerCountGameContent(
    kindTitle: String,
    prompt: String,
    progressFormatRes: Int,
    requiredCount: Int,
    correctAnswer: String,
    thresholdMs2: Float,
    debounceMillis: Long,
    onSubmit: (String) -> Unit,
    onAccelerometerUnavailable: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var count by rememberSaveable { mutableIntStateOf(0) }
    // センサーの登録は1回だけ行うため、途中で変わったコールバックは最新のものを参照する
    val currentOnSubmit by rememberUpdatedState(onSubmit)
    val currentOnUnavailable by rememberUpdatedState(onAccelerometerUnavailable)

    DisposableEffect(Unit) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var lastCountedAtMillis = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // 目標に達した後は数えない。正解はすでに送ってある
                if (count >= requiredCount) return
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val magnitude = sqrt(x * x + y * y + z * z)
                if (magnitude <= thresholdMs2) return

                val now = System.currentTimeMillis()
                if (now - lastCountedAtMillis <= debounceMillis) return
                lastCountedAtMillis = now
                count += 1
                if (count == requiredCount) {
                    currentOnSubmit(correctAnswer)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        // registerListenerは登録できなかったときfalseを返す。その場合は数えられないため出題し直してもらう
        val registered = sensor != null &&
            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        if (!registered) currentOnUnavailable()
        onDispose { sensorManager?.unregisterListener(listener) }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        GameKindBadge(title = kindTitle)

        Text(
            text = prompt,
            style = TextStyle(
                fontSize = 13.sp,
                color = MaterialTheme.customColors.subtleText,
            ),
        )

        // 数えた回数と目標回数の進捗表示
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                .padding(vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(progressFormatRes, count, requiredCount),
                style = TextStyle(
                    fontFamily = ibmPlexMonoFontFamily(300),
                    fontSize = 44.sp,
                    fontFeatureSettings = "tnum",
                    color = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }

        // 達成度合いを示すプログレスバー
        val progress = (count.toFloat() / requiredCount).coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainer,
        )
    }
}
