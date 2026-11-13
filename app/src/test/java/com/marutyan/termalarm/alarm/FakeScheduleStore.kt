package com.marutyan.termalarm.alarm

import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.withOneShotStartRule
import java.time.ZonedDateTime

/**
 * テスト用の[ScheduleStore]。保存は本物のRepositoryへ通し、予約の操作は記録だけ残す。
 *
 * 「保存はされるが予約が入っていない」という不具合が繰り返し起きたため、
 * テストから予約の呼び出しを見られるようにする。
 *
 * nowは、「タームを終了」でまだ鳴る回が残っているか、一回きりのタームが範囲の途中かを判定する時刻。
 * 本物は端末の現在時刻を使うため既定値も同じにし、テストでは固定した時刻を渡せるようにする。
 * どちらの規則も本物と同じdomainの関数を通す。ここで書き写すと本物との食い違いに気付けない。
 */
class FakeScheduleStore(
    private val repository: AlarmRepository,
    private val now: () -> ZonedDateTime = { ZonedDateTime.now() },
) : ScheduleStore {

    /** 予約を入れ直した対象のid。呼ばれた順に並ぶ。 */
    val rescheduled = mutableListOf<Long>()

    /** 予約を取り消した対象のid。呼ばれた順に並ぶ。 */
    val cancelled = mutableListOf<Long>()

    /** 削除した対象のid。呼ばれた順に並ぶ。予約の取り消しは[cancelled]にも残る。 */
    val deleted = mutableListOf<Long>()

    override suspend fun add(schedule: AlarmSchedule): Long {
        val id = repository.add(withOneShotStartRule(null, schedule, now()))
        rescheduled += id
        return id
    }

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        val before = repository.getById(id)
        if (enabled && before != null) {
            repository.update(withOneShotStartRule(before, before.copy(enabled = true), now()))
        } else {
            repository.setEnabled(id, enabled)
        }
        if (enabled) rescheduled += id else cancelled += id
    }

    override suspend fun update(schedule: AlarmSchedule) {
        repository.update(withOneShotStartRule(repository.getById(schedule.id), schedule, now()))
        if (schedule.enabled) rescheduled += schedule.id else cancelled += schedule.id
    }

    override suspend fun delete(id: Long) {
        // 本物と同じく、予約と二度寝チェックの保存した時刻を消してから行を消す
        cancelled += id
        repository.setPendingWakeCheck(id, null)
        val schedule = repository.getById(id) ?: return
        repository.delete(schedule)
        deleted += id
    }

    override suspend fun endSession(id: Long, at: ZonedDateTime) {
        val ended = repository.endTodaySession(id, at, now()) ?: return
        if (ended.enabled) rescheduled += id else cancelled += id
    }
}
