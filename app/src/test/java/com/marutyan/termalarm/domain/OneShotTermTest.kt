package com.marutyan.termalarm.domain

import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 曜日を指定していないターム（一回きり）のふるまいを確かめるテスト。
 *
 * 期待する動き。オンにしたら、今日のその時刻がまだ来ていなければ今日、
 * 過ぎていれば翌日に鳴る。鳴り終わったら自分でオフになる。
 * 曜日を指定していればその曜日ごとに繰り返し、勝手にオフにはならない。
 */
class OneShotTermTest {

    private val zone: ZoneId = ZoneId.of("Asia/Tokyo")

    // 18:55から19:10まで5分ごと。曜日は指定しない
    private fun oneShot(enabled: Boolean = true, skipped: java.time.LocalDate? = null) = AlarmSchedule(
        id = 1,
        startMinutes = 18 * 60 + 55,
        endMinutes = 19 * 60 + 10,
        startIntervalMinutes = 5,
        endIntervalMinutes = 5,
        repeatDays = emptySet(),
        label = "",
        enabled = enabled,
        skippedSessionStart = skipped,
    )

    private fun at(hour: Int, minute: Int) =
        ZonedDateTime.of(2026, 9, 14, hour, minute, 0, 0, zone)

    @Test
    fun `開始前なら今日のその時刻に鳴る`() {
        val next = nextTrigger(oneShot(), at(18, 0))
        assertEquals(at(18, 55), next)
    }

    @Test
    fun `終わったあとは翌日のその時刻に鳴る`() {
        val next = nextTrigger(oneShot(), at(19, 30))
        assertEquals(at(18, 55).plusDays(1), next)
    }

    @Test
    fun `オフなら次の鳴動は無い`() {
        assertNull(nextTrigger(oneShot(enabled = false), at(18, 0)))
    }

    @Test
    fun `開始前はまだ鳴り終わっていない`() {
        assertFalse(isOneShotSessionFinished(oneShot(), at(18, 0)))
    }

    @Test
    fun `途中はまだ鳴り終わっていない`() {
        assertFalse(isOneShotSessionFinished(oneShot(), at(19, 0)))
    }

    @Test
    fun `最後の回を過ぎたら鳴り終わっている`() {
        assertTrue(isOneShotSessionFinished(oneShot(), at(19, 30)))
    }

    @Test
    fun `今日のぶんを終了させたら鳴り終わっている`() {
        val skipped = oneShot(skipped = at(19, 0).toLocalDate())
        assertTrue(isOneShotSessionFinished(skipped, at(19, 0)))
    }

    @Test
    fun `途中でタームを終了させたら今日のぶんを飛ばしてオフになる`() {
        val ended = scheduleAfterSessionEnd(oneShot(), at = at(19, 0), now = at(19, 0))
        assertEquals(at(19, 0).toLocalDate(), ended.skippedSessionStart)
        assertFalse(ended.enabled)
    }

    @Test
    fun `曜日を指定したタームを終了させてもオンのまま来週に鳴る`() {
        val weekly = oneShot().copy(repeatDays = setOf(DayOfWeek.MONDAY))
        val ended = scheduleAfterSessionEnd(weekly, at = at(19, 0), now = at(19, 0))
        assertEquals(at(19, 0).toLocalDate(), ended.skippedSessionStart)
        assertTrue(ended.enabled)
        // 2026-09-14は月曜。翌週の月曜に鳴る
        assertEquals(at(18, 55).plusDays(7), nextTrigger(ended, at(19, 0)))
    }

    @Test
    fun `終了させるセッションはatで決まり、オフにするかはnowで決まる`() {
        // 開始前の18:00に、まだ始まっていない今日のぶんを終了させる。今日のぶんを飛ばすので、
        // 18:00の時点で次に鳴るのは翌日。曜日なしタームはもう鳴る回が無くオフになる
        val ended = scheduleAfterSessionEnd(oneShot(), at = at(18, 0), now = at(18, 0))
        assertEquals(at(18, 0).toLocalDate(), ended.skippedSessionStart)
        assertFalse(ended.enabled)

        // 前日のセッションを指すatを渡しても、今日のぶんが残っていればオンのまま
        val endedYesterday = scheduleAfterSessionEnd(oneShot(), at = at(19, 0).minusDays(1), now = at(18, 0))
        assertEquals(at(19, 0).minusDays(1).toLocalDate(), endedYesterday.skippedSessionStart)
        assertTrue(endedYesterday.enabled)
    }

