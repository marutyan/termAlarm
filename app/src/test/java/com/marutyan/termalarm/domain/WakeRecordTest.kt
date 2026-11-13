package com.marutyan.termalarm.domain

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val TOKYO = ZoneId.of("Asia/Tokyo")

// 進行中の判定のテストで使うセッションの開始日
private val SESSION_DATE: LocalDate = LocalDate.of(2026, 9, 13)

class WakeRecordTest {

    @Test
    fun `全部AUTO_SILENCEDのセッションで起床とみなした回がnullになる`() {
        val today = LocalDate.of(2026, 9, 13)
        val rangeStart = ZonedDateTime.of(today, java.time.LocalTime.of(7, 0), TOKYO)
        val session = SessionRecord(
            alarmId = 1L,
            sessionStart = today,
            rangeStartAt = rangeStart,
            rings = listOf(
                RingRecord(
                    scheduledAt = rangeStart,
                    stoppedAt = null,
                    stopMethod = StopMethod.AUTO_SILENCED,
                    occurrenceIndex = 0,
                ),
                RingRecord(
                    scheduledAt = rangeStart.plusMinutes(5),
                    stoppedAt = null,
                    stopMethod = StopMethod.AUTO_SILENCED,
                    occurrenceIndex = 1,
                ),
            ),
        )

        assertNull(wakeOccurrence(session))
        assertNull(wakeDurationMinutes(session))
    }

    @Test
    fun `途中で止めた後に放置した回が続く場合は起床なしになる`() {
        val today = LocalDate.of(2026, 9, 13)
        val rangeStart = ZonedDateTime.of(today, java.time.LocalTime.of(7, 0), TOKYO)
        val session = SessionRecord(
            alarmId = 1L,
            sessionStart = today,
            rangeStartAt = rangeStart,
            rings = listOf(
                RingRecord(
                    scheduledAt = rangeStart,
                    stoppedAt = rangeStart.plusMinutes(1),
                    stopMethod = StopMethod.CHALLENGE,
                    occurrenceIndex = 0,
                ),
                RingRecord(
                    scheduledAt = rangeStart.plusMinutes(5),
                    stoppedAt = rangeStart.plusMinutes(6),
                    stopMethod = StopMethod.TAP,
                    occurrenceIndex = 1,
                ),
                RingRecord(
                    scheduledAt = rangeStart.plusMinutes(10),
                    stoppedAt = null,
                    stopMethod = StopMethod.AUTO_SILENCED,
                    occurrenceIndex = 2,
                ),
                RingRecord(
                    scheduledAt = rangeStart.plusMinutes(15),
                    stoppedAt = null,
                    stopMethod = StopMethod.AUTO_SILENCED,
                    occurrenceIndex = 3,
                ),
            ),
        )

        // 2回目で止めた後、3回目と4回目を放置している。止めた後にまた寝ていたので起床とはみなさない
        assertNull(wakeOccurrence(session))
        assertNull(wakeDurationMinutes(session))
    }

    @Test
    fun `途中で放置しても最後の回を止めていればその回が起床とみなした回になる`() {
        val today = LocalDate.of(2026, 9, 13)
        val rangeStart = ZonedDateTime.of(today, java.time.LocalTime.of(7, 0), TOKYO)
        val session = SessionRecord(
            alarmId = 1L,
            sessionStart = today,
            rangeStartAt = rangeStart,
            rings = listOf(
                RingRecord(rangeStart, null, StopMethod.AUTO_SILENCED, 0),
                RingRecord(rangeStart.plusMinutes(5), rangeStart.plusMinutes(6), StopMethod.TAP, 1),
                RingRecord(rangeStart.plusMinutes(10), null, StopMethod.AUTO_SILENCED, 2),
                RingRecord(rangeStart.plusMinutes(15), rangeStart.plusMinutes(17), StopMethod.CHALLENGE, 3),
            ),
        )

        assertEquals(4, wakeOccurrence(session))
        // 7:00から7:17までの所要時間は17分
        assertEquals(17L, wakeDurationMinutes(session))
    }

