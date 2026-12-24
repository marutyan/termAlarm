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
 * どの予約を取り消すか、保存する内容をどう変えるかは、本物と同じ関数（[reservationsToCancelOnSave]、
 * AlarmRepositoryのturnOn・endTodaySession、domainの[withOneShotStartRule]）を通す。
 * ここで書き写すと本物との食い違いに気付けない。二度寝チェックを取り消したときは、本物と同じく保存した時刻も消す。
 *
 * nowは、「タームを終了」でまだ鳴る回が残っているか、一回きりのタームが範囲の途中かを判定する時刻。
 * 本物は端末の現在時刻を使うため既定値も同じにし、テストでは固定した時刻を渡せるようにする。
 */
class FakeScheduleStore(
    private val repository: AlarmRepository,
    private val now: () -> ZonedDateTime = { ZonedDateTime.now() },
) : ScheduleStore {

    /** 1回の取り消しで消した予約の種類。 */
    internal data class Cancellation(val id: Long, val reservations: Set<AlarmReservation>)

    /** 予約を入れ直した対象のid。呼ばれた順に並ぶ。 */
    val rescheduled = mutableListOf<Long>()

    /** 予約の取り消し。呼ばれた順に並ぶ。 */
    internal val cancellations = mutableListOf<Cancellation>()

    /** 予約を取り消した対象のid。呼ばれた順に並ぶ。 */
    val cancelled: List<Long> get() = cancellations.map { it.id }

    /** 削除した対象のid。呼ばれた順に並ぶ。予約の取り消しは[cancellations]にも残る。 */
    val deleted = mutableListOf<Long>()

    override suspend fun add(schedule: AlarmSchedule): Long {
        val id = repository.add(withOneShotStartRule(null, schedule, now()))
        rescheduled += id
        return id
    }

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        if (enabled) {
            repository.turnOn(id, now())
            rescheduled += id
        } else {
            repository.setEnabled(id, false)
            cancel(id, AlarmReservation.entries.toSet())
        }
    }

    override suspend fun update(schedule: AlarmSchedule) {
        val before = repository.getById(schedule.id)
        repository.update(withOneShotStartRule(before, schedule, now()))
        cancel(schedule.id, reservationsToCancelOnSave(before, schedule))
        if (schedule.enabled) rescheduled += schedule.id
    }

    override suspend fun delete(id: Long) {
        // 本物と同じく、予約と二度寝チェックの保存した時刻を消してから行を消す
        cancel(id, AlarmReservation.entries.toSet())
        val schedule = repository.getById(id) ?: return
        repository.delete(schedule)
        deleted += id
    }

    override suspend fun endSession(id: Long, at: ZonedDateTime) {
        val ended = repository.endTodaySession(id, at, now()) ?: return
        cancel(id, AlarmScheduler.RESERVATIONS_CANCELLED_ON_SESSION_END)
        // 本物はオフになったタームの次回を入れ直すとき、次の回が無いので鳴動と事前通知を取り消す
        if (ended.enabled) rescheduled += id else cancel(id, AlarmScheduler.RESERVATIONS_WITHOUT_NEXT)
    }

    // 取り消しを記録する。本物と同じく、二度寝チェックを取り消すときは保存した時刻も消す。何も取り消さないときは記録しない
    private suspend fun cancel(id: Long, reservations: Set<AlarmReservation>) {
        if (reservations.isEmpty()) return
        cancellations += Cancellation(id, reservations)
        if (AlarmReservation.WAKE_CHECK in reservations) repository.setPendingWakeCheck(id, null)
    }
}
