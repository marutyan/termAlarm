package com.marutyan.termalarm.data

import android.content.Context

/**
 * Repositoryの組み立てを1か所へまとめる。
 *
 * 使う場所ごとにDaoを取り出して組み立てると、渡すDaoを間違えても気付きにくく、
 * データベースの取り方を変えるときに直し漏れが出る。
 *
 * 依存を注入する仕組みは使わない方針のため、代わりにこの入口を通す。
 */
object Repositories {

    // 以下はテーブルごとのRepositoryの入口。DBの接続は共有なので、呼ぶたびに作ってよい
    fun alarm(context: Context): AlarmRepository =
        AlarmRepository(db(context).alarmDao())

    fun timer(context: Context): TimerRepository =
        TimerRepository(db(context).timerDao())

    fun stopwatch(context: Context): StopwatchRepository =
        StopwatchRepository(db(context).stopwatchDao())

    fun settings(context: Context): SettingsRepository =
        SettingsRepository(db(context).appSettingsDao())

    fun wakeRecord(context: Context): WakeRecordRepository =
        WakeRecordRepository(db(context).ringRecordDao())

    // アプリ全体で共有するDB接続
    private fun db(context: Context): AlarmDatabase = AlarmDatabase.getInstance(context)
}
