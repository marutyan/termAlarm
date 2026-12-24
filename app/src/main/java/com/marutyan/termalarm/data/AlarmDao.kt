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
    // 全件を作った順に流す。行が変わるたびに新しい一覧が届く
    @Query("SELECT * FROM alarm_schedule ORDER BY id")
    fun observeAll(): Flow<List<AlarmScheduleEntity>>

    // 1件を1回だけ読む。消された後などで行が無ければnullが返る
    @Query("SELECT * FROM alarm_schedule WHERE id = :id")
    suspend fun getById(id: Long): AlarmScheduleEntity?

    // 新規追加時はid=0を渡すとautoGenerateにより新しいidが割り当てられ、そのidを返す
    @Insert
    suspend fun insert(entity: AlarmScheduleEntity): Long

    // 行全体を書き換える。二度寝チェックの予約時刻も上書きするため、設定の保存には[updateKeepingPendingWakeCheck]を使う
    @Update
    suspend fun update(entity: AlarmScheduleEntity)

    // idが一致する行を消す
    @Delete
    suspend fun delete(entity: AlarmScheduleEntity)

    // 有効のフラグだけを書く。行全体を書き戻して、同時に入った別の書き込みを消さないために分けている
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
