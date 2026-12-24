package com.marutyan.termalarm.data

import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.scheduleAfterSessionEnd
import com.marutyan.termalarm.domain.scheduleWhenEnabled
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

    // 保存されている最新の1件を読む。画面が持つ古い内容ではなくDBの値で判断したいときに使う。消されていればnullを返す
    suspend fun getById(id: Long): AlarmSchedule? = dao.getById(id)?.toDomain()

    // 新規追加。渡されたscheduleのidは無視され、自動採番された新しいidが返る
    suspend fun add(schedule: AlarmSchedule): Long = dao.insert(schedule.toEntity())

    // タームの設定を保存する。二度寝チェックの予約時刻(pendingWakeCheckAt)は渡された値を使わず、保存済みの値を残す
    suspend fun update(schedule: AlarmSchedule) = dao.updateKeepingPendingWakeCheck(schedule.toEntity())

    // タームを消す。予約の取り消しは含まないため、画面からはScheduleStoreを通す
    suspend fun delete(schedule: AlarmSchedule) = dao.delete(schedule.toEntity())

    // 有効のフラグだけを書く。オンにするときの「今日を飛ばす」規則は[turnOn]が受け持つ
    suspend fun setEnabled(id: Long, enabled: Boolean) = dao.setEnabled(id, enabled)

    // 予約中の二度寝チェックの時刻（epoch milli）を保存する。予約を取り消した、または鳴った後はnullを渡す
    suspend fun setPendingWakeCheck(id: Long, atMillis: Long?) = dao.setPendingWakeCheck(id, atMillis)

    /**
     * タームをオンにして保存する。規則は[scheduleWhenEnabled]が持ち、ここは読み込みと保存だけを行う。
     * 一回きりのタームを範囲の途中でオンにして今日を飛ばすときだけ、行全体を書く。
     * それ以外は有効のフラグだけを書く。行全体を読んで書き戻すと、その間に入った別の書き込みを上書きしうるため。
     * 保存した後のタームを返す。対象idのアラームが存在しない場合は何もせずnullを返す。
     */
    suspend fun turnOn(id: Long, now: ZonedDateTime): AlarmSchedule? {
        val before = getById(id) ?: return null
        val enabled = scheduleWhenEnabled(before, now)
        if (enabled.skippedSessionStart != before.skippedSessionStart) update(enabled) else setEnabled(id, true)
        return enabled
    }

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
