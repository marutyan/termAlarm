package com.marutyan.termalarm.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.marutyan.termalarm.domain.StopMethod

/**
 * 鳴動1回ごとの記録。何回目にどう止めたかを残し、起床の傾向を集計するために使う。
 * 予定時刻や停止時刻、停止方法、セッション内の回数をRoomデータベースに永続化する役割を持つ。
 */
@Entity(tableName = "ring_record")
data class RingRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val alarmId: Long,          // どのタームか
    val sessionStart: Long,     // セッションの開始日（epoch day）
    val scheduledAt: Long,      // 鳴るはずだった時刻（epoch milli）
    val stoppedAt: Long?,       // 実際に止めた時刻（epoch milli）。放置ならnull
    val stopMethod: String,     // StopMethodのenum名。読み出しはstopMethodFromStoredを通す
    val occurrenceIndex: Int,   // そのセッションの何回目か。0始まり
    // 二度寝チェックの鳴動か。version 3で足した列で、それ以前の行は0（通常の鳴動）になる
    @ColumnInfo(defaultValue = "0") val isWakeCheck: Boolean = false,
)

/**
 * stopMethod列に保存した文字列をStopMethodへ戻す。列にはenum名をそのまま保存している。
 * 文字列とenumの対応をここ1か所に置き、未知の文字列（壊れた行など）に当たった場合はTAPとして扱う。
 */
internal fun stopMethodFromStored(storedName: String): StopMethod =
    runCatching { StopMethod.valueOf(storedName) }.getOrDefault(StopMethod.TAP)
