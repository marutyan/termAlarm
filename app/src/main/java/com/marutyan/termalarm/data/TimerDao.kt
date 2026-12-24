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
    // 全件を作った順に流す
    @Query("SELECT * FROM timer_state ORDER BY id")
    fun observeAll(): Flow<List<TimerEntity>>

    // 1件を1回だけ読む。消された後ならnullが返る
    @Query("SELECT * FROM timer_state WHERE id = :id")
    suspend fun getById(id: Long): TimerEntity?

    // 指定した状態のタイマーだけを取り出す。runStateはTimerRunState.nameで渡す（保存形式と同じ）
    @Query("SELECT * FROM timer_state WHERE runState = :runState")
    suspend fun getAllInState(runState: String): List<TimerEntity>

    // 新規追加。id=0を渡すと新しいidが割り当てられ、そのidを返す
    @Insert
    suspend fun insert(entity: TimerEntity): Long

    // idが一致する行を書き換える
    @Update
    suspend fun update(entity: TimerEntity)

    // 1件を消す。行が既に無ければ何も起きない
    @Query("DELETE FROM timer_state WHERE id = :id")
    suspend fun deleteById(id: Long)
}
