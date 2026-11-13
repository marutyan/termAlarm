package com.marutyan.termalarm.alarm

import com.marutyan.termalarm.domain.AlarmSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * AlarmSchedulerが扱う予約の種類と、どの場面でどれを取り消すかを固定するテスト。
 * 予約そのものはAlarmManagerが相手で単体テストから触れないため、取り消す対象の決まりだけを押さえる。
 */
class AlarmReservationTest {

    @Test
    fun `次に鳴る回が無いときの取り消しは二度寝チェックを含まない`() {
        // 曜日なしタームは最後の回の停止でオフになる。その後にアプリの起動や時刻の変更で
        // 全予約を入れ直すと次に鳴る回が無いと判定されるが、そこで二度寝チェックまで消していた
        assertFalse(AlarmReservation.WAKE_CHECK in AlarmScheduler.RESERVATIONS_WITHOUT_NEXT)
        assertEquals(
            setOf(AlarmReservation.RINGING, AlarmReservation.UPCOMING),
            AlarmScheduler.RESERVATIONS_WITHOUT_NEXT,
        )
    }

    @Test
    fun `予約の種類とactionの対応は変わらない`() {
        // 既に端末へ入っている予約を取り消せるよう、actionは以前と同じ文字列のまま保つ
        assertEquals(null, AlarmReservation.RINGING.action)
        assertEquals("com.marutyan.termalarm.alarm.action.UPCOMING", AlarmReservation.UPCOMING.action)
        assertEquals("com.marutyan.termalarm.alarm.action.WAKE_CHECK", AlarmReservation.WAKE_CHECK.action)
    }

    // 保存の前後を表すターム。二度寝チェックは既定で有効にしておく
    private fun term(enabled: Boolean, wakeCheck: Boolean = true) = AlarmSchedule(
        id = 1,
        startMinutes = 7 * 60,
        endMinutes = 8 * 60,
        startIntervalMinutes = 15,
        endIntervalMinutes = 15,
        repeatDays = emptySet(),
        label = "",
        enabled = enabled,
        wakeCheck = wakeCheck,
    )

    private val all = setOf(AlarmReservation.RINGING, AlarmReservation.UPCOMING, AlarmReservation.WAKE_CHECK)

    @Test
    fun `オンのまま保存するなら何も取り消さず入れ直しに任せる`() {
        assertEquals(emptySet<AlarmReservation>(), reservationsToCancelOnSave(term(enabled = true), term(enabled = true)))
        assertEquals(emptySet<AlarmReservation>(), reservationsToCancelOnSave(null, term(enabled = true)))
    }

    @Test
    fun `保存でオンからオフにしたら二度寝チェックまですべて取り消す`() {
        assertEquals(all, reservationsToCancelOnSave(term(enabled = true), term(enabled = false)))
    }

    @Test
    fun `もともとオフのタームの保存では二度寝チェックを残す`() {
        // 曜日なしタームが最後の回で自動でオフになり、確認を待っている間に編集して保存した場合
        assertEquals(
            setOf(AlarmReservation.RINGING, AlarmReservation.UPCOMING),
            reservationsToCancelOnSave(term(enabled = false), term(enabled = false)),
        )
    }

    @Test
    fun `二度寝チェックを切った保存では確認を取り消す`() {
        val off = term(enabled = true, wakeCheck = false)
        assertEquals(setOf(AlarmReservation.WAKE_CHECK), reservationsToCancelOnSave(term(enabled = true), off))
        assertEquals(
            all,
            reservationsToCancelOnSave(term(enabled = false), term(enabled = false, wakeCheck = false)),
        )
    }

    @Test
    fun `タームを終了したら二度寝チェックを取り消す`() {
        assertEquals(setOf(AlarmReservation.WAKE_CHECK), AlarmScheduler.RESERVATIONS_CANCELLED_ON_SESSION_END)
    }
}
