package com.marutyan.termalarm.alarm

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
}
