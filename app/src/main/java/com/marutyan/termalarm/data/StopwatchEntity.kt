package com.marutyan.termalarm.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.marutyan.termalarm.domain.StopwatchRunState
import com.marutyan.termalarm.domain.StopwatchState

// stopwatch_stateテーブルの主キー固定値。ストップウォッチはアプリ全体で1つだけ存在する
// 単一行のシングルトンテーブルとして扱う(同時に計測できるのは1つだけのため)
internal const val STOPWATCH_SINGLETON_ID = 0

/**
 * StopwatchStateをRoomで永続化するためのテーブル定義。全フィールドが素のプリミティブ型のため
 * 追加のTypeConverterは不要（runStateはenum名の文字列としてそのまま保存し、toDomain/toEntityで変換する）。
 * AlarmDatabaseとは別ファイルに定義し、AlarmDatabase.kt側の変更をentity登録の1行に留める
 * （タイマー機能のTimerEntityと同じ方針）。
 */
@Entity(tableName = "stopwatch_state")
data class StopwatchStateEntity(
    @PrimaryKey
    val id: Int = STOPWATCH_SINGLETON_ID,
    val accumulatedMillis: Long,
    val anchorElapsedRealtime: Long,
    val anchorWallClockMillis: Long,
    val runState: String, // StopwatchRunState.name
)

// 保存された1行をdomain層のStopwatchStateへ変換する
internal fun StopwatchStateEntity.toDomain() = StopwatchState(
    accumulatedMillis = accumulatedMillis,
    anchorElapsedRealtime = anchorElapsedRealtime,
    anchorWallClockMillis = anchorWallClockMillis,
    runState = stopwatchRunStateOf(runState),
)

/**
 * 保存された文字列をStopwatchRunStateへ戻す。知らない値は一時停止中として読む。
 * 例外で落とすと画面ごと開けなくなる。一時停止中なら経過時間を残したまま、利用者が再開かリセットを選べる。
 */
internal fun stopwatchRunStateOf(name: String): StopwatchRunState =
    StopwatchRunState.entries.firstOrNull { it.name == name } ?: StopwatchRunState.PAUSED

// domain層のStopwatchStateをRoomで保存する1行へ変換する
internal fun StopwatchState.toEntity() = StopwatchStateEntity(
    accumulatedMillis = accumulatedMillis,
    anchorElapsedRealtime = anchorElapsedRealtime,
    anchorWallClockMillis = anchorWallClockMillis,
    runState = runState.name,
)
