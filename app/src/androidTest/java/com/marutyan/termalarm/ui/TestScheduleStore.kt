package com.marutyan.termalarm.ui

import com.marutyan.termalarm.alarm.ScheduleStore
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.withOneShotStartRule
import java.time.ZonedDateTime

/**
 * 計測テスト用の[ScheduleStore]。保存はテストが作ったインメモリのRepositoryへ通し、AlarmManagerには触れない。
 *
 * 本物(AlarmSchedulerStore)はアプリ本体のDBを読み書きし、端末に本物の予約も残す。
 * それを渡すと、テストのDBに保存されたことを確かめられず、端末も汚れる。
 * 保存の規則は書き写さず、本物と同じdomainとRepositoryの関数を通す。食い違いに気付けなくなるため。
 */
class TestScheduleStore(private val repository: AlarmRepository) : ScheduleStore {

    override suspend fun add(schedule: AlarmSchedule): Long =
        repository.add(withOneShotStartRule(null, schedule, ZonedDateTime.now()))

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        val before = repository.getById(id)
        if (enabled && before != null) {
            repository.update(withOneShotStartRule(before, before.copy(enabled = true), ZonedDateTime.now()))
        } else {
            repository.setEnabled(id, enabled)
        }
    }

    override suspend fun update(schedule: AlarmSchedule) {
        repository.update(withOneShotStartRule(repository.getById(schedule.id), schedule, ZonedDateTime.now()))
    }

    override suspend fun delete(id: Long) {
        // 本物と同じく、二度寝チェックの保存した時刻を消してから行を消す
        repository.setPendingWakeCheck(id, null)
        val schedule = repository.getById(id) ?: return
        repository.delete(schedule)
    }

    override suspend fun endSession(id: Long, at: ZonedDateTime) {
        repository.endTodaySession(id, at, ZonedDateTime.now())
    }
}
