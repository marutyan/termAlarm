package com.marutyan.termalarm.data

import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.ChallengeTiming
import com.marutyan.termalarm.domain.ChallengeLevel
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private val TOKYO = ZoneId.of("Asia/Tokyo")

// テスト用のAlarmScheduleを組み立てるヘルパー。id=0は新規追加時にRoomのautoGenerateへ渡す値と同じ意味
private fun schedule(
    startMinutes: Int,
    endMinutes: Int,
    skippedSessionStart: LocalDate? = null,
) = AlarmSchedule(
    id = 0L,
    startMinutes = startMinutes,
    endMinutes = endMinutes,
    startIntervalMinutes = 5,
    endIntervalMinutes = 5,
    repeatDays = emptySet(),
    label = "test",
    enabled = true,
    skippedSessionStart = skippedSessionStart,
)

class AlarmRepositoryTest {

    @Test
    fun `新規追加した項目の既定値が保存と読み出しで保たれる`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val id = repository.add(schedule(startMinutes = 7 * 60, endMinutes = 9 * 60))

        val loaded = repository.getById(id)
        assertEquals(false, loaded?.wakeCheck)
        assertEquals(ChallengeTiming.END_ONLY, loaded?.challengeTiming)
        assertEquals(ChallengeLevel.EASY, loaded?.challenge)
    }

    /**
     * 開始間隔と終了間隔が異なる可変間隔アラームを保存し、読み直しても両方の値が正しく保たれることを検証する。
     * 単一のintervalMinutesに縮約して終了間隔を捨てていた暫定処置が解消されたことを保証するために必要。
     */
    @Test
    fun `開始間隔10分終了間隔3分のアラームを保存して読み直すと両方の値が保たれる`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val original = schedule(
            startMinutes = 7 * 60,
            endMinutes = 9 * 60,
        ).copy(
            startIntervalMinutes = 10,
            endIntervalMinutes = 3,
        )
        val id = repository.add(original)

        val loaded = repository.getById(id)
        assertEquals(10, loaded?.startIntervalMinutes)
        assertEquals(3, loaded?.endIntervalMinutes)
    }

    /**
     * チャレンジ、二度寝チェックの各設定値が保存・読み出しで正しく保たれることを検証する。
     */
    @Test
    fun `チャレンジと二度寝チェックが保存して読み直しても保たれる`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val original = schedule(
            startMinutes = 7 * 60,
            endMinutes = 9 * 60,
        ).copy(
            challenge = ChallengeLevel.HARD,
            wakeCheck = true,
        )
        val id = repository.add(original)

        val loaded = repository.getById(id)
        assertEquals(ChallengeLevel.HARD, loaded?.challenge)
        assertEquals(true, loaded?.wakeCheck)
    }

    /**
     * 解除チャレンジの出題タイミングが正しく保存され復元されることを検証する。
     * 出題タイミング設定がDBに永続化され、設定変更後も意図したタイミングで出題されることを保証するために必要。
     */
    @Test
    fun `challengeTimingが保存して読み直しても保たれる`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val original = schedule(
            startMinutes = 7 * 60,
            endMinutes = 9 * 60,
        ).copy(
            challengeTiming = ChallengeTiming.END_ONLY,
            challenge = ChallengeLevel.HARD,
        )
        val id = repository.add(original)

        val loaded = repository.getById(id)
        assertEquals(ChallengeTiming.END_ONLY, loaded?.challengeTiming)
        assertEquals(ChallengeLevel.HARD, loaded?.challenge)
    }

    @Test
    fun `二度寝チェックがfalseのまま保たれる`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val original = schedule(
            startMinutes = 7 * 60,
            endMinutes = 9 * 60,
        ).copy(
            wakeCheck = false,
        )
        val id = repository.add(original)

        val loaded = repository.getById(id)
        assertEquals(false, loaded?.wakeCheck)
    }

    @Test
    fun `当日終了は現在時刻が属するセッション開始日をskippedSessionStartへ書き込む`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val id = repository.add(schedule(startMinutes = 7 * 60, endMinutes = 9 * 60))

        val today = LocalDate.of(2024, 1, 3)
        val now = ZonedDateTime.of(today, LocalTime.of(8, 0), TOKYO)
        repository.endTodaySession(id, now, now)

        assertEquals(today, repository.getById(id)?.skippedSessionStart)
    }

    @Test
    fun `曜日なしタームの当日終了はオフにして保存し、保存した内容を返す`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val id = repository.add(schedule(startMinutes = 7 * 60, endMinutes = 9 * 60))

        val now = ZonedDateTime.of(LocalDate.of(2024, 1, 3), LocalTime.of(8, 0), TOKYO)
        val returned = repository.endTodaySession(id, now, now)

        assertEquals(false, repository.getById(id)?.enabled)
        assertEquals(repository.getById(id), returned)
    }

    @Test
    fun `日をまたぐセッションでは当日終了が前日をセッション開始日として書き込む`() = runTest {
        // 23:00-01:00のセッション中、日付が変わった直後(0:15)に「今日はもう止める」を押した場合、
        // 属するセッションは前日23:00に始まったものなのでskippedSessionStartは前日になる
        val repository = AlarmRepository(FakeAlarmDao())
        val id = repository.add(schedule(startMinutes = 23 * 60, endMinutes = 60))

        val monday = LocalDate.of(2024, 1, 1)
        val tuesday = monday.plusDays(1)
        val now = ZonedDateTime.of(tuesday, LocalTime.of(0, 15), TOKYO)
        repository.endTodaySession(id, now, now)

        assertEquals(monday, repository.getById(id)?.skippedSessionStart)
    }

    @Test
    fun `存在しないidへの当日終了は何も起きない`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val now = ZonedDateTime.now(TOKYO)
        assertNull(repository.endTodaySession(999L, now, now))
        assertNull(repository.getById(999L))
    }

    /**
     * 二度寝チェックの予約時刻を書いて読み直せること、nullで予約なしへ戻せることを検証する。
     * 再起動の後に予約を入れ直すとき、この値を読んで判断するため。
     */
    @Test
    fun `二度寝チェックの予約時刻を書いて読み直せてnullで消せる`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val id = repository.add(schedule(startMinutes = 7 * 60, endMinutes = 9 * 60))
        assertNull(repository.getById(id)?.pendingWakeCheckAt)

        repository.setPendingWakeCheck(id, 1_700_000_000_000L)
        assertEquals(1_700_000_000_000L, repository.getById(id)?.pendingWakeCheckAt)

        repository.setPendingWakeCheck(id, null)
        assertNull(repository.getById(id)?.pendingWakeCheckAt)
    }

    /**
     * 編集画面は予約時刻を持たずにタームを組み立て直して保存する。そのときに予約が消えないことを検証する。
     */
    @Test
    fun `予約時刻を持たないタームを保存しても二度寝チェックの予約は残る`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val id = repository.add(schedule(startMinutes = 7 * 60, endMinutes = 9 * 60))
        repository.setPendingWakeCheck(id, 1_700_000_000_000L)

        repository.update(schedule(startMinutes = 8 * 60, endMinutes = 9 * 60).copy(id = id))

        val loaded = repository.getById(id)
        assertEquals(8 * 60, loaded?.startMinutes)
        assertEquals(1_700_000_000_000L, loaded?.pendingWakeCheckAt)
    }

    @Test
    fun `範囲の外でオンにすると有効だけが変わる`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val skipped = LocalDate.of(2024, 1, 1)
        val id = repository.add(schedule(startMinutes = 7 * 60, endMinutes = 9 * 60, skippedSessionStart = skipped))
        repository.setEnabled(id, false)

        val now = ZonedDateTime.of(LocalDate.of(2024, 1, 3), LocalTime.of(6, 0), TOKYO)
        repository.turnOn(id, now)

        assertEquals(true, repository.getById(id)?.enabled)
        assertEquals(skipped, repository.getById(id)?.skippedSessionStart)
    }

    @Test
    fun `一回きりのタームを範囲の途中でオンにすると今日を飛ばして保存する`() = runTest {
        val repository = AlarmRepository(FakeAlarmDao())
        val id = repository.add(schedule(startMinutes = 7 * 60, endMinutes = 9 * 60))
        repository.setEnabled(id, false)

        val today = LocalDate.of(2024, 1, 3)
        val returned = repository.turnOn(id, ZonedDateTime.of(today, LocalTime.of(8, 0), TOKYO))

        assertEquals(true, repository.getById(id)?.enabled)
        assertEquals(today, repository.getById(id)?.skippedSessionStart)
        assertEquals(repository.getById(id), returned)
    }
}
