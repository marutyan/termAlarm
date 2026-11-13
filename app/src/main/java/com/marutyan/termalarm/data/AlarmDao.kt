package com.marutyan.termalarm.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * alarm_scheduleテーブルへのアクセスを定義するDAO。AlarmRepositoryから利用する。
 */
@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarm_schedule ORDER BY id")
    fun observeAll(): Flow<List<AlarmScheduleEntity>>

    @Query("SELECT * FROM alarm_schedule WHERE id = :id")
    suspend fun getById(id: Long): AlarmScheduleEntity?

    // 新規追加時はid=0を渡すとautoGenerateにより新しいidが割り当てられ、そのidを返す
    @Insert
    suspend fun insert(entity: AlarmScheduleEntity): Long

    @Update
    suspend fun update(entity: AlarmScheduleEntity)

    @Delete
    suspend fun delete(entity: AlarmScheduleEntity)

    @Query("UPDATE alarm_schedule SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    /**
     * 予約中の二度寝チェックの時刻（epoch milli）を書く。nullを渡すと予約なしに戻す。
     * この列を書き換えるのはこの関数だけとし、[updateKeepingPendingWakeCheck]では上書きしない。
     */
    @Query("UPDATE alarm_schedule SET pendingWakeCheckAt = :atMillis WHERE id = :id")
    suspend fun setPendingWakeCheck(id: Long, atMillis: Long?)

    /**
     * 二度寝チェックの予約時刻だけはDBの値を残して、タームの設定を保存する。
     * 編集画面は予約時刻を持たずにタームを組み立て直すため、そのまま[update]すると予約が黙って消える。
     * 読み出しと書き込みの間に予約が書き換わらないよう、1つのトランザクションで行う。
     */
    @Transaction
    suspend fun updateKeepingPendingWakeCheck(entity: AlarmScheduleEntity) {
        val stored = getById(entity.id) ?: return
        update(entity.copy(pendingWakeCheckAt = stored.pendingWakeCheckAt))
    }
}
