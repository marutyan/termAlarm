package com.marutyan.termalarm.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.time.Duration
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay

/**
 * 1秒ごとに更新される現在時刻を購読して提供するComposable関数。
 * ホーム画面の現在時刻および秒表示を毎秒正確に追従させるために用いる。
 */
@Composable
fun rememberCurrentSecond(): ZonedDateTime {
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val next = now.plusSeconds(1).withNano(0)
            delay(maxOf(200L, Duration.between(ZonedDateTime.now(), next).toMillis()))
            now = ZonedDateTime.now()
        }
    }
    return now
}

/**
 * 分が変わるたびに更新される現在時刻(秒以下は0)を提供するComposable関数。
 * 鳴動は分の単位でしか起きないため、次の鳴動の計算はこれで足り、毎秒の計算と描き直しを避けられる。
 */
@Composable
fun rememberCurrentMinute(): ZonedDateTime {
    var now by remember { mutableStateOf(ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)) }
    LaunchedEffect(Unit) {
        while (true) {
            val next = now.plusMinutes(1)
            // 早く起きたときは同じ分のままなので、次の周回でもう一度待つ
            delay(maxOf(200L, Duration.between(ZonedDateTime.now(), next).toMillis()))
            now = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)
        }
    }
    return now
}
