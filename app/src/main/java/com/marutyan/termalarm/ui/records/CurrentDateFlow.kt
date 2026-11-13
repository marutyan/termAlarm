package com.marutyan.termalarm.ui.records

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * 今日の日付を流し、日付が変わるたびに新しい日付を流すFlow。
 * 記録画面を開いたまま0時を越えたときに、「今日」と週の範囲を描き直すために使う。
 *
 * [now]は現在時刻を返す。テストでは仮想時間に合わせた時刻へ差し替える。
 * 呼ぶたびに端末のタイムゾーンを読み直すよう、既定はZonedDateTime.nowにしている。
 */
internal fun currentDateFlow(now: () -> ZonedDateTime = ZonedDateTime::now): Flow<LocalDate> = flow {
    while (true) {
        val current = now()
        emit(current.toLocalDate())
        // 次の0時まで待つ。夏時間で0時が無い日もあるため、atStartOfDayでその日の最初の時刻を求める。
        // 待ち時間が短くずれて同じ日付のまま戻っても、次の周回で残りを待ち直し、同じ日付はdistinctUntilChangedで捨てる。
        // 0ミリ秒の待ちで空回りしないよう、最低1ミリ秒は待つ
        val nextMidnight = current.toLocalDate().plusDays(1).atStartOfDay(current.zone)
        delay(Duration.between(current, nextMidnight).toMillis().coerceAtLeast(1L))
    }
}.distinctUntilChanged()
