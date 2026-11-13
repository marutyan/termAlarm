package com.marutyan.termalarm.data

import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.scheduleAfterSessionEnd
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * アラームの永続化を担うリポジトリ。公開APIはdomain.AlarmScheduleのみを扱い、
 * Room固有の型(AlarmScheduleEntity)をui/alarm層に漏らさない。
 */
class AlarmRepository(private val dao: AlarmDao) {

    // 一覧をFlowで取得する。DBの変更が自動的に反映される
    fun observeAll(): Flow<List<AlarmSchedule>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun getById(id: Long): AlarmSchedule? = dao.getById(id)?.toDomain()

    // 新規追加。渡されたscheduleのidは無視され、自動採番された新しいidが返る
    suspend fun add(schedule: AlarmSchedule): Long = dao.insert(schedule.toEntity())

    suspend fun update(schedule: AlarmSchedule) = dao.update(schedule.toEntity())

    suspend fun delete(schedule: AlarmSchedule) = dao.delete(schedule.toEntity())

    suspend fun setEnabled(id: Long, enabled: Boolean) = dao.setEnabled(id, enabled)

    /**
     * 「タームを終了」を保存する。atが属するセッションの残りの鳴動をすべて対象外にし、
     * 曜日を指定していないタームでもう鳴る回が無ければオフにする（docs/SPEC.md「『タームを終了』」）。
     * 規則は[scheduleAfterSessionEnd]が持ち、ここは読み込みと保存だけを行う。
     * 保存した後のタームを返す。対象idのアラームが存在しない場合は何もせずnullを返す。
     */
    suspend fun endTodaySession(id: Long, at: ZonedDateTime, now: ZonedDateTime): AlarmSchedule? {
        val schedule = getById(id) ?: return null
        val ended = scheduleAfterSessionEnd(schedule, at, now)
        update(ended)
        return ended
    }
}
