package com.marutyan.termalarm.domain

/**
 * 現在の残り時間(ミリ秒)を返す。0..totalMillisへclampする。
 *
 * RUNNING以外(PAUSED/FINISHED)はremainingMillisAtAnchorがそのまま現在の残り時間なので、時間経過による
 * 再計算はしない。RUNNINGのときは基準からの経過を[millisSinceAnchor]で測る。
 * 再起動をまたいだときだけ壁時計の差分になる仕組みはAnchorClock.ktにある。
 */
fun remainingMillis(state: TimerState, nowElapsedRealtime: Long, nowWallClockMillis: Long): Long {
    if (state.runState != TimerRunState.RUNNING) {
        return state.remainingMillisAtAnchor.coerceIn(0L, state.totalMillis)
    }
    val elapsedSinceAnchor = state.millisSinceTimerAnchor(nowElapsedRealtime, nowWallClockMillis)
    return (state.remainingMillisAtAnchor - elapsedSinceAnchor).coerceIn(0L, state.totalMillis)
}

// タイマーの基準時刻から今までの経過ミリ秒。判定と計算はAnchorClock.ktの1か所に置く
private fun TimerState.millisSinceTimerAnchor(nowElapsedRealtime: Long, nowWallClockMillis: Long): Long =
    millisSinceAnchor(anchorElapsedRealtime, anchorWallClockMillis, nowElapsedRealtime, nowWallClockMillis)

/**
 * 数字が進むタイマー（動作中か、0を過ぎて数え上げている鳴動中）が1件でもあるか。
 * 秒ごとに通知を出し直すサービスを立てておくかの判断に使う。一時停止中だけなら数字は動かない。
 */
fun hasTickingTimer(timers: List<TimerState>): Boolean =
    timers.any { it.runState == TimerRunState.RUNNING || it.runState == TimerRunState.FINISHED }

// RUNNING中に残り時間が尽きたかどうか。尽きていればサービス側はfinish()へ遷移させ鳴動を始める
fun isDue(state: TimerState, nowElapsedRealtime: Long, nowWallClockMillis: Long): Boolean =
    state.runState == TimerRunState.RUNNING && remainingMillis(state, nowElapsedRealtime, nowWallClockMillis) <= 0L

// 新しいタイマーを開始する。totalMillis/元の設定時間/残り時間をdurationMillisで初期化しRUNNINGにする
fun startTimer(id: Long, label: String, durationMillis: Long, nowElapsedRealtime: Long, nowWallClockMillis: Long): TimerState =
    TimerState(
        id = id,
        label = label,
        totalMillis = durationMillis,
        originalTotalMillis = durationMillis,
        remainingMillisAtAnchor = durationMillis,
        anchorElapsedRealtime = nowElapsedRealtime,
        anchorWallClockMillis = nowWallClockMillis,
        runState = TimerRunState.RUNNING,
    )

// 一時停止。その瞬間の残り時間をremainingMillisAtAnchorへ固定してPAUSEDにする
fun pauseTimer(state: TimerState, nowElapsedRealtime: Long, nowWallClockMillis: Long): TimerState {
    if (state.runState != TimerRunState.RUNNING) return state
    return state.copy(
        remainingMillisAtAnchor = remainingMillis(state, nowElapsedRealtime, nowWallClockMillis),
        runState = TimerRunState.PAUSED,
    )
}

// 再開。anchorを現在時刻へ張り直し、残り時間(remainingMillisAtAnchor)はそのままRUNNINGに戻す
fun resumeTimer(state: TimerState, nowElapsedRealtime: Long, nowWallClockMillis: Long): TimerState {
    if (state.runState != TimerRunState.PAUSED) return state
    return state.copy(anchorElapsedRealtime = nowElapsedRealtime, anchorWallClockMillis = nowWallClockMillis, runState = TimerRunState.RUNNING)
}

/**
 * リセットと停止。延長する前の元の設定時間(originalTotalMillis)へ戻し、動作は止めてPAUSEDにする。
 * 延長分を含む長さへ戻すと、5分のタイマーが鳴ったところで「+1分」を押して止めたとき「1分」になってしまう。
 */
