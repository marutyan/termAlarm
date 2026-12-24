package com.marutyan.termalarm.domain

import com.marutyan.termalarm.stopwatch.formatStopwatchLap
import com.marutyan.termalarm.stopwatch.formatStopwatchMain
import com.marutyan.termalarm.stopwatch.formatStopwatchNotificationTime
import org.junit.Assert.assertEquals
import org.junit.Test

class StopwatchCalculatorTest {

    // --- 経過時間の計算 ---

    @Test
    fun `動作中は経過分だけ経過時間が増える`() {
        val state = startStopwatch(nowElapsedRealtime = 1_000L, nowWallClockMillis = 100_000L)
        // 開始から4秒経過した時点
        assertEquals(4_000L, elapsedMillis(state, nowElapsedRealtime = 5_000L, nowWallClockMillis = 104_000L))
    }

    @Test
    fun `一時停止中は経過時間によらず値が変わらない`() {
        val running = startStopwatch(nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseStopwatch(running, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L)
        assertEquals(4_000L, elapsedMillis(paused, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L))
        // さらに5秒経過しても一時停止中は増えない
        assertEquals(4_000L, elapsedMillis(paused, nowElapsedRealtime = 9_000L, nowWallClockMillis = 9_000L))
    }

    // --- 一時停止→再開 ---

    @Test
    fun `一時停止していた時間は再開後の経過時間に加算されない`() {
        val running = startStopwatch(nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseStopwatch(running, nowElapsedRealtime = 3_000L, nowWallClockMillis = 3_000L) // 経過3秒で停止
        // 一時停止のまま5秒経過してから再開する
        val resumed = resumeStopwatch(paused, nowElapsedRealtime = 8_000L, nowWallClockMillis = 8_000L)
        // 再開直後は一時停止時と同じ経過3秒(停止していた5秒分は加算されない)
        assertEquals(3_000L, elapsedMillis(resumed, nowElapsedRealtime = 8_000L, nowWallClockMillis = 8_000L))
        // 再開から2秒後は5秒(停止前の経過3秒+停止後の経過2秒=5秒。停止中の5秒は含まない)
        assertEquals(5_000L, elapsedMillis(resumed, nowElapsedRealtime = 10_000L, nowWallClockMillis = 10_000L))
    }

    // --- ラップ ---

    @Test
    fun `ラップは直前ラップからの所要時間とその時点の合計を持つ`() {
        val laps = mutableListOf<StopwatchLap>()
        val lap1 = recordLap(currentTotalMillis = 5_000L, previousLaps = laps)
        assertEquals(StopwatchLap(lapNumber = 1, lapMillis = 5_000L, totalMillis = 5_000L), lap1)
        laps.add(lap1)

        val lap2 = recordLap(currentTotalMillis = 12_000L, previousLaps = laps)
        assertEquals(StopwatchLap(lapNumber = 2, lapMillis = 7_000L, totalMillis = 12_000L), lap2)
        laps.add(lap2)

        val lap3 = recordLap(currentTotalMillis = 12_500L, previousLaps = laps)
        assertEquals(StopwatchLap(lapNumber = 3, lapMillis = 500L, totalMillis = 12_500L), lap3)
    }

    // --- リセット ---

    @Test
    fun `リセットすると経過時間が0でIDLEに戻る`() {
        val running = startStopwatch(nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseStopwatch(running, nowElapsedRealtime = 9_000L, nowWallClockMillis = 9_000L)
        val reset = resetStopwatch(nowElapsedRealtime = 20_000L, nowWallClockMillis = 20_000L)
        assertEquals(0L, elapsedMillis(reset, nowElapsedRealtime = 25_000L, nowWallClockMillis = 25_000L))
        assertEquals(StopwatchRunState.IDLE, reset.runState)
        // リセット前のpausedの値には影響しない(参照透過であることの確認)
        assertEquals(9_000L, elapsedMillis(paused, nowElapsedRealtime = 25_000L, nowWallClockMillis = 25_000L))
    }

    // --- 再起動をまたいだ復元 ---

    @Test
    fun `再起動でelapsedRealtimeが巻き戻ると壁時計の差分で経過時間を計算する`() {
        val wallStart = 1_700_000_000_000L
        val running = startStopwatch(nowElapsedRealtime = 5_000L, nowWallClockMillis = wallStart)

        // 再起動後、elapsedRealtimeは0から数え直される(anchorより小さい値になる)。
        // 実世界では開始から8秒後に相当する壁時計時刻とする
        val nowElapsedAfterReboot = 200L
        val nowWallAfterReboot = wallStart + 8_000L
        assertEquals(8_000L, elapsedMillis(running, nowElapsedAfterReboot, nowWallAfterReboot))

        // rebaseStopwatchAfterReboot()で以後の計算をelapsedRealtime基準へ戻す
        val rebased = rebaseStopwatchAfterReboot(running, nowElapsedAfterReboot, nowWallAfterReboot)
        assertEquals(8_000L, rebased.accumulatedMillis)
        assertEquals(nowElapsedAfterReboot, rebased.anchorElapsedRealtime)
        assertEquals(StopwatchRunState.RUNNING, rebased.runState)
        // 再アンカー後はelapsedRealtime基準で普通に増えていく
        assertEquals(8_100L, elapsedMillis(rebased, nowElapsedAfterReboot + 100L, nowWallAfterReboot + 100L))
    }

    @Test
    fun `PAUSED中の状態は再起動を挟んでも再アンカーされない`() {
        val running = startStopwatch(nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseStopwatch(running, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L)
        val rebased = rebaseStopwatchAfterReboot(paused, nowElapsedRealtime = 100L, nowWallClockMillis = 999_999L)
        // RUNNING以外は対象外でそのまま返る
        assertEquals(paused, rebased)
    }

    @Test
    fun `再起動の後に経過が基準を追い越したら受け口の張り直しで壁時計の差分を数える`() {
        // 起動から1分で開始し、再起動後の起動から2分の時点。壁時計では開始から10分経っている。
        // elapsedRealtime(2分)が基準(1分)より大きいので、計算の中ではelapsedRealtimeの差分(1分)になる
        val wallStart = 1_700_000_000_000L
        val running = startStopwatch(nowElapsedRealtime = 60_000L, nowWallClockMillis = wallStart)
        assertEquals(60_000L, elapsedMillis(running, nowElapsedRealtime = 120_000L, nowWallClockMillis = wallStart + 600_000L))
        // 起動完了の受け口が張り直すと、壁時計で経った10分になる
        val rebased = rebaseStopwatchAfterReboot(running, nowElapsedRealtime = 120_000L, nowWallClockMillis = wallStart + 600_000L)
        assertEquals(600_000L, rebased.accumulatedMillis)
        assertEquals(600_000L, elapsedMillis(rebased, nowElapsedRealtime = 120_000L, nowWallClockMillis = wallStart + 600_000L))
    }

    @Test
    fun `時計を稼働時間より大きく進めても経過時間は飛ばない`() {
        // 起動から2分で開始し、1分後に時計を3分進めた。進めた量(3分)は稼働時間(2分)より大きい
        val wallStart = 1_700_000_000_000L
        val running = startStopwatch(nowElapsedRealtime = 120_000L, nowWallClockMillis = wallStart)
        assertEquals(60_000L, elapsedMillis(running, nowElapsedRealtime = 180_000L, nowWallClockMillis = wallStart + 60_000L + 180_000L))
    }

    // --- 通知を出し直す間隔 ---
    // 通知は秒を切り捨てて出すので、1000の倍数を越えた瞬間に数字が変わる

    @Test
    fun `次に秒が変わるまでの時間は秒の端数の残り`() {
        assertEquals(1000L, millisUntilNextStopwatchSecond(0L))
        assertEquals(700L, millisUntilNextStopwatchSecond(4_300L))
        assertEquals(1L, millisUntilNextStopwatchSecond(4_999L))
        assertEquals(1000L, millisUntilNextStopwatchSecond(5_000L))
    }

    // --- 表示する書式 ---
    // 通知と画面で書式が違う（今の仕様）。整理しても表示が変わらないことをここで固定する

    @Test
    fun `通知は秒までで1時間未満は分を2桁で出す`() {
        assertEquals("00:00", formatStopwatchNotificationTime(0L))
        assertEquals("00:07", formatStopwatchNotificationTime(7_350L))
        assertEquals("09:59", formatStopwatchNotificationTime(599_990L))
        assertEquals("59:59", formatStopwatchNotificationTime(3_599_000L))
    }

    @Test
    fun `通知は1時間以上なら時を足して出す`() {
        assertEquals("1:00:00", formatStopwatchNotificationTime(3_600_000L))
        assertEquals("12:34:56", formatStopwatchNotificationTime(45_296_000L))
    }

    @Test
    fun `画面の大きな数字は1時間未満なら分を1桁から出し1_100秒を分ける`() {
        assertEquals("0:00" to ".00", formatStopwatchMain(0L))
        assertEquals("0:07" to ".35", formatStopwatchMain(7_350L))
        assertEquals("9:59" to ".99", formatStopwatchMain(599_999L))
        assertEquals("59:59" to ".99", formatStopwatchMain(3_599_990L))
    }

    @Test
    fun `画面の大きな数字は1時間以上なら時を足す`() {
        assertEquals("1:00:00" to ".00", formatStopwatchMain(3_600_000L))
        assertEquals("12:34:56" to ".78", formatStopwatchMain(45_296_789L))
    }

    @Test
    fun `ラップの時間は大きな数字と同じ文字をつなげる`() {
        assertEquals("0:09.42", formatStopwatchLap(9_420L))
        assertEquals("1:23:45.67", formatStopwatchLap(5_025_670L))
    }

    @Test
    fun `負の値は0として出す`() {
        assertEquals("00:00", formatStopwatchNotificationTime(-1L))
        assertEquals("0:00" to ".00", formatStopwatchMain(-1L))
    }
}
