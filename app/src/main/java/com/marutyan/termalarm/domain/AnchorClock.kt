package com.marutyan.termalarm.domain

/**
 * 記録した基準時刻(anchor)から今までの経過を測る処理。タイマーとストップウォッチで共通に使う。
 *
 * 計測はSystemClock.elapsedRealtime()を基準にする。壁時計は時刻合わせで飛ぶため、普段は使わない。
 * ただしelapsedRealtimeは端末の再起動で0から数え直されるので、再起動をまたいだと分かるときだけ
 * 壁時計(currentTimeMillis)の差分で測る（docs/SPEC.md「計測の精度について」）。
 * 計算の中で再起動を判定する規則をここ1か所に置き、計算ごとに判定が食い違わないようにする。
 */

/**
 * 計算の中で、基準を記録した後に端末が再起動したとみなすかどうか。
 *
 * elapsedRealtimeが基準より小さいときだけ再起動とみなす。これは必ず再起動している場合に限られる。
 * 起動時刻の推定値(壁時計 − elapsedRealtime)の動きでも判定できそうに見えるが、
 * 利用者が時計を進めた場合と見分けられず、タイマーが早く鳴ったりストップウォッチが飛んだりする。
 * 再起動後にelapsedRealtimeが基準を追い越した場合は見逃すため、起動完了の受け口が
 * 再起動したことを明示して張り直す（rebaseTimerAfterReboot / rebaseStopwatchAfterReboot）。
 */
fun isRebootedSinceAnchor(anchorElapsedRealtime: Long, nowElapsedRealtime: Long): Boolean =
    nowElapsedRealtime < anchorElapsedRealtime

/**
 * 基準から今までの経過ミリ秒。普段はelapsedRealtimeの差分、再起動をまたいだときだけ壁時計の差分で測る。
 * 壁時計の差分は時計の変更で負になりうるため、範囲を絞るのは呼び出し側に任せる。
 */
fun millisSinceAnchor(
    anchorElapsedRealtime: Long,
    anchorWallClockMillis: Long,
    nowElapsedRealtime: Long,
    nowWallClockMillis: Long,
): Long =
    if (isRebootedSinceAnchor(anchorElapsedRealtime, nowElapsedRealtime)) {
        nowWallClockMillis - anchorWallClockMillis
    } else {
        nowElapsedRealtime - anchorElapsedRealtime
    }
