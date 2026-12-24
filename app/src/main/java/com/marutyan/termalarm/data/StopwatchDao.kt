package com.marutyan.termalarm.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * stopwatch_state / stopwatch_lap テーブルへのアクセスを定義するDAO。StopwatchRepositoryから利用する。
 */
@Dao
interface StopwatchDao {
    // 行は常にSTOPWATCH_SINGLETON_IDの1行だけ。行が無い(初回起動時)場合はnullが返る
    @Query("SELECT * FROM stopwatch_state WHERE id = $STOPWATCH_SINGLETON_ID")
    fun observeState(): Flow<StopwatchStateEntity?>

    // 今の状態を1回だけ読む。トランザクションの中で、書き込む値を決める前に使う
    @Query("SELECT * FROM stopwatch_state WHERE id = $STOPWATCH_SINGLETON_ID")
    suspend fun getStateOnce(): StopwatchStateEntity?

    // 単一行のシングルトンテーブルのため、無ければ挿入・あれば置き換えるupsertとして扱う
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertState(entity: StopwatchStateEntity)

    // ラップを番号の昇順で流す
    @Query("SELECT * FROM stopwatch_lap ORDER BY lapNumber")
    fun observeLaps(): Flow<List<StopwatchLapEntity>>

    // ラップを1回だけ読む。次の番号と、直前のラップからの差を決めるために使う
    @Query("SELECT * FROM stopwatch_lap ORDER BY lapNumber")
    suspend fun getLapsOnce(): List<StopwatchLapEntity>

    // ラップを1件足す
    @Insert
    suspend fun insertLap(entity: StopwatchLapEntity)

    // リセット時に全ラップを消す
    @Query("DELETE FROM stopwatch_lap")
    suspend fun clearLaps()

    /**
     * 読んでから書くまでを1つのトランザクションで行う。
     * ラップの連打で同じ番号が2つできたり、リセットの間に古いラップが入り込んだりしないよう、
     * 読み書きが重なる操作はすべてここを通す。
     */
    @Transaction
    suspend fun runInTransaction(block: suspend () -> Unit) {
        block()
    }
}
