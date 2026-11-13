package com.marutyan.termalarm.domain

/**
 * タイマー1件の実行状態。RUNNING/PAUSEDはユーザー操作で行き来し、残り時間が0になるとFINISHEDへ移る。
 * FINISHEDは鳴動中（停止するまで）を表す。停止すると設定した長さへ戻して一覧に残し、
 * 消すのは「×」の役目とする（純正の時計アプリと同じ）。
 */
enum class TimerRunState { RUNNING, PAUSED, FINISHED }

/**
 * タイマー1件の状態。複数のタイマーを同時に動かせるようにするため、idごとに独立してこの状態を持つ
 * （docs/SPEC.md「タイマータブ」）。
 *
 * 経過時間はSystemClock.elapsedRealtime()を基準に計算する。壁時計(System.currentTimeMillis())は
 * 時刻合わせやタイムゾーン変更で計測が飛ぶため、動作中の計算には使わない。ただしelapsedRealtime()は
 * 端末再起動でゼロに戻ってしまうため、再起動をまたいだ復元にだけ壁時計(anchorWallClockMillis)を使う
 * （docs/SPEC.md「計測の精度について」、両立の詳細はTimerCalculator.remainingMillis参照）。
 */
data class TimerState(
    val id: Long,
    val label: String,
    val totalMillis: Long, // 今の設定時間。開始時に指定した時間に延長分を足したもの。リセットや停止でoriginalTotalMillisに戻る
    val remainingMillisAtAnchor: Long, // anchor時点での残り時間(ミリ秒)。PAUSED/FINISHEDではそのまま現在の残り時間を表す
    val anchorElapsedRealtime: Long, // remainingMillisAtAnchorを記録した時点のSystemClock.elapsedRealtime()。RUNNINGのときだけ意味を持つ
    val anchorWallClockMillis: Long, // 同時刻のSystem.currentTimeMillis()。再起動でelapsedRealtimeがリセットされた場合の復元にだけ使う
    val runState: TimerRunState,
    // 延長する前の元の設定時間(ミリ秒)。作るときはtotalMillisと同じ値になり、copyでは引き継がれる。
    // 延長しても変わらず、リセットと停止はこの長さへ戻す(TimerCalculator.resetTimer)
    val originalTotalMillis: Long = totalMillis,
)