fun resetTimer(state: TimerState, nowElapsedRealtime: Long, nowWallClockMillis: Long): TimerState =
    state.copy(
        totalMillis = state.originalTotalMillis,
        remainingMillisAtAnchor = state.originalTotalMillis,
        anchorElapsedRealtime = nowElapsedRealtime,
        anchorWallClockMillis = nowWallClockMillis,
        runState = TimerRunState.PAUSED,
    )

/**
 * 動作中または鳴動中に指定時間(extraMillis)延長する（docs/SPEC.md「動作中に1分単位で延長できる」）。
 * 動作中・一時停止中は合計時間(totalMillis)と現在の残り時間の両方へ加算する。
 * 鳴動中(FINISHED)の場合は指定時間でタイマーを再開し、合計時間と残り時間をその時間に合わせてRUNNINGへ戻す。
 * どの場合も元の設定時間(originalTotalMillis)は変えない。リセットや停止で戻る先として残しておくため。
 */
fun extendTimer(state: TimerState, extraMillis: Long, nowElapsedRealtime: Long, nowWallClockMillis: Long): TimerState {
    if (state.runState == TimerRunState.FINISHED) {
        return state.copy(
            totalMillis = extraMillis,
            remainingMillisAtAnchor = extraMillis,
            anchorElapsedRealtime = nowElapsedRealtime,
            anchorWallClockMillis = nowWallClockMillis,
            runState = TimerRunState.RUNNING,
        )
    }
    val currentRemaining = remainingMillis(state, nowElapsedRealtime, nowWallClockMillis)
    return state.copy(
        totalMillis = state.totalMillis + extraMillis,
        remainingMillisAtAnchor = currentRemaining + extraMillis,
        anchorElapsedRealtime = nowElapsedRealtime,
        anchorWallClockMillis = nowWallClockMillis,
    )
}

// 残り時間が尽きたときの遷移。鳴動中(FINISHED)として残り0秒に固定する
fun finishTimer(state: TimerState, nowElapsedRealtime: Long, nowWallClockMillis: Long): TimerState {
    // 実際に0になった時刻を起点にする。サービスが気づくのは数秒遅れることがあり、
    // 気づいた時刻を起点にすると、画面の数え上げがそのぶん巻き戻って見える
    val rebooted = isRebootedSinceAnchor(state.anchorElapsedRealtime, nowElapsedRealtime)
    val overshoot = if (rebooted) {
        // 再起動をまたいだときは起点を今にする（再起動で止まっていた間は数え上げに含めない）
        0L
    } else {
        (nowElapsedRealtime - state.anchorElapsedRealtime - state.remainingMillisAtAnchor)
            .coerceAtLeast(0L)
    }
    return state.copy(
        remainingMillisAtAnchor = 0L,
        // 鳴り始めた時刻をここへ残す。純正はタイムアップの後も経過をマイナスで数え続けるため、
        // その起点が要る。サービス側に覚えさせると、再起動やサービスの停止で失われる
        anchorElapsedRealtime = nowElapsedRealtime - overshoot,
        anchorWallClockMillis = nowWallClockMillis - overshoot,
        runState = TimerRunState.FINISHED,
    )
}

/**
 * 0になってから経過したミリ秒。まだ0になっていなければ0。
 * 純正のタイマーはタイムアップの後、残り時間の代わりに経過時間をマイナスで出し続ける。
 *
 * 動作中(RUNNING)でも、残りが尽きていればその経過を返す。
 * 鳴動中(FINISHED)へ切り替わるのはサービスが気づいた後になるため、
 * 切り替えを待つと画面が数秒固まって見えるためである。
 */
fun overdueMillis(state: TimerState, nowElapsedRealtime: Long, nowWallClockMillis: Long): Long {
    if (state.runState == TimerRunState.PAUSED) return 0L
    val elapsed = state.millisSinceTimerAnchor(nowElapsedRealtime, nowWallClockMillis)
    // FINISHEDは基準時刻が0になった瞬間なので、そのまま経過になる。
    // RUNNINGは残りを使い切ってからの超過ぶんを取り出す
    return (elapsed - state.remainingMillisAtAnchor).coerceAtLeast(0L)
}

