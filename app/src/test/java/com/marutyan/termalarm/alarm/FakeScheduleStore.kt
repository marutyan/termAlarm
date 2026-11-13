package com.marutyan.termalarm.alarm

import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import java.time.ZonedDateTime

/**
 * テスト用の[ScheduleStore]。保存は本物のRepositoryへ通し、予約の操作は記録だけ残す。
 *
 * 「保存はされるが予約が入っていない」という不具合が繰り返し起きたため、
 * テストから予約の呼び出しを見られるようにする。
 *
 * nowは「タームを終了」でまだ鳴る回が残っているかを判定する時刻。本物は端末の現在時刻を使うため既定値も同じにし、
 * テストでは固定した時刻を渡せるようにする。
 */
class FakeScheduleStore(
    private val repository: AlarmRepository,
    private val now: () -> ZonedDateTime = { ZonedDateTime.now() },
) : ScheduleStore {

    /** 予約を入れ直した対象のid。呼ばれた順に並ぶ。 */
    val rescheduled = mutableListOf<Long>()

    /** 予約を取り消した対象のid。呼ばれた順に並ぶ。 */
    val cancelled = mutableListOf<Long>()

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        repository.setEnabled(id, enabled)
        if (enabled) rescheduled += id else cancelled += id
    }

    override suspend fun update(schedule: AlarmSchedule) {
        repository.update(schedule)
        if (schedule.enabled) rescheduled += schedule.id else cancelled += schedule.id
    }

    override suspend fun endSession(id: Long, at: ZonedDateTime) {
        // 終了とオフの規則は本物と同じ関数を通す。ここで書き写すと本物との食い違いに気付けない
        val ended = repository.endTodaySession(id, at, now()) ?: return
        if (ended.enabled) rescheduled += id else cancelled += id
    }
}