    @Test
    fun `曜日を指定したタームは勝手にオフにならない`() {
        val weekly = oneShot().copy(repeatDays = setOf(DayOfWeek.MONDAY))
        assertFalse(isOneShotSessionFinished(weekly, at(19, 30)))
        // 2026-09-14は月曜。翌週の月曜に鳴る
        assertEquals(at(18, 55).plusDays(7), nextTrigger(weekly, at(19, 30)))
    }
    // --- 範囲の途中で作った・オンにした一回きりのタームは翌日から鳴らす ---

    @Test
    fun `開始の直前に作ったら今日から鳴る`() {
        val created = skipOngoingOneShotSession(oneShot(), at(18, 54).plusSeconds(59))
        assertNull(created.skippedSessionStart)
        assertEquals(at(18, 55), nextTrigger(created, at(18, 54).plusSeconds(59)))
    }

    @Test
    fun `開始ちょうどに作ったら翌日から鳴る`() {
        val created = skipOngoingOneShotSession(oneShot(), at(18, 55))
        assertEquals(at(18, 55).toLocalDate(), created.skippedSessionStart)
        assertEquals(at(18, 55).plusDays(1), nextTrigger(created, at(18, 55)))
    }

    @Test
    fun `範囲の途中で作ったら翌日から鳴り、まだ鳴り終わった扱いにならない`() {
        val created = skipOngoingOneShotSession(oneShot(), at(19, 0))
        assertEquals(at(19, 0).toLocalDate(), created.skippedSessionStart)
        assertEquals(at(18, 55).plusDays(1), nextTrigger(created, at(19, 0)))
        // 翌日の1回目を止めた時点では、まだその日の回が残っている
        assertFalse(isOneShotSessionFinished(created, at(18, 55).plusDays(1)))
    }

    @Test
    fun `終了ちょうどと終了の後は変えずに翌日から鳴る`() {
        val atEnd = skipOngoingOneShotSession(oneShot(), at(19, 10))
        assertNull(atEnd.skippedSessionStart)
        assertEquals(at(18, 55).plusDays(1), nextTrigger(atEnd, at(19, 10)))

        val afterEnd = skipOngoingOneShotSession(oneShot(), at(19, 30))
        assertNull(afterEnd.skippedSessionStart)
        assertEquals(at(18, 55).plusDays(1), nextTrigger(afterEnd, at(19, 30)))
    }

    @Test
    fun `日をまたぐ範囲では日付が変わった後の途中でも前日のセッションを飛ばす`() {
        // 23:00から翌1:00まで30分ごと。2026-09-14(月)の夜に始まるセッション
        val overnight = oneShot().copy(startMinutes = 23 * 60, endMinutes = 60, startIntervalMinutes = 30, endIntervalMinutes = 30)
        val monday = at(0, 0).toLocalDate()

        val beforeStart = skipOngoingOneShotSession(overnight, at(22, 59))
        assertNull(beforeStart.skippedSessionStart)

        val atStart = skipOngoingOneShotSession(overnight, at(23, 0))
        assertEquals(monday, atStart.skippedSessionStart)

        val afterMidnight = skipOngoingOneShotSession(overnight, at(0, 30).plusDays(1))
        assertEquals(monday, afterMidnight.skippedSessionStart)
        assertEquals(at(23, 0).plusDays(1), nextTrigger(afterMidnight, at(0, 30).plusDays(1)))

        val atEnd = skipOngoingOneShotSession(overnight, at(1, 0).plusDays(1))
        assertNull(atEnd.skippedSessionStart)
    }

    @Test
    fun `曜日を指定したタームとオフのタームは範囲の途中でも変えない`() {
        val weekly = oneShot().copy(repeatDays = setOf(DayOfWeek.MONDAY))
        assertEquals(weekly, skipOngoingOneShotSession(weekly, at(19, 0)))
        assertEquals(oneShot(enabled = false), skipOngoingOneShotSession(oneShot(enabled = false), at(19, 0)))
    }

