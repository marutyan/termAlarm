package com.marutyan.termalarm.alarm

import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.ChallengeTiming
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 鳴動の切り替えと停止の順序、止まった回の記録に書く値を確かめるテスト。
 *
 * 鳴動中に次の回が届いたときに前の回が鳴り続ける、記録から落ちる、
 * 準備の遅れた前の回が後の回を上書きする、記録の書き込み中にサービスを畳む、
 * 引き継いだ後の回の時刻で前の回を記録する、という不具合が戻らないようにする。
 */
class RingingSessionTest {

    private val zone: ZoneId = ZoneId.of("Asia/Tokyo")

    // 2026-09-14は月曜
    private fun millisAt(hour: Int, minute: Int, day: Int = 14): Long =
        ZonedDateTime.of(2026, 9, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun occurrence(id: Long, hour: Int, minute: Int, day: Int = 14) =
        RingingOccurrence(alarmId = id, triggerAtMillis = millisAt(hour, minute, day), isWakeCheck = false)

    // 7:00から9:00まで5分ごと（全25回）
    private fun morningTerm(challengeTiming: ChallengeTiming = ChallengeTiming.NEVER) = AlarmSchedule(
        id = 1,
        startMinutes = 7 * 60,
        endMinutes = 9 * 60,
        startIntervalMinutes = 5,
        endIntervalMinutes = 5,
        repeatDays = setOf(DayOfWeek.MONDAY),
        label = "",
        enabled = true,
        challengeTiming = challengeTiming,
    )

    // 23:00から翌1:00まで30分ごと（23:00 23:30 0:00 0:30 1:00 の5回）
    private fun nightTerm() = AlarmSchedule(
        id = 2,
        startMinutes = 23 * 60,
        endMinutes = 1 * 60,
        startIntervalMinutes = 30,
        endIntervalMinutes = 30,
        repeatDays = emptySet(),
        label = "",
        enabled = true,
        challengeTiming = ChallengeTiming.NEVER,
    )

    @Test
    fun `同じタームの次の回が鳴動中に届くと前の回を押し出して返す`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 7, 0))

        val started = tracker.start(occurrence(1, 7, 5))

        assertEquals(occurrence(1, 7, 0), started.replaced)
        assertEquals(occurrence(1, 7, 5), tracker.current.value)
    }

    @Test
    fun `別のタームが鳴動中に届いても前の回を押し出して返す`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 7, 0))

        val started = tracker.start(occurrence(2, 7, 0))

        assertEquals(occurrence(1, 7, 0), started.replaced)
    }

    @Test
    fun `鳴っていないときに始めた回は何も押し出さない`() {
        assertNull(RingingSessionTracker().start(occurrence(1, 7, 0)).replaced)
    }

    @Test
    fun `準備の間に次の回が始まると前の回の番号は現在ではなくなる`() {
        val tracker = RingingSessionTracker()
        val first = tracker.start(occurrence(1, 7, 0))
        val second = tracker.start(occurrence(2, 7, 0))

        assertFalse(tracker.isCurrent(first.token))
        assertTrue(tracker.isCurrent(second.token))
    }

    @Test
    fun `同じ回が2度届いても前に届いた方の番号は現在ではなくなる`() {
        val tracker = RingingSessionTracker()
        val first = tracker.start(occurrence(1, 7, 0))
        tracker.start(occurrence(1, 7, 0))

        assertFalse(tracker.isCurrent(first.token))
    }

    @Test
    fun `止める要求が2度届いても鳴っている回を返すのは1度だけ`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 7, 0))

        assertEquals(occurrence(1, 7, 0), tracker.stop())
        assertNull(tracker.stop())
        assertNull(tracker.current.value)
    }

    @Test
    fun `前の回の自動消音は後から始まった回を止めない`() {
        val tracker = RingingSessionTracker()
        val first = tracker.start(occurrence(1, 7, 0))
        tracker.start(occurrence(1, 7, 5))

        assertNull(tracker.stop(first.token))
        assertTrue(tracker.isRinging)
    }

    @Test
    fun `記録の書き込み中は鳴っていなくても畳めない`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 7, 0))
        tracker.stop()
        tracker.beginRecord()

        assertFalse(tracker.canFinish)

        tracker.finishRecord()
        assertTrue(tracker.canFinish)
    }

    @Test
    fun `記録の書き込みが終わっても次の回が鳴っていれば畳めない`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 7, 0))
        tracker.stop()
        tracker.beginRecord()
        tracker.start(occurrence(1, 7, 5))
        tracker.finishRecord()

        assertFalse(tracker.canFinish)
    }

    @Test
    fun `サービスが破棄されたら鳴っている回を外へ見せない`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 7, 0))
        tracker.beginRecord()

        tracker.reset()

        assertNull(tracker.current.value)
        assertTrue(tracker.canFinish)
    }

    @Test
    fun `記録の値は止まった回の時刻から求める`() {
        // 7:10は7:00、7:05に続く3回目（0始まりで2）
        val values = ringRecordValues(
            schedule = morningTerm(),
            occurrence = occurrence(1, 7, 10),
            isTimeout = false,
            explicitStopMethod = null,
            nowMillis = millisAt(7, 12),
            zone = zone,
        )

        assertEquals(2, values.occurrenceIndex)
        assertEquals(millisAt(7, 10), values.scheduledAt)
        assertEquals(millisAt(7, 12), values.stoppedAt)
        assertEquals(LocalDate.of(2026, 9, 14).toEpochDay(), values.sessionStartEpochDay)
        assertEquals("TAP", values.stopMethod)
    }

    @Test
    fun `日をまたいだ後の回はタームが始まった日のセッションとして記録する`() {
        // 9/15 0:30は、9/14 23:00に始まったタームの4回目（0始まりで3）
        val values = ringRecordValues(
            schedule = nightTerm(),
            occurrence = occurrence(2, 0, 30, day = 15),
            isTimeout = true,
            explicitStopMethod = "AUTO_SILENCED",
            nowMillis = millisAt(7, 0, day = 15),
            zone = zone,
        )

        assertEquals(3, values.occurrenceIndex)
        assertEquals(LocalDate.of(2026, 9, 14).toEpochDay(), values.sessionStartEpochDay)
    }

    @Test
    fun `放置で鳴り止んだ回は停止時刻を残さず自動消音として記録する`() {
        val values = ringRecordValues(
            schedule = morningTerm(),
            occurrence = occurrence(1, 7, 0),
            isTimeout = true,
            explicitStopMethod = null,
            nowMillis = millisAt(7, 3),
            zone = zone,
        )

        assertNull(values.stoppedAt)
        assertEquals("AUTO_SILENCED", values.stopMethod)
    }

    @Test
    fun `毎回出題するタームで押して止めた回は問題に正解した停止として記録する`() {
        val values = ringRecordValues(
            schedule = morningTerm(challengeTiming = ChallengeTiming.EVERY_TIME),
            occurrence = occurrence(1, 7, 0),
            isTimeout = false,
            explicitStopMethod = null,
            nowMillis = millisAt(7, 1),
            zone = zone,
        )

        assertEquals("CHALLENGE", values.stopMethod)
    }

    @Test
    fun `鳴っている回が何回目かは最初の回を0として数える`() {
        val at = { hour: Int, minute: Int -> ZonedDateTime.of(2026, 9, 14, hour, minute, 0, 0, zone) }
        assertEquals(0, ringingOccurrenceIndex(morningTerm(), at(7, 0)))
        assertEquals(1, ringingOccurrenceIndex(morningTerm(), at(7, 5)))
        assertEquals(24, ringingOccurrenceIndex(morningTerm(), at(9, 0)))
    }

    @Test
    fun `音量の目盛は端末の音量を5段階に直し少なくとも1本を灯す`() {
        assertEquals(5, alarmVolumeLevel(currentVolume = 7, maxVolume = 7))
        assertEquals(1, alarmVolumeLevel(currentVolume = 0, maxVolume = 7))
        // 4/7*5 = 2.86 なので3
        assertEquals(3, alarmVolumeLevel(currentVolume = 4, maxVolume = 7))
        assertEquals(3, alarmVolumeLevel(currentVolume = 0, maxVolume = 0))
    }
}
