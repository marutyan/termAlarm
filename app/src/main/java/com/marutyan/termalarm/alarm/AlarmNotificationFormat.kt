package com.marutyan.termalarm.alarm

import android.content.Context
import androidx.annotation.StringRes
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.remainingOccurrenceCount
import com.marutyan.termalarm.ui.common.clockTimePattern
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 鳴動中の通知と「次のアラーム」の通知に出す時刻の書式。純正の「3:45 (日)」に合わせ、時刻と曜日を1行で示す。
 * 2つの通知で書式が食い違わないよう、ここへまとめる。時刻の部分はアプリ共通の24時間表記に従う。
 */
internal fun alarmNotificationTimeFormatter(): DateTimeFormatter =
    DateTimeFormatter.ofPattern(clockTimePattern() + "（E）", Locale.getDefault())

/**
 * 通知の本文。「7:05（日）・あと24回」のように、鳴る時刻とタームの残り回数を並べる。
 * 単発に退化しているアラーム（残り0回）では回数を出さず、純正と同じく時刻だけにする。
 *
 * @param withRemainingRes 時刻(%1$s)と残り回数(%2$d)を受け取る文字列。通知の種類ごとに別の文字列を持つため呼び出し側が選ぶ
 */
internal fun alarmNotificationText(
    context: Context,
    schedule: AlarmSchedule,
    at: ZonedDateTime,
    @StringRes withRemainingRes: Int,
): String {
    val time = at.format(alarmNotificationTimeFormatter())
    val remaining = remainingOccurrenceCount(schedule, at)
    return if (remaining > 0) context.getString(withRemainingRes, time, remaining) else time
}
