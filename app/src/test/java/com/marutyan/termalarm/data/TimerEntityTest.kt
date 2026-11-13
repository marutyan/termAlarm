package com.marutyan.termalarm.data

import com.marutyan.termalarm.domain.TimerRunState
import com.marutyan.termalarm.domain.startTimer
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * タイマーの状態とRoomの行の変換で、延長する前の元の設定時間が保たれることを確かめるテスト。
 * 元の長さは後からリセットで戻す先になるため、作成時と延長後の両方で値を固定する。
 */
class TimerEntityTest {

    @Test
    fun `作ったタイマーは元の長さが設定時間と同じで保存して読み直しても保たれる`() {
        val created = startTimer(id = 1L, label = "t", durationMillis = 180_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)

        val loaded = created.toEntity().toDomain()

        assertEquals(180_000L, loaded.originalTotalMillis)
        assertEquals(180_000L, loaded.totalMillis)
    }

    @Test
    fun `設定時間を変えた状態でも元の長さは作成時の値のまま保存される`() {
        val created = startTimer(id = 1L, label = "t", durationMillis = 180_000L, nowElapsedRealtime = 0L, nowWallClockMillis = 0L)
        val extended = created.copy(totalMillis = 240_000L, runState = TimerRunState.PAUSED)

        val loaded = extended.toEntity().toDomain()

        assertEquals(240_000L, loaded.totalMillis)
        assertEquals(180_000L, loaded.originalTotalMillis)
    }
}
