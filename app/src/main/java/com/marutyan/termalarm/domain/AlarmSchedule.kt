package com.marutyan.termalarm.domain

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * アラーム1件を表すデータモデル。時刻の範囲（startMinutes〜endMinutes）と間隔（startIntervalMinutes〜endIntervalMinutes）を持ち、
 * 1件の設定から複数回の鳴動（occurrence）が生成される。
 */
data class AlarmSchedule(
    val id: Long,
    val startMinutes: Int, // 0..1439。深夜0時からの経過分
    val endMinutes: Int, // 0..1439。startMinutes と同値なら単発
    val startIntervalMinutes: Int, // 1以上。範囲の始めの間隔
    val endIntervalMinutes: Int, // 1以上。範囲の終わりの間隔。startと同値なら等間隔
    val repeatDays: Set<DayOfWeek>, // 空集合なら「次の1回だけ」
    val label: String,
    val enabled: Boolean,
    val challengeTiming: ChallengeTiming = ChallengeTiming.END_ONLY, // 解除チャレンジの出題タイミング。新しく作るタームでは、最後の1回だけミッションを出すのがこのアプリの想定した使い方であるため
    val challenge: ChallengeLevel = ChallengeLevel.EASY, // 解除チャレンジの強さ
    val wakeCheck: Boolean = false, // ターム終了後に二度寝チェックを行うか。既定false
    val skippedSessionStart: LocalDate? = null, // 「タームを終了」で終了させたセッションの開始日
    val pendingWakeCheckAt: Long? = null, // 予約中の二度寝チェックの時刻（epoch milli）。予約が無ければnull。保存はAlarmRepository.setPendingWakeCheckだけが行い、update()では書き換わらない
) {
    /**
     * 開始と終了が同じ時刻の「通常アラーム」（1回だけ鳴る）か。
     * タームと通常アラームは同じ表に入っており、この1つの規則で見分けるため、判定をここへまとめる。
     */
    val isSingleAlarm: Boolean get() = startMinutes == endMinutes
}

