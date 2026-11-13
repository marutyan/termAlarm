package com.marutyan.termalarm.domain

/**
 * 現在の経過時間(ミリ秒)を返す。IDLE/PAUSEDはaccumulatedMillisがそのまま現在の経過時間なので、
 * 時間経過による再計算はしない。RUNNINGのときは基準からの経過を[millisSinceAnchor]で測る
 * （再起動をまたいだときだけ壁時計の差分になる。タイマーのremainingMillisと同じ仕組み）。
 */
fun elapsedMillis(state: StopwatchState, nowElapsedRealtime: Long, nowWallClockMillis: Long): Long {
    if (state.runState != StopwatchRunState.RUNNING) {
        return state.accumulatedMillis
    }
    val elapsedSinceAnchor = millisSinceAnchor(
        state.anchorElapsedRealtime,
        state.anchorWallClockMillis,
        nowElapsedRealtime,
        nowWallClockMillis,
    )
    return state.accumulatedMillis + elapsedSinceAnchor.coerceAtLeast(0L)
}

// 新規開始。IDLE/リセット直後の状態から呼ぶ想定で、経過時間0からRUNNINGにする
fun startStopwatch(nowElapsedRealtime: Long, nowWallClockMillis: Long): StopwatchState =
    StopwatchState(
        accumulatedMillis = 0L,
        anchorElapsedRealtime = nowElapsedRealtime,
        anchorWallClockMillis = nowWallClockMillis,
        runState = StopwatchRunState.RUNNING,
    )

// 一時停止。その瞬間の経過時間をaccumulatedMillisへ固定してPAUSEDにする
fun pauseStopwatch(state: StopwatchState, nowElapsedRealtime: Long, nowWallClockMillis: Long): StopwatchState {
    if (state.runState != StopwatchRunState.RUNNING) return state
    return state.copy(
        accumulatedMillis = elapsedMillis(state, nowElapsedRealtime, nowWallClockMillis),
        runState = StopwatchRunState.PAUSED,
    )
}

// 再開。anchorを現在時刻へ張り直し、経過時間(accumulatedMillis)はそのままRUNNINGに戻す
fun resumeStopwatch(state: StopwatchState, nowElapsedRealtime: Long, nowWallClockMillis: Long): StopwatchState {
    if (state.runState != StopwatchRunState.PAUSED) return state
    return state.copy(anchorElapsedRealtime = nowElapsedRealtime, anchorWallClockMillis = nowWallClockMillis, runState = StopwatchRunState.RUNNING)
}

// リセット。経過時間を0に戻し、動作は止めてIDLEにする(ラップの削除はrepository側の責務)
fun resetStopwatch(nowElapsedRealtime: Long, nowWallClockMillis: Long): StopwatchState =
    StopwatchState(
        accumulatedMillis = 0L,
        anchorElapsedRealtime = nowElapsedRealtime,
        anchorWallClockMillis = nowWallClockMillis,
        runState = StopwatchRunState.IDLE,
    )

/**
 * 端末再起動の直後、保存されていたRUNNINGの状態を新しいelapsedRealtimeへ再アンカーする。
 * 再起動したと分かっている呼び出し側（起動完了の受け口）だけが呼び、基準からの経過を壁時計の差分で測る
 * （理由はタイマー機能のrebaseTimerAfterRebootと同じ）。時計が戻されて差分が負になったら0として扱う。
 */
fun rebaseStopwatchAfterReboot(state: StopwatchState, nowElapsedRealtime: Long, nowWallClockMillis: Long): StopwatchState {
    if (state.runState != StopwatchRunState.RUNNING) return state
    val elapsedSinceAnchor = (nowWallClockMillis - state.anchorWallClockMillis).coerceAtLeast(0L)
    return state.copy(
        accumulatedMillis = state.accumulatedMillis + elapsedSinceAnchor,
        anchorElapsedRealtime = nowElapsedRealtime,
        anchorWallClockMillis = nowWallClockMillis,
    )
}

/**
 * ラップを1件記録する。ラップ番号は既存ラップ数+1、ラップ時間は直前ラップの合計との差分。
 * 直前ラップが無ければ計測開始からの経過時間そのものがラップ時間になる
 * (docs/SPEC.md「各ラップの時間と、その時点の合計を並べる」)。
 */
fun recordLap(currentTotalMillis: Long, previousLaps: List<StopwatchLap>): StopwatchLap {
    val previousTotal = previousLaps.lastOrNull()?.totalMillis ?: 0L
    return StopwatchLap(
        lapNumber = previousLaps.size + 1,
        lapMillis = currentTotalMillis - previousTotal,
        totalMillis = currentTotalMillis,
    )
}

/**
 * 通知に出す経過時間(秒の切り捨て)が、次に1つ増えるまでのミリ秒。1..1000を返す。
 * 一定の1秒ごとに出し直すと、秒が変わる位置と出し直す位置がずれて、通知の数字が最大1秒遅れて見える。
 */
fun millisUntilNextStopwatchSecond(elapsedMillis: Long): Long =
    1000L - elapsedMillis.coerceAtLeast(0L) % 1000L
