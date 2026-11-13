package com.marutyan.termalarm.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * データベースの移行が、保存済みの設定を保ったまま行われることを確かめるテスト。
 *
 * 移行を間違えると、利用者が選んだ音や配色、タームやタイマーが黙って消える。ここで実際に古い形の行を
 * 書き込んでから移行し、値が残っていることと、足した列が決めた値で始まることを固定する。
 */
@RunWith(AndroidJUnit4::class)
class AlarmDatabaseMigrationTest {

    private val databaseName = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AlarmDatabase::class.java,
    )

    @Test
    fun タイマーの音を足す移行で既存の設定が残る() {
        helper.createDatabase(databaseName, 1).use { db ->
            db.execSQL(
                "INSERT INTO app_settings " +
                    "(id, alarmSoundUri, vibration, fadeInSeconds, silenceAfterMinutes, " +
                    "wakeCheckMinutes, theme, enabledGames) " +
                    "VALUES (0, 'content://media/alarm/7', 1, 5, 10, 5, 'BLACK', 'ARITHMETIC,SHAKE_DEVICE')",
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            databaseName,
            2,
            true,
            AlarmDatabase.MIGRATION_1_2,
        )

        migrated.query(
            "SELECT alarmSoundUri, timerSoundUri, theme, enabledGames FROM app_settings WHERE id = 0",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("content://media/alarm/7", cursor.getString(0))
            // 足した列は空で始まる。空は「アラームと同じ音を使う」を表す
            assertTrue(cursor.isNull(1))
            assertEquals("BLACK", cursor.getString(2))
            assertEquals("ARITHMETIC,SHAKE_DEVICE", cursor.getString(3))
        }
    }

    @Test
    fun 二度寝チェックとタイマーの元の長さを足す移行で既存の行に既定値が入る() {
        helper.createDatabase(databaseName, 2).use { db ->
            db.execSQL(
                "INSERT INTO alarm_schedule " +
                    "(id, startMinutes, endMinutes, startIntervalMinutes, endIntervalMinutes, repeatDays, " +
                    "label, enabled, challengeTiming, challenge, wakeCheck, skippedSessionStart) " +
                    "VALUES (3, 420, 480, 5, 5, 0, '朝', 1, 'END_ONLY', 'EASY', 1, NULL)",
            )
            db.execSQL(
                "INSERT INTO ring_record " +
                    "(id, alarmId, sessionStart, scheduledAt, stoppedAt, stopMethod, occurrenceIndex) " +
                    "VALUES (1, 3, 20000, 1700000000000, 1700000060000, 'TAP', 2)",
            )
            // 延長済みのタイマー。移行の前は元の長さを持たないため、今の設定時間がそのまま写る
            db.execSQL(
                "INSERT INTO timer_state " +
                    "(id, label, totalMillis, remainingMillisAtAnchor, anchorElapsedRealtime, " +
                    "anchorWallClockMillis, runState) " +
                    "VALUES (5, '麺', 240000, 120000, 1000, 1700000000000, 'PAUSED')",
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            databaseName,
            3,
            true,
            AlarmDatabase.MIGRATION_2_3,
        )

        migrated.query("SELECT label, wakeCheck, pendingWakeCheckAt FROM alarm_schedule WHERE id = 3").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("朝", cursor.getString(0))
            assertEquals(1, cursor.getInt(1))
            // 既存のタームには予約中の二度寝チェックが無い
            assertTrue(cursor.isNull(2))
        }
        migrated.query("SELECT stopMethod, occurrenceIndex, isWakeCheck FROM ring_record WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("TAP", cursor.getString(0))
            assertEquals(2, cursor.getInt(1))
            // 既存の記録は通常の回として扱う
            assertEquals(0, cursor.getInt(2))
        }
        migrated.query("SELECT totalMillis, remainingMillisAtAnchor, originalTotalMillis FROM timer_state WHERE id = 5").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(240000L, cursor.getLong(0))
            assertEquals(120000L, cursor.getLong(1))
            assertEquals(240000L, cursor.getLong(2))
        }
    }

    @Test
    fun 版1から最新の版まで続けて移行できる() {
        helper.createDatabase(databaseName, 1).close()

        helper.runMigrationsAndValidate(
            databaseName,
            3,
            true,
            AlarmDatabase.MIGRATION_1_2,
            AlarmDatabase.MIGRATION_2_3,
        ).close()
    }
}
