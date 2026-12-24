package com.marutyan.termalarm.alarm

import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.ChallengeTiming
import com.marutyan.termalarm.domain.StopMethod
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 鳴動の切り替えと停止の順序、止まった回の記録に書く値を確かめるテスト。
 *
 * 鳴動中に次の回が届いたときに前の回が鳴り続ける、記録から落ちる、
 * 準備の遅れた前の回が後の回を上書きする、記録の書き込み中にサービスを畳む、
 * 引き継いだ後の回の時刻で前の回を記録する、という不具合が戻らないようにする。
 * あわせて、問題を出す回を正解以外の要求で止めないこと、停止方法を問題の有無から推測しないこと、
 * 二度寝チェックを元のセッションの記録として残すことを確かめる。
 */
class RingingSessionTest {

    private val zone: ZoneId = ZoneId.of("Asia/Tokyo")

    // 2026-09-14は月曜
    private fun millisAt(hour: Int, minute: Int, day: Int = 14): Long =
        ZonedDateTime.of(2026, 9, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun occurrence(id: Long, hour: Int, minute: Int, day: Int = 14, isWakeCheck: Boolean = false) =
        RingingOccurrence(alarmId = id, triggerAtMillis = millisAt(hour, minute, day), isWakeCheck = isWakeCheck)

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

        val started = tracker.start(occurrence(1, 7, 5))!!

        assertEquals(occurrence(1, 7, 0), started.replaced)
        assertEquals(occurrence(1, 7, 5), tracker.current.value?.occurrence)
    }

