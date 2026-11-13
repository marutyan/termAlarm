package com.marutyan.termalarm.ui.records

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * 現在時刻を分単位（秒以下を切り捨て）で流し、分が変わるたびに新しい時刻を流すFlow。
 * 記録画面を開いたまま0時を越えたときの「今日」の切り替えと、タームの範囲が終わったときの
 * 「進行中」の解除を描き直すために使う。範囲の終了時刻は分単位なので、分ごとに見れば足りる。
 *
 * [now]は現在時刻を返す。テストでは仮想時間に合わせた時刻へ差し替える。
 * 呼ぶたびに端末のタイムゾーンを読み直すよう、既定はZonedDateTime.nowにしている。
 */
internal fun currentTimeFlow(now: () -> ZonedDateTime = ZonedDateTime::now): Flow<ZonedDateTime> = flow {
    while (true) {
        val current = now()
        val minute = current.truncatedTo(ChronoUnit.MINUTES)
        emit(minute)
        // 次の分の境目まで待つ。待ち時間が短くずれて同じ分のまま戻っても、次の周回で残りを待ち直し、
        // 同じ時刻はdistinctUntilChangedで捨てる。0ミリ秒の待ちで空回りしないよう、最低1ミリ秒は待つ
        delay(Duration.between(current, minute.plusMinutes(1)).toMillis().coerceAtLeast(1L))
    }
}.distinctUntilChanged()
