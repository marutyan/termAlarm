package com.marutyan.termalarm.data

import com.marutyan.termalarm.domain.TimerRunState
import com.marutyan.termalarm.domain.TimerState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * タイマーの永続化を担うリポジトリ。公開APIはdomain.TimerStateのみを扱い、
 * Room固有の型(TimerEntity)をtimer/ui層に漏らさない(data.AlarmRepositoryと同じ方針)。
 */
class TimerRepository(private val dao: TimerDao) {

    // 一覧をFlowで取得する。DBの変更が自動的に反映される
    fun observeAll(): Flow<List<TimerState>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    // 保存されている最新の1件を読む。消されていればnullを返す
    suspend fun getById(id: Long): TimerState? = dao.getById(id)?.toDomain()

    // 端末再起動直後に再アンカーする対象(動作中のタイマー)を取得する。TimerActions.restoreAfterRestartから使う
    suspend fun getAllRunningOnce(): List<TimerState> =
        dao.getAllInState(TimerRunState.RUNNING.name).map { it.toDomain() }

    // 新規追加。渡されたstateのidは無視され、自動採番された新しいidが返る
    suspend fun add(state: TimerState): Long = dao.insert(state.toEntity())

    // 状態を保存する。完了の予約の入れ直しと通知の更新は含まないため、操作はTimerActionsを通す
    suspend fun update(state: TimerState) = dao.update(state.toEntity())

    // 1件を消す。予約の取り消しは含まないため、操作はTimerActionsを通す
    suspend fun delete(id: Long) = dao.deleteById(id)
}