    @Test
    fun `別のタームが鳴動中に届いても前の回を押し出して返す`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 7, 0))

        val started = tracker.start(occurrence(2, 7, 0))!!

        assertEquals(occurrence(1, 7, 0), started.replaced)
    }

    @Test
    fun `鳴っていないときに始めた回は何も押し出さない`() {
        assertNull(RingingSessionTracker().start(occurrence(1, 7, 0))!!.replaced)
    }

    @Test
    fun `準備の間に次の回が始まると前の回の番号は現在ではなくなる`() {
        val tracker = RingingSessionTracker()
        val first = tracker.start(occurrence(1, 7, 0))!!
        val second = tracker.start(occurrence(2, 7, 0))!!

        assertFalse(tracker.isCurrent(first.token))
        assertTrue(tracker.isCurrent(second.token))
    }

    @Test
    fun `鳴っている回と同じ回が2度届いても押し出さず番号も変えない`() {
        val tracker = RingingSessionTracker()
        val first = tracker.start(occurrence(1, 7, 0))!!

        // 押し出すと、同じ予定時刻の記録が「放置」と実際の停止の2行になる
        assertNull(tracker.start(occurrence(1, 7, 0)))
        assertTrue(tracker.isCurrent(first.token))
    }

    @Test
    fun `止めた後に同じ回が届いたら鳴らし直す`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 7, 0))
        tracker.stop()

        assertNotNull(tracker.start(occurrence(1, 7, 0)))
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
        val first = tracker.start(occurrence(1, 7, 0))!!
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
            stopMethod = StopMethod.TAP,
            nowMillis = millisAt(7, 12),
            zone = zone,
        )

        assertEquals(2, values.occurrenceIndex)
        assertEquals(millisAt(7, 10), values.scheduledAt)
        assertEquals(millisAt(7, 12), values.stoppedAt)
        assertEquals(LocalDate.of(2026, 9, 14).toEpochDay(), values.sessionStartEpochDay)
        assertEquals("TAP", values.stopMethod)
        assertFalse(values.isWakeCheck)
    }

    @Test
    fun `日をまたいだ後の回はタームが始まった日のセッションとして記録する`() {
        // 9/15 0:30は、9/14 23:00に始まったタームの4回目（0始まりで3）
        val values = ringRecordValues(
            schedule = nightTerm(),
            occurrence = occurrence(2, 0, 30, day = 15),
            stopMethod = StopMethod.AUTO_SILENCED,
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
            stopMethod = StopMethod.AUTO_SILENCED,
            nowMillis = millisAt(7, 3),
            zone = zone,
        )

        assertNull(values.stoppedAt)
        assertEquals("AUTO_SILENCED", values.stopMethod)
    }

    @Test
    fun `毎回出題するタームでも解かずに止めた回は問題に正解した停止として記録しない`() {
        // 停止方法は止めた経路が決める。問題を出す回だからといってCHALLENGEに書き換えない
        val values = ringRecordValues(
            schedule = morningTerm(challengeTiming = ChallengeTiming.EVERY_TIME),
            occurrence = occurrence(1, 7, 0),
            stopMethod = StopMethod.TAP,
            nowMillis = millisAt(7, 1),
            zone = zone,
        )

        assertEquals("TAP", values.stopMethod)
    }

    @Test
    fun `鳴っている回が何回目かは最初の回を0として数える`() {
        assertEquals(0, ringingOccurrenceIndex(morningTerm(), occurrence(1, 7, 0), zone))
        assertEquals(1, ringingOccurrenceIndex(morningTerm(), occurrence(1, 7, 5), zone))
        assertEquals(24, ringingOccurrenceIndex(morningTerm(), occurrence(1, 9, 0), zone))
    }

    // 22:00から23:50まで10分ごと（全12回）。日をまたぐ直前に終わるターム
    private fun lateTerm() = AlarmSchedule(
        id = 3,
        startMinutes = 22 * 60,
        endMinutes = 23 * 60 + 50,
        startIntervalMinutes = 10,
        endIntervalMinutes = 10,
        repeatDays = setOf(DayOfWeek.MONDAY),
        label = "",
        enabled = true,
        challengeTiming = ChallengeTiming.END_ONLY,
        wakeCheck = true,
    )

    @Test
    fun `日をまたいでから鳴った二度寝チェックは前日に始まったセッションとして記録する`() {
        // 9/14 23:50の最後の回を止めた後、9/15 0:05に鳴った二度寝チェック
        val values = ringRecordValues(
            schedule = lateTerm(),
            occurrence = occurrence(3, 0, 5, day = 15, isWakeCheck = true),
            stopMethod = StopMethod.CHALLENGE,
            nowMillis = millisAt(0, 6, day = 15),
            zone = zone,
        )

        assertEquals(LocalDate.of(2026, 9, 14).toEpochDay(), values.sessionStartEpochDay)
        assertTrue(values.isWakeCheck)
        // 範囲の外の時刻から数えず、最後の回（全12回の0始まりで11）として記録する
        assertEquals(11, values.occurrenceIndex)
    }

    @Test
    fun `同じ日のうちに鳴った二度寝チェックはその日のセッションとして記録する`() {
        // 7:00〜9:00のタームで、9:05に鳴った二度寝チェック
        val values = ringRecordValues(
            schedule = morningTerm(),
            occurrence = occurrence(1, 9, 5, isWakeCheck = true),
            stopMethod = StopMethod.TAP,
            nowMillis = millisAt(9, 6),
            zone = zone,
        )

        assertEquals(LocalDate.of(2026, 9, 14).toEpochDay(), values.sessionStartEpochDay)
        assertEquals(24, values.occurrenceIndex)
    }

    @Test
    fun `日をまたぐタームの範囲の後に鳴った二度寝チェックは始まった日のセッションとして記録する`() {
        // 23:00〜翌1:00のタームで、9/15 1:05に鳴った二度寝チェック
        assertEquals(
            LocalDate.of(2026, 9, 14),
            wakeCheckSessionStart(nightTerm(), ZonedDateTime.of(2026, 9, 15, 1, 5, 0, 0, zone)),
        )
    }

    @Test
    fun `最後の回だけ出題するタームでは日をまたいだ二度寝チェックも問題を出す回になる`() {
        assertTrue(ringingRequiresChallenge(lateTerm(), occurrence(3, 0, 5, day = 15, isWakeCheck = true), zone))
        assertFalse(ringingRequiresChallenge(lateTerm(), occurrence(3, 22, 0), zone))
    }

    @Test
    fun `問題を出す回は正解以外の停止要求では止まらない`() {
        val tracker = RingingSessionTracker()
        val started = tracker.start(occurrence(1, 9, 0))!!
        tracker.markRequiresChallenge(started.token, requiresChallenge = true)

        // 通知の「停止」や外部アプリ(停止方法の指定なし)、押して停止(TAP)では止めない
        assertNull(tracker.stopOnRequest(method = null))
        assertNull(tracker.stopOnRequest(StopMethod.TAP))
        assertTrue(tracker.isRinging)

        assertEquals(occurrence(1, 9, 0), tracker.stopOnRequest(StopMethod.CHALLENGE))
    }

    @Test
    fun `問題を出す回か分かる前は正解以外の停止要求で止まらない`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 9, 0))

        assertNull(tracker.current.value?.requiresChallenge)
        assertNull(tracker.stopOnRequest(method = null))
        assertTrue(tracker.isRinging)
    }

    @Test
    fun `問題を出さない回は停止方法の指定が無い要求でも止まる`() {
        val tracker = RingingSessionTracker()
        val started = tracker.start(occurrence(1, 7, 0))!!
        tracker.markRequiresChallenge(started.token, requiresChallenge = false)

        assertEquals(occurrence(1, 7, 0), tracker.stopOnRequest(method = null))
    }

    @Test
    fun `タームの終了は別のタームの鳴動を止めない`() {
        val tracker = RingingSessionTracker()
        val started = tracker.start(occurrence(2, 7, 0))!!
        tracker.markRequiresChallenge(started.token, requiresChallenge = false)

        assertNull(tracker.stopOnRequest(StopMethod.CHALLENGE, alarmId = 1))
        assertEquals(occurrence(2, 7, 0), tracker.stopOnRequest(StopMethod.CHALLENGE, alarmId = 2))
    }

    @Test
    fun `前の回への正解の判定は後から始まった回へ持ち越さない`() {
        val tracker = RingingSessionTracker()
        val first = tracker.start(occurrence(1, 7, 0))!!
        tracker.start(occurrence(1, 7, 5))

        // 準備の遅れた前の回が判定を書き込んでも、後の回の状態は読み込み中のまま変わらない
        tracker.markRequiresChallenge(first.token, requiresChallenge = false)

        assertNull(tracker.current.value?.requiresChallenge)
    }

    @Test
    fun `音量の目盛は端末の音量を5段階に直し少なくとも1本を灯す`() {
        assertEquals(5, alarmVolumeLevel(currentVolume = 7, maxVolume = 7))
        assertEquals(1, alarmVolumeLevel(currentVolume = 0, maxVolume = 7))
        // 4/7*5 = 2.86 なので3
        assertEquals(3, alarmVolumeLevel(currentVolume = 4, maxVolume = 7))
        assertEquals(3, alarmVolumeLevel(currentVolume = 0, maxVolume = 0))
    }

    @Test
    fun `正解した回と別の回が鳴っていれば止めない`() {
        val tracker = RingingSessionTracker()
        tracker.start(occurrence(1, 7, 0))
        val second = tracker.start(occurrence(2, 7, 0))!!
        tracker.markRequiresChallenge(second.token, requiresChallenge = false)

        // 画面が1のタームの回で正解した直後に、2のタームへ切り替わっていた
        assertNull(tracker.stopOnRequest(StopMethod.CHALLENGE, alarmId = 1, triggerAtMillis = millisAt(7, 0)))
        // 同じタームでも、次の回へ切り替わっていれば止めない
        assertNull(tracker.stopOnRequest(StopMethod.CHALLENGE, alarmId = 2, triggerAtMillis = millisAt(6, 55)))
        assertTrue(tracker.isRinging)

        assertEquals(
            occurrence(2, 7, 0),
            tracker.stopOnRequest(StopMethod.CHALLENGE, alarmId = 2, triggerAtMillis = millisAt(7, 0)),
        )
    }

    @Test
    fun `タームを読み込み中の鳴動画面は何も出さない`() {
        assertEquals(RingingScreenMode.LOADING, ringingScreenMode(loaded = false, schedule = null, requiresChallenge = null))
    }

    @Test
    fun `タームを読めた鳴動画面はいつもの画面を出す`() {
        assertEquals(RingingScreenMode.NORMAL, ringingScreenMode(loaded = true, schedule = morningTerm(), requiresChallenge = true))
    }

    @Test
    fun `消されたタームの問題を出さない回は停止ボタンだけを出す`() {
        assertEquals(RingingScreenMode.STOP_ONLY, ringingScreenMode(loaded = true, schedule = null, requiresChallenge = false))
    }

    @Test
    fun `消されたタームの問題を出す回と判定前の回はミッションを出し空白にしない`() {
        assertEquals(RingingScreenMode.CHALLENGE_ONLY, ringingScreenMode(loaded = true, schedule = null, requiresChallenge = true))
        assertEquals(RingingScreenMode.CHALLENGE_ONLY, ringingScreenMode(loaded = true, schedule = null, requiresChallenge = null))
    }

    @Test
    fun `日をまたいだ二度寝チェックから終了すると前日に始まったセッションを終える`() {
        val now = ZonedDateTime.of(2026, 9, 15, 0, 6, 0, 0, zone)
        val at = termEndSessionTime(lateTerm(), occurrence(3, 0, 5, day = 15, isWakeCheck = true), now, zone)

        // 9/14 22:00。今夜(9/15)のセッションを飛ばさない
        assertEquals(ZonedDateTime.of(2026, 9, 14, 22, 0, 0, 0, zone), at)
    }

    @Test
    fun `鳴っている回から終了するとその回のセッションを終える`() {
        val now = ZonedDateTime.of(2026, 9, 15, 0, 40, 0, 0, zone)
        val ringing = occurrence(2, 0, 30, day = 15)

        assertEquals(ringing.occurrenceAt(zone), termEndSessionTime(nightTerm(), ringing, now, zone))
    }

    @Test
    fun `鳴っていないか別のタームが鳴っていれば今の時刻で終了する`() {
        val now = ZonedDateTime.of(2026, 9, 15, 0, 6, 0, 0, zone)

        assertEquals(now, termEndSessionTime(lateTerm(), ringing = null, now = now, zone = zone))
        assertEquals(now, termEndSessionTime(lateTerm(), occurrence(1, 0, 5, day = 15, isWakeCheck = true), now, zone))
    }

    @Test
    fun `タームを終了する流れの途中は流れを始めた回の鳴動画面を開かない`() {
        assertFalse(shouldOpenRingingScreen(occurrence(1, 7, 0), endTermFlow = occurrence(1, 7, 0)))
        // 別のタームや同じタームの次の回が鳴っている、または流れの外なら開く
        assertTrue(shouldOpenRingingScreen(occurrence(2, 7, 0), endTermFlow = occurrence(1, 7, 0)))
        assertTrue(shouldOpenRingingScreen(occurrence(1, 7, 5), endTermFlow = occurrence(1, 7, 0)))
        assertTrue(shouldOpenRingingScreen(occurrence(1, 7, 0), endTermFlow = null))
    }

    @Test
    fun `流れを始めた回が鳴っている間だけタームを終了する流れの目印を残す`() {
        assertTrue(keepsEndTermFlowMark(occurrence(1, 22, 0), ringing = occurrence(1, 22, 0)))
        // 自動消音などで止まった、または翌朝の回に替わったら消す。残すと翌朝に前夜の確認画面が出る
        assertFalse(keepsEndTermFlowMark(occurrence(1, 22, 0), ringing = null))
        assertFalse(keepsEndTermFlowMark(occurrence(1, 22, 0), ringing = occurrence(1, 22, 0, day = 15)))
        assertFalse(keepsEndTermFlowMark(endTermFlow = null, ringing = occurrence(1, 22, 0)))
    }

    @Test
    fun `通常アラームの鳴動画面にはタームを終了のカードを出さない`() {
        assertFalse(showsEndTermCard(morningTerm().copy(endMinutes = 7 * 60)))
        assertTrue(showsEndTermCard(morningTerm()))
    }
}