    @Test
    fun `範囲の終了時刻より前はタームがオンなら進行中で、オフやタームが分からなければ進行中ではない`() {
        val schedule = schedule(startMinutes = 7 * 60, endMinutes = 9 * 60)
        val session = sessionOf(lastRecordedIndex = 1)

        assertTrue(isSessionOngoing(session, schedule, todayAt(8, 59), ringingSession = null))
        // 範囲の途中でスイッチを切ったら、この先鳴らないので進行中ではない
        assertFalse(isSessionOngoing(session, schedule.copy(enabled = false), todayAt(8, 59), ringingSession = null))
        // タームが削除されて分からない場合は進行中ではないとみなす
        assertFalse(isSessionOngoing(session, null, todayAt(8, 0), ringingSession = null))
    }

    @Test
    fun `範囲の終了時刻以降はそのセッションの回が鳴っているときだけ進行中`() {
        val schedule = schedule(startMinutes = 7 * 60, endMinutes = 9 * 60)
        // 最後の回（occurrenceIndex 24）の記録はまだ無い
        val session = sessionOf(lastRecordedIndex = 3)

        assertTrue(isSessionOngoing(session, schedule, todayAt(9, 30), RingingSession(1L, SESSION_DATE)))
        // 鳴っていなければ、最後の回の記録が無くても進行中ではない
        assertFalse(isSessionOngoing(session, schedule, todayAt(9, 0), ringingSession = null))
        // 別のタームが鳴っていても、進行中にならない
        assertFalse(isSessionOngoing(session, schedule, todayAt(9, 30), RingingSession(2L, SESSION_DATE)))
        // 同じタームの別の日のセッションが鳴っていても、進行中にならない
        assertFalse(isSessionOngoing(session, schedule, todayAt(9, 30), RingingSession(1L, SESSION_DATE.plusDays(1))))
    }

    @Test
    fun `タームを終了したセッションは範囲の途中でも進行中ではない`() {
        val schedule = schedule(startMinutes = 7 * 60, endMinutes = 9 * 60).copy(skippedSessionStart = SESSION_DATE)

        assertFalse(isSessionOngoing(sessionOf(lastRecordedIndex = 3), schedule, todayAt(7, 30), ringingSession = null))
        // 別の日のセッションを終了していても、この日の判定には関係しない
        val otherDaySkipped = schedule.copy(skippedSessionStart = SESSION_DATE.minusDays(1))
        assertTrue(isSessionOngoing(sessionOf(lastRecordedIndex = 3), otherDaySkipped, todayAt(7, 30), ringingSession = null))
    }

    @Test
    fun `前日にタームを終了した後、翌日も終了して記録が上書きされても前日は進行中に戻らない`() {
        // 翌日（09-14）の7:30に終了したので、skippedSessionStartは09-14に上書きされている
        val schedule = schedule(startMinutes = 7 * 60, endMinutes = 9 * 60).copy(skippedSessionStart = SESSION_DATE.plusDays(1))

        assertFalse(isSessionOngoing(sessionOf(lastRecordedIndex = 3), schedule, todayAt(7, 30).plusDays(1), ringingSession = null))
    }

    @Test
    fun `最後まで記録した後に間隔を短くして回数が増えても進行中にならない`() {
        // 5分おき（25回）で最後の回まで記録した後に、1分おき（121回）へ変えた
        val shortened = schedule(startMinutes = 7 * 60, endMinutes = 9 * 60)
            .copy(startIntervalMinutes = 1, endIntervalMinutes = 1)

        assertFalse(isSessionOngoing(sessionOf(lastRecordedIndex = 24), shortened, todayAt(9, 0), ringingSession = null))
    }

    // 2026-09-13の指定時刻
    private fun todayAt(hour: Int, minute: Int): ZonedDateTime =
        ZonedDateTime.of(SESSION_DATE, java.time.LocalTime.of(hour, minute), TOKYO)

    // 7:00から5分おきに、occurrenceIndex 0からlastRecordedIndexまでを押して止めたセッション
    private fun sessionOf(lastRecordedIndex: Int): SessionRecord {
        val rangeStart = todayAt(7, 0)
        return SessionRecord(
            alarmId = 1L,
            sessionStart = SESSION_DATE,
            rangeStartAt = rangeStart,
            rings = (0..lastRecordedIndex).map { index ->
                val scheduled = rangeStart.plusMinutes(5L * index)
                RingRecord(scheduled, scheduled.plusMinutes(1), StopMethod.TAP, index)
            },
        )
    }

