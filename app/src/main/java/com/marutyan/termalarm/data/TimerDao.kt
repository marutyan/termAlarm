package com.marutyan.termalarm.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * timer_stateテーブルへのアクセスを定義するDAO。TimerRepositoryから利用する。
 */
@Dao
interface TimerDao {
    @Query("SELECT * FROM timer_state ORDER BY id")
    fun observeAll(): Flow<List<TimerEntity>>

    @Query("SELECT * FROM timer_state WHERE id = :id")
    suspend fun getById(id: Long): TimerEntity?

    // 指定した状態のタイマーだけを取り出す。runStateはTimerRunState.nameで渡す（保存形式と同じ）
    @Query("SELECT * FROM timer_state WHERE runState = :runState")
    suspend fun getAllInState(runState: String): List<TimerEntity>

    @Insert
    suspend fun insert(entity: TimerEntity): Long

    @Update
    suspend fun update(entity: TimerEntity)

    @Query("DELETE FROM timer_state WHERE id = :id")
    suspend fun deleteById(id: Long)
}