/**
 * 端末再起動の直後、保存されていたRUNNINGのタイマーを新しいelapsedRealtimeへ再アンカーする。
 * 再起動したと分かっている呼び出し側（起動完了の受け口）だけが呼ぶ。基準からの経過は壁時計の差分で測る。
 * elapsedRealtimeは再起動で0から数え直すため、その差分では測れない。
 *
 * 計算の側(remainingMillis)はelapsedRealtimeが基準より小さいときしか再起動とみなさないため、
 * 再起動後に基準を追い越すと、張り直さない限り止まっていた間を数えない。張り直した後は
 * 再びelapsedRealtime基準で測るので、時計の変更の影響を受けない。
 */
fun rebaseTimerAfterReboot(state: TimerState, nowElapsedRealtime: Long, nowWallClockMillis: Long): TimerState {
    if (state.runState != TimerRunState.RUNNING) return state
    val elapsedSinceAnchor = nowWallClockMillis - state.anchorWallClockMillis
    return state.copy(
        remainingMillisAtAnchor = (state.remainingMillisAtAnchor - elapsedSinceAnchor).coerceIn(0L, state.totalMillis),
        anchorElapsedRealtime = nowElapsedRealtime,
        anchorWallClockMillis = nowWallClockMillis,
    )
}

/**
 * 表示の秒が次に変わるまでのミリ秒。
 *
 * ただ1秒ごとに描き直すと、秒が切り替わる位置が通知とずれて見える。
 * 動いているタイマーのうち、いちばん早く変わるものに合わせて描き直せば、
 * 画面・通知・ステータスバーのチップが同じ瞬間に同じ数字へ変わる。
 *
 * 残り時間は切り上げ、0を過ぎてからの数え上げは切り捨てなので、変わる位置が違う。
 * 変わるものが1つも無ければ1秒を返す。
 */
fun millisUntilNextSecondBoundary(
    timers: List<TimerState>,
    nowElapsedRealtime: Long,
    nowWallClockMillis: Long,
): Long {
    val next = timers.mapNotNull { state ->
        when {
            isTimerOverdue(state, nowElapsedRealtime, nowWallClockMillis) -> {
                // 数え上げは切り捨てなので、1000の倍数を越えた瞬間に1つ増える
                1000L - overdueMillis(state, nowElapsedRealtime, nowWallClockMillis) % 1000L
            }
            state.runState == TimerRunState.RUNNING -> {
                // 残りは切り上げなので、1000の倍数を割った瞬間に1つ減る
                val remainder = remainingMillis(state, nowElapsedRealtime, nowWallClockMillis) % 1000L
                if (remainder <= 0L) 1000L else remainder
            }
            else -> null
        }
    }.minOrNull() ?: 1000L
    return next.coerceIn(1L, 1000L)
}

/**
 * 次に見回るまでのミリ秒。
 *
 * 見たいものが2つある。
 * 1つは「表示の秒が変わる瞬間」。通知は届くまでに少し遅れるため、[displayLeadMillis]だけ早く起きる。
 * もう1つは「残りが0になる瞬間」。鳴らすかどうかは実際の時刻で決めるので、先取りした時刻では判定できない。
 *
 * 表示の区切りだけで待っていたときは、先取りのぶん0の手前で起きてしまい、
 * まだ0ではないので鳴らさず、次に起きるのが1秒後になっていた。
 * 「0になってから1秒ほど待って鳴り始める」ように見えたのはこれが原因。
 */
fun millisUntilNextTimerEvent(
    timers: List<TimerState>,
    nowElapsedRealtime: Long,
    nowWallClockMillis: Long,
    displayLeadMillis: Long,
): Long {
    val untilDisplayChange = millisUntilNextSecondBoundary(
        timers,
        nowElapsedRealtime + displayLeadMillis,
        nowWallClockMillis + displayLeadMillis,
    )
    // まだ残っているものだけを見る。すでに0のものはこの見回りで鳴動中へ移るため、
    // 待ち時間を0にすると、移すまでの間ずっと短い間隔で回り続けてしまう
    val untilDue = timers
        .filter { it.runState == TimerRunState.RUNNING }
        .map { remainingMillis(it, nowElapsedRealtime, nowWallClockMillis) }
        .filter { it > 0L }
        .minOrNull()
        ?: Long.MAX_VALUE
    return minOf(untilDisplayChange, untilDue).coerceAtLeast(0L)
}
