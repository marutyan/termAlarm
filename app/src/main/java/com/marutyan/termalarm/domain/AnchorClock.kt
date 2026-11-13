package com.marutyan.termalarm.domain

/**
 * 記録した基準時刻(anchor)から今までの経過を測る処理。タイマーとストップウォッチで共通に使う。
 *
 * 計測はSystemClock.elapsedRealtime()を基準にする。壁時計は時刻合わせで飛ぶため、普段は使わない。
 * ただしelapsedRealtimeは端末の再起動で0から数え直されるので、再起動をまたいだときだけ
 * 壁時計(currentTimeMillis)の差分で測る（docs/SPEC.md「計測の精度について」）。
 * 再起動したかどうかの判定をここ1か所に置き、計算ごとに判定が食い違わないようにする。
 */

/**
 * 起動時刻の推定値(壁時計 − elapsedRealtime)のずれを、再起動とみなさずに許す幅(ミリ秒)。
 *
 * 同じ起動の間でも、時刻の自動補正などで推定値は少し動く。その程度で再起動と取り違えないための余裕。
 * 再起動では、推定値が少なくとも「起動から基準を記録するまでの時間＋再起動にかかる時間」だけ後ろへ動くため、
 * 数秒の余裕を取っても見逃さない。
 */
const val REBOOT_DETECTION_TOLERANCE_MILLIS = 5_000L

/**
 * 基準を記録した後に端末が再起動したかどうか。
 *
 * elapsedRealtimeが基準より小さければ、必ず再起動している。
 * それだけだと、基準を起動直後に記録し、再起動後に同じだけ時間が経った場合を見逃す。
 * そこで起動時刻の推定値(壁時計 − elapsedRealtime)も比べ、次の両方を満たせば再起動とみなす。
 * - 推定値が[REBOOT_DETECTION_TOLERANCE_MILLIS]より大きく後ろへ動いた
 * - 新しい起動時刻の推定が、基準を記録した壁時計時刻より後にある
 *
 * 2つ目は、利用者が時計を手で進めた場合を再起動と取り違えないための条件。
 * 本当に再起動したなら、新しい起動は基準を記録した後に起きているはずである。
 * 時計を戻した場合は推定値が前へ動くので、1つ目の条件で外れる。
 */
fun isRebootedSinceAnchor(
    anchorElapsedRealtime: Long,
    anchorWallClockMillis: Long,
    nowElapsedRealtime: Long,
    nowWallClockMillis: Long,
): Boolean {
    if (nowElapsedRealtime < anchorElapsedRealtime) return true
    val anchorBootWall = anchorWallClockMillis - anchorElapsedRealtime
    val nowBootWall = nowWallClockMillis - nowElapsedRealtime
    return nowBootWall - anchorBootWall > REBOOT_DETECTION_TOLERANCE_MILLIS &&
        nowBootWall >= anchorWallClockMillis
}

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
    if (isRebootedSinceAnchor(anchorElapsedRealtime, anchorWallClockMillis, nowElapsedRealtime, nowWallClockMillis)) {
        nowWallClockMillis - anchorWallClockMillis
    } else {
        nowElapsedRealtime - anchorElapsedRealtime
    }
