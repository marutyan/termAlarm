package com.marutyan.termalarm.ui

import com.marutyan.termalarm.alarm.AlarmReservation
import com.marutyan.termalarm.alarm.AlarmScheduler
import com.marutyan.termalarm.alarm.ScheduleStore
import com.marutyan.termalarm.alarm.reservationsToCancelOnSave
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
 * 予約は持たないが、二度寝チェックの予約を取り消す場面では、本物と同じく保存した時刻（pendingWakeCheckAt）を消す。
 */
class TestScheduleStore(private val repository: AlarmRepository) : ScheduleStore {

    override suspend fun add(schedule: AlarmSchedule): Long =
        repository.add(withOneShotStartRule(null, schedule, ZonedDateTime.now()))

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        if (enabled) {
            repository.turnOn(id, ZonedDateTime.now())
        } else {
            repository.setEnabled(id, false)
            repository.setPendingWakeCheck(id, null)
        }
    }

    override suspend fun update(schedule: AlarmSchedule) {
        val before = repository.getById(schedule.id)
        val saved = withOneShotStartRule(before, schedule, ZonedDateTime.now())
        repository.update(saved)
        if (AlarmReservation.WAKE_CHECK in reservationsToCancelOnSave(before, saved)) {
            repository.setPendingWakeCheck(schedule.id, null)
        }
    }

    override suspend fun delete(id: Long) {
        repository.setPendingWakeCheck(id, null)
        val schedule = repository.getById(id) ?: return
        repository.delete(schedule)
    }

    override suspend fun endSession(id: Long, at: ZonedDateTime) {
        repository.endTodaySession(id, at, ZonedDateTime.now())
        if (AlarmReservation.WAKE_CHECK in AlarmScheduler.RESERVATIONS_CANCELLED_ON_SESSION_END) {
            repository.setPendingWakeCheck(id, null)
        }
    }
}
