package com.marutyan.termalarm.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerCalculatorTest {

    @Test
    fun `同じ起動の中で記録した基準は、時計の小さな補正があっても同じ起動とみなす`() {
        // 起動時刻の推定値: 基準は 1_000_000 - 60_000 = 940_000、今は 1_064_000 - 120_000 = 944_000（4秒のずれ）
        assertTrue(isAnchorFromCurrentBoot(60_000L, 1_000_000L, 120_000L, 1_064_000L))
    }

    @Test
    fun `前の起動で記録した基準は同じ起動とみなさない`() {
        // elapsedRealtimeが基準より小さい
        assertFalse(isAnchorFromCurrentBoot(3_600_000L, 10_000_000L, 30_000L, 12_000_000L))
        // elapsedRealtimeは基準を追い越したが、起動時刻の推定値が1時間ずれている
        assertFalse(isAnchorFromCurrentBoot(60_000L, 1_000_000L, 120_000L, 4_660_000L))
    }

    // --- 残り時間の計算 ---

    @Test
    fun `動作中は経過分だけ残り時間が減る`() {
        val state = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 1_000L, nowWallClockMillis = 100_000L)
        // 開始から4秒経過した時点
        assertEquals(6_000L, remainingMillis(state, nowElapsedRealtime = 5_000L, nowWallClockMillis = 104_000L))
    }

    @Test
    fun `一時停止中は経過時間によらず残り時間が変わらない`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseTimer(running, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L)
        assertEquals(6_000L, remainingMillis(paused, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L))
        // さらに5秒経過しても一時停止中は減らない
        assertEquals(6_000L, remainingMillis(paused, nowElapsedRealtime = 9_000L, nowWallClockMillis = 9_000L))
    }

    // --- 延長 ---

    @Test
    fun `動作中に延長すると合計と残りの両方に加算される`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        // 4秒経過(残り6秒)した時点で1分延長する
        val extended = extendTimer(running, extraMillis = 60_000L, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L)
        assertEquals(70_000L, extended.totalMillis)
        // 延長直後は残り6秒+60秒=66秒
        assertEquals(66_000L, remainingMillis(extended, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L))
        // 延長後さらに1秒経過すると65秒
        assertEquals(65_000L, remainingMillis(extended, nowElapsedRealtime = 5_000L, nowWallClockMillis = 5_000L))
    }

    @Test
    fun `一時停止中に延長すると再開するまで残りは変わらず加算分だけ増える`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseTimer(running, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L) // 残り6秒
        val extended = extendTimer(paused, extraMillis = 60_000L, nowElapsedRealtime = 9_000L, nowWallClockMillis = 9_000L)
        assertEquals(70_000L, extended.totalMillis)
        // 一時停止中なのでnowが進んでも66秒のまま
        assertEquals(66_000L, remainingMillis(extended, nowElapsedRealtime = 20_000L, nowWallClockMillis = 20_000L))
    }

    @Test
    fun `鳴動中に延長すると残り時間と合計時間が延長時間になりRUNNINGで再開する`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val finished = finishTimer(running, nowElapsedRealtime = 10_000L, nowWallClockMillis = 10_000L)
        assertEquals(TimerRunState.FINISHED, finished.runState)

        // 鳴動中に1分(60_000ms)延長
        val extended = extendTimer(finished, extraMillis = 60_000L, nowElapsedRealtime = 15_000L, nowWallClockMillis = 15_000L)
        assertEquals(TimerRunState.RUNNING, extended.runState)
        assertEquals(60_000L, extended.totalMillis)
        assertEquals(60_000L, extended.remainingMillisAtAnchor)
        assertEquals(15_000L, extended.anchorElapsedRealtime)
        assertEquals(15_000L, extended.anchorWallClockMillis)
        // 延長直後は残り60秒
        assertEquals(60_000L, remainingMillis(extended, nowElapsedRealtime = 15_000L, nowWallClockMillis = 15_000L))
        // 5秒経過後は残り55秒
        assertEquals(55_000L, remainingMillis(extended, nowElapsedRealtime = 20_000L, nowWallClockMillis = 20_000L))
        // 鳴動中ではないのでoverdueMillisは0
        assertEquals(0L, overdueMillis(extended, nowElapsedRealtime = 20_000L, nowWallClockMillis = 20_000L))
    }

    // --- 一時停止→再開 ---

    @Test
    fun `一時停止していた時間は再開後の残り時間に加算されない`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseTimer(running, nowElapsedRealtime = 3_000L, nowWallClockMillis = 3_000L) // 残り7秒
        // 一時停止のまま5秒経過してから再開する
        val resumed = resumeTimer(paused, nowElapsedRealtime = 8_000L, nowWallClockMillis = 8_000L)
        // 再開直後は一時停止時と同じ残り7秒(停止していた5秒分は消費されていない)
        assertEquals(7_000L, remainingMillis(resumed, nowElapsedRealtime = 8_000L, nowWallClockMillis = 8_000L))
        // 再開から2秒後は5秒(停止前の経過3秒+停止後の経過2秒=5秒経過分だけ減る。停止中の5秒は含まない)
        assertEquals(5_000L, remainingMillis(resumed, nowElapsedRealtime = 10_000L, nowWallClockMillis = 10_000L))
    }

    // --- 複数のタイマーの独立性 ---

    @Test
    fun `複数のタイマーはそれぞれ独立して計算される`() {
        val a = startTimer(id = 1L, label = "a", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val b = startTimer(id = 2L, label = "b", durationMillis = 20_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)

        val aPaused = pauseTimer(a, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L)
        val bExtended = extendTimer(b, extraMillis = 5_000L, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L)

        // aを一時停止・bを延長しても互いの値は混ざらない
        assertEquals(6_000L, remainingMillis(aPaused, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L))
        assertEquals(25_000L, bExtended.totalMillis)
        assertEquals(21_000L, remainingMillis(bExtended, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L))
        // aはPAUSEDのまま、bはRUNNINGのまま
        assertEquals(TimerRunState.PAUSED, aPaused.runState)
        assertEquals(TimerRunState.RUNNING, bExtended.runState)
    }

    // --- 延長の後のリセットと停止 ---
    // 延長しても元の設定時間は変わらず、リセットと停止はその長さへ戻す

    @Test
    fun `延長しないでリセットすると設定時間へ戻る`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 300_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val reset = resetTimer(running, nowElapsedRealtime = 100_000L, nowWallClockMillis = 100_000L)
        assertEquals(300_000L, reset.totalMillis)
        assertEquals(300_000L, reset.remainingMillisAtAnchor)
        assertEquals(300_000L, reset.originalTotalMillis)
        assertEquals(TimerRunState.PAUSED, reset.runState)
    }

    @Test
    fun `動作中に延長してからリセットすると延長前の設定時間へ戻る`() {
        // 5分のタイマーを開始し、2分後に1分延長した。残りは3分+1分=4分、設定時間は6分
        val running = startTimer(id = 1L, label = "t", durationMillis = 300_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val extended = extendTimer(running, 60_000L, nowElapsedRealtime = 120_000L, nowWallClockMillis = 120_000L)
        assertEquals(360_000L, extended.totalMillis)
        assertEquals(240_000L, extended.remainingMillisAtAnchor)
        assertEquals(300_000L, extended.originalTotalMillis)

        val reset = resetTimer(extended, nowElapsedRealtime = 130_000L, nowWallClockMillis = 130_000L)
        assertEquals(300_000L, reset.totalMillis)
        assertEquals(300_000L, reset.remainingMillisAtAnchor)
        assertEquals(TimerRunState.PAUSED, reset.runState)
    }

    @Test
    fun `鳴動中に延長してから停止すると延長前の設定時間へ戻る`() {
        // 5分のタイマーが鳴り、+1分を押した。1分のタイマーとして動き直すが、元の5分は残る
        val running = startTimer(id = 1L, label = "t", durationMillis = 300_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val finished = finishTimer(running, nowElapsedRealtime = 300_000L, nowWallClockMillis = 300_000L)
        val extended = extendTimer(finished, 60_000L, nowElapsedRealtime = 305_000L, nowWallClockMillis = 305_000L)
        assertEquals(60_000L, extended.totalMillis)
        assertEquals(300_000L, extended.originalTotalMillis)

        // 停止は「1分」ではなく「5分」へ戻す
        val stopped = resetTimer(extended, nowElapsedRealtime = 310_000L, nowWallClockMillis = 310_000L)
        assertEquals(300_000L, stopped.totalMillis)
        assertEquals(300_000L, stopped.remainingMillisAtAnchor)
        assertEquals(TimerRunState.PAUSED, stopped.runState)
    }

    @Test
    fun `一時停止中に2回延長してからリセットすると延長前の設定時間へ戻る`() {
        // 5分のタイマーを1分後に一時停止し(残り4分)、1分ずつ2回延長した。残り6分、設定時間は7分
        val running = startTimer(id = 1L, label = "t", durationMillis = 300_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseTimer(running, nowElapsedRealtime = 60_000L, nowWallClockMillis = 60_000L)
        val once = extendTimer(paused, 60_000L, nowElapsedRealtime = 70_000L, nowWallClockMillis = 70_000L)
        val twice = extendTimer(once, 60_000L, nowElapsedRealtime = 80_000L, nowWallClockMillis = 80_000L)
        assertEquals(420_000L, twice.totalMillis)
        assertEquals(360_000L, twice.remainingMillisAtAnchor)
        assertEquals(300_000L, twice.originalTotalMillis)

        val reset = resetTimer(twice, nowElapsedRealtime = 90_000L, nowWallClockMillis = 90_000L)
        assertEquals(300_000L, reset.totalMillis)
        assertEquals(300_000L, reset.remainingMillisAtAnchor)
        assertEquals(TimerRunState.PAUSED, reset.runState)
    }

    // --- 完了判定 ---

    @Test
    fun `残り時間が尽きるとisDueがtrueになりfinishTimerでFINISHEDへ遷移する`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        assertFalse(isDue(running, nowElapsedRealtime = 9_999L, nowWallClockMillis = 9_999L))
        assertTrue(isDue(running, nowElapsedRealtime = 10_000L, nowWallClockMillis = 10_000L))

        val finished = finishTimer(running, nowElapsedRealtime = 10_000L, nowWallClockMillis = 10_000L)
        assertEquals(TimerRunState.FINISHED, finished.runState)
        assertEquals(0L, finished.remainingMillisAtAnchor)
        // 鳴り始めてからの経過を数えられる(純正はタイムアップ後もマイナスで数え続ける)
        assertEquals(0L, overdueMillis(finished, nowElapsedRealtime = 10_000L, nowWallClockMillis = 10_000L))
        assertEquals(7_000L, overdueMillis(finished, nowElapsedRealtime = 17_000L, nowWallClockMillis = 17_000L))
        // FINISHED中はisDueが常にfalse(RUNNINGのみが対象)
        assertFalse(isDue(finished, nowElapsedRealtime = 999_999L, nowWallClockMillis = 999_999L))
    }

    // --- 再起動をまたいだ復元 ---

    @Test
    fun `再起動でelapsedRealtimeが巻き戻ると壁時計の差分で残り時間を計算する`() {
        val wallStart = 1_700_000_000_000L
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 5_000L, nowWallClockMillis = wallStart)

        // 再起動後、elapsedRealtimeは0から数え直される(anchorより小さい値になる)。
        // 実世界では開始から8秒後に相当する壁時計時刻とする
        val nowElapsedAfterReboot = 200L
        val nowWallAfterReboot = wallStart + 8_000L
        assertEquals(2_000L, remainingMillis(running, nowElapsedAfterReboot, nowWallAfterReboot))

        // rebaseTimerAfterReboot()で以後の計算をelapsedRealtime基準へ戻す
        val rebased = rebaseTimerAfterReboot(running, nowElapsedAfterReboot, nowWallAfterReboot)
        assertEquals(2_000L, rebased.remainingMillisAtAnchor)
        assertEquals(nowElapsedAfterReboot, rebased.anchorElapsedRealtime)
        assertEquals(TimerRunState.RUNNING, rebased.runState)
        // 再アンカー後はelapsedRealtime基準で普通に減っていく
        assertEquals(1_900L, remainingMillis(rebased, nowElapsedAfterReboot + 100L, nowWallAfterReboot + 100L))
    }

    @Test
    fun `PAUSED中のタイマーは再起動を挟んでも再アンカーされない`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseTimer(running, nowElapsedRealtime = 4_000L, nowWallClockMillis = 4_000L)
        val rebased = rebaseTimerAfterReboot(paused, nowElapsedRealtime = 100L, nowWallClockMillis = 999_999L)
        // RUNNING以外は対象外でそのまま返る
        assertEquals(paused, rebased)
    }

    // --- 再起動の判定 ---
    // 計算の中では、elapsedRealtimeが基準より小さいときだけ再起動とみなす。
    // 再起動したと分かっている受け口だけが、壁時計の差分で張り直す

    private val wallStart = 1_700_000_000_000L

    @Test
    fun `elapsedRealtimeが基準と同じなら再起動とみなさず1小さければみなす`() {
        assertFalse(isRebootedSinceAnchor(anchorElapsedRealtime = 120_000L, nowElapsedRealtime = 120_000L))
        assertTrue(isRebootedSinceAnchor(anchorElapsedRealtime = 120_000L, nowElapsedRealtime = 119_999L))
    }

    @Test
    fun `時計を稼働時間より大きく進めても残り時間はずれない`() {
        // 起動から2分で10分のタイマーを始め、1分後に時計を3分進めた。進めた量(3分)は稼働時間(2分)より大きい
        val running = startTimer(id = 1L, label = "t", durationMillis = 600_000L, nowElapsedRealtime = 120_000L, nowWallClockMillis = wallStart)
        val nowElapsed = 180_000L
        val nowWall = wallStart + 60_000L + 180_000L
        assertFalse(isRebootedSinceAnchor(120_000L, nowElapsed))
        // 実際に経ったのは1分なので、残りは9分
        assertEquals(540_000L, remainingMillis(running, nowElapsed, nowWall))
        assertFalse(isDue(running, nowElapsed, nowWall))
    }

    @Test
    fun `時計を戻しても残り時間はずれない`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 600_000L, nowElapsedRealtime = 120_000L, nowWallClockMillis = wallStart)
        // 1分後に時計を1時間戻した
        assertEquals(540_000L, remainingMillis(running, 180_000L, wallStart + 60_000L - 3_600_000L))
    }

    @Test
    fun `再起動後に経過が基準を追い越したら受け口の張り直しで壁時計の差分を数える`() {
        // 起動から1分で15分のタイマーを始め、10分後に再起動した。新しい起動から2分の時点では、
        // elapsedRealtime(2分)が基準(1分)より大きいので、計算の中では再起動に気づけない
        val running = startTimer(id = 1L, label = "t", durationMillis = 900_000L, nowElapsedRealtime = 60_000L, nowWallClockMillis = wallStart)
        val nowElapsed = 120_000L
        val nowWall = wallStart + 600_000L + 120_000L
        assertFalse(isRebootedSinceAnchor(60_000L, nowElapsed))

        // 起動完了の受け口が張り直すと、壁時計で経った12分を引いて残り3分になる
        val rebased = rebaseTimerAfterReboot(running, nowElapsed, nowWall)
        assertEquals(180_000L, rebased.remainingMillisAtAnchor)
        assertEquals(nowElapsed, rebased.anchorElapsedRealtime)
        assertEquals(nowWall, rebased.anchorWallClockMillis)
        assertEquals(180_000L, remainingMillis(rebased, nowElapsed, nowWall))
    }

    @Test
    fun `再起動の後に張り直してから時計を直しても残り時間はずれない`() {
        // 上と同じく張り直した後、30秒後に時計を5分進めた
        val running = startTimer(id = 1L, label = "t", durationMillis = 900_000L, nowElapsedRealtime = 60_000L, nowWallClockMillis = wallStart)
        val rebased = rebaseTimerAfterReboot(running, 120_000L, wallStart + 720_000L)
        // 張り直した時点の残り3分から、実際に経った30秒だけ減る
        assertEquals(150_000L, remainingMillis(rebased, 150_000L, wallStart + 720_000L + 30_000L + 300_000L))
    }

    @Test
    fun `再起動をまたいで期限を過ぎたら0になった時刻は今にする`() {
        // 起動から1分で10秒のタイマーを始め、再起動後の起動から30秒の時点で気づいた(壁時計では10分後)
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 60_000L, nowWallClockMillis = wallStart)
        val nowElapsed = 30_000L
        val nowWall = wallStart + 600_000L
        assertTrue(isDue(running, nowElapsed, nowWall))
        val finished = finishTimer(running, nowElapsed, nowWall)
        assertEquals(nowElapsed, finished.anchorElapsedRealtime)
        assertEquals(0L, overdueMillis(finished, nowElapsed, nowWall))
    }

    // --- サービスを立てておくかの判定 ---

    @Test
    fun `動作中か鳴動中があれば数字が進むタイマーがある`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseTimer(running, nowElapsedRealtime = 1_000L, nowWallClockMillis = 1_000L)
        val finished = finishTimer(running, nowElapsedRealtime = 10_000L, nowWallClockMillis = 10_000L)
        assertTrue(hasTickingTimer(listOf(paused, running)))
        assertTrue(hasTickingTimer(listOf(paused, finished)))
        assertFalse(hasTickingTimer(listOf(paused)))
        assertFalse(hasTickingTimer(emptyList()))
    }

    // --- 画面を描き直す間隔 ---
    // 通知に出る秒とずれないよう、残り時間が次の秒へ変わる瞬間に合わせる

    @Test
    fun `残り時間の端数だけ待って描き直す`() {
        // 残り10.4秒。次に表示が10秒から9秒へ変わるのは0.4秒後
        val timer = startTimer(id = 1L, label = "t", durationMillis = 10_400L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        assertEquals(400L, millisUntilNextSecondBoundary(listOf(timer), 0L, 0L))
        // 0.3秒進むと、残りは0.1秒
        assertEquals(100L, millisUntilNextSecondBoundary(listOf(timer), 300L, 300L))
    }

    @Test
    fun `ちょうど区切りのときは1秒待つ`() {
        val timer = startTimer(id = 1L, label = "t", durationMillis = 10_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        assertEquals(1000L, millisUntilNextSecondBoundary(listOf(timer), 0L, 0L))
    }

    @Test
    fun `複数あるときは いちばん早く変わるものに合わせる`() {
        val a = startTimer(id = 1L, label = "a", durationMillis = 10_700L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val b = startTimer(id = 2L, label = "b", durationMillis = 30_200L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        assertEquals(200L, millisUntilNextSecondBoundary(listOf(a, b), 0L, 0L))
    }

    @Test
    fun `動いているタイマーが無ければ1秒待つ`() {
        val running = startTimer(id = 1L, label = "t", durationMillis = 10_400L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val paused = pauseTimer(running, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        assertEquals(1000L, millisUntilNextSecondBoundary(listOf(paused), 0L, 0L))
        assertEquals(1000L, millisUntilNextSecondBoundary(emptyList(), 0L, 0L))
    }
}

/**
 * 0になった瞬間から数え上げが始まることを確かめるテスト。
 *
 * 状態が鳴動中(FINISHED)へ変わるのはサービスが気づいた後で、数秒遅れることがある。
 * その間も画面が数え上げられること、遅れて切り替わっても数字が巻き戻らないことを固定する。
 */
class TimerOverdueTest {

    // 60秒のタイマーを、基準時刻1000で開始した状態
    private val running = TimerState(
        id = 1,
        label = "",
        totalMillis = 60_000L,
        remainingMillisAtAnchor = 60_000L,
        anchorElapsedRealtime = 1_000L,
        anchorWallClockMillis = 500_000L,
        runState = TimerRunState.RUNNING,
    )

    @Test
    fun `動作中でも0になっていなければ経過は0`() {
        assertEquals(0L, overdueMillis(running, 30_000L, 529_000L))
    }

    @Test
    fun `動作中で0を過ぎたら超過ぶんを返す`() {
        // 基準から62秒経過＝2秒の超過
        assertEquals(2_000L, overdueMillis(running, 63_000L, 562_000L))
    }

    @Test
    fun `一時停止中は経過を返さない`() {
        val paused = running.copy(runState = TimerRunState.PAUSED, remainingMillisAtAnchor = 10_000L)
        assertEquals(0L, overdueMillis(paused, 999_999L, 999_999L))
    }

    @Test
    fun `気づくのが遅れても数え上げが巻き戻らない`() {
        // 2秒遅れて鳴動中へ切り替わった
        val finished = finishTimer(running, 63_000L, 562_000L)
        // 切り替えた瞬間も、超過は2秒のまま
        assertEquals(2_000L, overdueMillis(finished, 63_000L, 562_000L))
        // その1秒後は3秒
        assertEquals(3_000L, overdueMillis(finished, 64_000L, 563_000L))
    }

    @Test
    fun `ちょうど0で切り替わったら経過も0から始まる`() {
        val finished = finishTimer(running, 61_000L, 560_000L)
        assertEquals(0L, overdueMillis(finished, 61_000L, 560_000L))
        assertEquals(1_000L, overdueMillis(finished, 62_000L, 561_000L))
    }
}