    @Test
    fun `新規作成とオフからオンと時刻の変更では翌日からにする`() {
        val now = at(19, 0)
        val today = now.toLocalDate()
        assertEquals(today, withOneShotStartRule(null, oneShot(), now).skippedSessionStart)
        assertEquals(today, withOneShotStartRule(oneShot(enabled = false), oneShot(), now).skippedSessionStart)
        val moved = oneShot().copy(endMinutes = 19 * 60 + 20)
        assertEquals(today, withOneShotStartRule(oneShot(), moved, now).skippedSessionStart)
    }

    @Test
    fun `曜日を外して一回きりにした保存では翌日からにする`() {
        val now = at(19, 0)
        val weekly = oneShot().copy(repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY))
        val edited = withOneShotStartRule(weekly, oneShot(), now)
        assertEquals(now.toLocalDate(), edited.skippedSessionStart)
        assertEquals(at(18, 55).plusDays(1), nextTrigger(edited, now))
        // 範囲の外で外した場合は、今日の回が残っていないので変えない
        assertNull(withOneShotStartRule(weekly, oneShot(), at(19, 30)).skippedSessionStart)
    }

    @Test
    fun `曜日を付け替えるだけの保存では鳴っている今日の分を止めない`() {
        val weekly = oneShot().copy(repeatDays = setOf(DayOfWeek.MONDAY))
        val more = weekly.copy(repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
        assertEquals(more, withOneShotStartRule(weekly, more, at(19, 0)))
    }

    @Test
    fun `オンのまま時刻以外を変えた保存では鳴っている今日の分を止めない`() {
        val now = at(19, 0)
        val relabeled = oneShot().copy(label = "朝")
        assertEquals(relabeled, withOneShotStartRule(oneShot(), relabeled, now))
        val reInterval = oneShot().copy(startIntervalMinutes = 3, endIntervalMinutes = 3)
        assertNull(withOneShotStartRule(oneShot(), reInterval, now).skippedSessionStart)
    }

    // --- 止めたときに鳴り終わりを判定するか ---

    @Test
    fun `範囲の途中で時刻を変えて今日を飛ばしたタームは、鳴っていた回を止めてもオフにならない`() {
        // 19:00の回が鳴っている間に終了時刻を19:20へ変えて保存した。規則で今日のセッションが飛ばされる
        val edited = withOneShotStartRule(oneShot(), oneShot().copy(endMinutes = 19 * 60 + 20), at(19, 0))
        assertEquals(at(19, 0).toLocalDate(), edited.skippedSessionStart)
        // 鳴り終わりの判定にかけると「次の回が別のセッション」でオフになり、翌日も鳴らなくなる
        assertTrue(isOneShotSessionFinished(edited, at(19, 1)))
        // だから判定にかけない。オンのまま翌日の1回目が次の回になる
        assertFalse(shouldCheckOneShotFinishedOnStop(edited, at(19, 0), isWakeCheck = false))
        assertEquals(at(18, 55).plusDays(1), nextTrigger(edited, at(19, 1)))
    }

    @Test
    fun `範囲の途中でオフからオンにしたタームも、鳴っていた回を止めてオフにならない`() {
        val enabled = scheduleWhenEnabled(oneShot(enabled = false), at(19, 0))
        assertTrue(enabled.enabled)
        assertEquals(at(19, 0).toLocalDate(), enabled.skippedSessionStart)
        assertFalse(shouldCheckOneShotFinishedOnStop(enabled, at(19, 0), isWakeCheck = false))
    }

    @Test
    fun `範囲の外でオンにしたときは今日を飛ばさない`() {
        val enabled = scheduleWhenEnabled(oneShot(enabled = false), at(18, 0))
        assertEquals(oneShot(), enabled)
    }

    @Test
    fun `二度寝チェックを止めたときは鳴り終わりを判定しない`() {
        // 自動でオフになった後、確認の前に利用者がオンへ戻した。確認を止めてもまたオフにしない
        assertFalse(shouldCheckOneShotFinishedOnStop(oneShot(), at(19, 15), isWakeCheck = true))
    }

    @Test
    fun `飛ばす印の無いセッションの回を止めたときは鳴り終わりを判定する`() {
        assertTrue(shouldCheckOneShotFinishedOnStop(oneShot(), at(19, 10), isWakeCheck = false))
        // 前日を飛ばす印が残っていても、今日の回なら判定する
        val skippedYesterday = oneShot(skipped = at(19, 0).minusDays(1).toLocalDate())
        assertTrue(shouldCheckOneShotFinishedOnStop(skippedYesterday, at(19, 10), isWakeCheck = false))
    }
}