    @Test
    fun `日をまたぐタームの範囲は翌日の終了時刻で終わる`() {
        val start = LocalDate.of(2026, 9, 13)
        val schedule = schedule(startMinutes = 23 * 60, endMinutes = 60)
        val session = SessionRecord(
            alarmId = 1L,
            sessionStart = start,
            rangeStartAt = ZonedDateTime.of(start, java.time.LocalTime.of(23, 0), TOKYO),
            rings = emptyList(),
        )

        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 9, 14), java.time.LocalTime.of(1, 0), TOKYO),
            sessionRangeEndAt(schedule, start, TOKYO),
        )
        assertTrue(isSessionOngoing(session, schedule, ZonedDateTime.of(LocalDate.of(2026, 9, 14), java.time.LocalTime.of(0, 30), TOKYO), ringingSession = null))
    }

    // 範囲だけを指定したターム。ほかの項目は判定に使わない
    private fun schedule(startMinutes: Int, endMinutes: Int) = AlarmSchedule(
        id = 1L,
        startMinutes = startMinutes,
        endMinutes = endMinutes,
        startIntervalMinutes = 5,
        endIntervalMinutes = 5,
        repeatDays = emptySet(),
        label = "",
        enabled = true,
    )

    @Test
    fun `平均から起床とみなした回が無いセッションが除かれる`() {
        val today = LocalDate.of(2026, 9, 13)
        val rangeStart = ZonedDateTime.of(today, java.time.LocalTime.of(7, 0), TOKYO)

        // セッション1: 2回目で起床、所要10分
        val session1 = SessionRecord(
            alarmId = 1L,
            sessionStart = today,
            rangeStartAt = rangeStart,
            rings = listOf(
                RingRecord(rangeStart, rangeStart.plusMinutes(1), StopMethod.CHALLENGE, 0),
                RingRecord(rangeStart.plusMinutes(5), rangeStart.plusMinutes(10), StopMethod.CHALLENGE, 1),
            ),
        )

        // セッション2: 4回目で起床、所要20分
        val session2 = SessionRecord(
            alarmId = 1L,
            sessionStart = today.plusDays(1),
            rangeStartAt = rangeStart.plusDays(1),
            rings = listOf(
                RingRecord(rangeStart.plusDays(1), rangeStart.plusDays(1).plusMinutes(1), StopMethod.CHALLENGE, 0),
                RingRecord(rangeStart.plusDays(1).plusMinutes(5), rangeStart.plusDays(1).plusMinutes(6), StopMethod.CHALLENGE, 1),
                RingRecord(rangeStart.plusDays(1).plusMinutes(10), rangeStart.plusDays(1).plusMinutes(11), StopMethod.CHALLENGE, 2),
                RingRecord(rangeStart.plusDays(1).plusMinutes(15), rangeStart.plusDays(1).plusMinutes(20), StopMethod.TAP, 3),
            ),
        )

        // セッション3: 全部 AUTO_SILENCED（起床とみなした回なし -> 平均から除外されるべき）
        val session3 = SessionRecord(
            alarmId = 1L,
            sessionStart = today.plusDays(2),
            rangeStartAt = rangeStart.plusDays(2),
            rings = listOf(
                RingRecord(rangeStart.plusDays(2), null, StopMethod.AUTO_SILENCED, 0),
                RingRecord(rangeStart.plusDays(2).plusMinutes(5), null, StopMethod.AUTO_SILENCED, 1),
            ),
        )

        // セッション4: 鳴動記録0件（除外されるべき）
        val session4 = SessionRecord(
            alarmId = 1L,
            sessionStart = today.plusDays(3),
            rangeStartAt = rangeStart.plusDays(3),
            rings = emptyList(),
        )

        val sessions = listOf(session1, session2, session3, session4)

        // 手計算:
        // 有効セッション: session1 (回数=2, 分数=10), session2 (回数=4, 分数=20)
        // 平均回数: (2 + 4) / 2 = 3.0
        // 平均分数: (10 + 20) / 2 = 15.0
        val averages = averageWakeMetrics(sessions)
        assertEquals(3.0, averages?.averageOccurrence ?: 0.0, 0.0001)
        assertEquals(15.0, averages?.averageDurationMinutes ?: 0.0, 0.0001)

        // 起床実績が1件も無い場合は null を返す
        assertNull(averageWakeMetrics(listOf(session3, session4)))
    }
}
