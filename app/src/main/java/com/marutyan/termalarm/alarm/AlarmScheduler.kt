package com.marutyan.termalarm.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.marutyan.termalarm.MainActivity
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.isOneShotSessionFinished
import com.marutyan.termalarm.domain.nextTriggerAfterFiring
import com.marutyan.termalarm.domain.remainingOccurrenceCount
import com.marutyan.termalarm.domain.shouldCheckOneShotFinishedOnStop
import com.marutyan.termalarm.domain.shouldPerformWakeCheck
import com.marutyan.termalarm.domain.shouldRestoreWakeCheck
import com.marutyan.termalarm.domain.withOneShotStartRule
import com.marutyan.termalarm.domain.wakeCheckTime
import com.marutyan.termalarm.domain.nextTrigger
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/**
 * AlarmSchedulerがAlarmManagerへ入れる予約の種類。
 * どの種類もrequestCodeはアラームのidで、actionで区別する。actionが違えば別のPendingIntentとして
 * 扱われるため、同じidでも取り違えは起きない。受け口はどれもAlarmTriggerReceiver。
 */
internal enum class AlarmReservation(val action: String?) {
    // 鳴動そのもの。actionは付けない
    RINGING(null),

    // 事前通知（「次のアラーム」）を出す時刻に起きるための予約
    UPCOMING(ACTION_UPCOMING),

    // 範囲の最後の回を止めた後に1回だけ鳴らす二度寝チェック
    WAKE_CHECK(ACTION_WAKE_CHECK),
}

/**
 * タームの保存（編集画面の保存、曜日の切り替えなど）で取り消す予約の種類を返す。
 * beforeは保存済みの内容で、無ければnull。afterは保存する内容。
 * オンのまま保存するなら何も取り消さず、予約の入れ直しに任せる。
 * オンからオフにしたなら、利用者が切ったので二度寝チェックまですべて取り消す。
 * もともとオフ（鳴り終わって自動でオフになったなど）なら、最後の回の後の二度寝チェックは残す。
 * どの場合も、二度寝チェックを切った保存なら確認の予約を取り消す。残すと切ったのに鳴り、再起動の後にも戻る。
 * 本番とテスト用の差し替えとで同じ規則を通すため、ここだけで決める。
 */
internal fun reservationsToCancelOnSave(before: AlarmSchedule?, after: AlarmSchedule): Set<AlarmReservation> {
    val byEnabled = when {
        after.enabled -> emptySet()
        before?.enabled == true -> AlarmReservation.entries.toSet()
        else -> AlarmScheduler.RESERVATIONS_WITHOUT_NEXT
    }
    return if (after.wakeCheck) byEnabled else byEnabled + AlarmReservation.WAKE_CHECK
}

/**
 * AlarmManagerへの予約登録・解除をすべて担う。1件のAlarmScheduleにつき常に「次の1回」だけを
 * setAlarmClock()で登録し、全回を一括登録しない（docs/SPEC.md「予約の方式」）。
 *
 * **鳴る時刻を変える保存は、必ずこの object を通すこと。**
 * 「保存する」と「予約を入れ直す」を呼び出し側それぞれに任せると、片方だけ呼ぶ経路が必ず生まれる。
 * 実際に、一覧の切り替えとタームの終了で予約の入れ直しが漏れ、切り替えても鳴らない・
 * 終了させても次の1回が鳴る、という不具合が起きた。
 * そのため保存と予約をここで対にし、[setEnabled] [updateSchedule] [onSessionEnded] を入口とする。
 * 画面からは[ScheduleStore]を通して呼ぶ。呼び出し側から Repository の書き込みを直接行わないこと。
 */
object AlarmScheduler {

    // 予約の失敗をlogcatで探すときの目印
    private const val LOG_TAG = "AlarmScheduler"

    // 事前通知を出し始める、鳴動時刻からの前倒し時間。純正の時計アプリに合わせて2時間とする
    private val UPCOMING_LEAD: Duration = Duration.ofHours(2)

    /**
     * 次に鳴る回が無くなったときに片付ける予約。
     * 二度寝チェックは含めない。確認は最後の回を止めた後に鳴るもので、その時点のタームには
     * 次に鳴る回が無い。ここに含めると、アプリの起動や時刻の変更で全予約を入れ直したときに確認まで消える。
     */
    internal val RESERVATIONS_WITHOUT_NEXT: Set<AlarmReservation> =
        setOf(AlarmReservation.RINGING, AlarmReservation.UPCOMING)

    /**
     * 「タームを終了」で取り消す予約。そのセッションでは二度寝チェックをしない（docs/SPEC.md「二度寝チェック」）ため、
     * 最後の回を止めたときに入った確認も消す。鳴動と事前通知は、この後の次回の入れ直しで決まる。
     */
    internal val RESERVATIONS_CANCELLED_ON_SESSION_END: Set<AlarmReservation> =
        setOf(AlarmReservation.WAKE_CHECK)

    // 指定idのアラームをRepositoryから読み直し、次の1回を再計算して登録し直す。
    // 削除済み・見つからない場合は予約を取り消すだけにする
    suspend fun reschedule(context: Context, id: Long) {
        val schedule = repository(context).getById(id)
        if (schedule == null) {
            cancel(context, id)
        } else {
            scheduleNextOccurrence(context, schedule)
        }
    }

    /**
     * 鳴り始める直前に、次の1回だけを予約する。firedAtは発火した回の予定時刻。
     *
     * 停止したときに予約していると、記録の書き込みで失敗した・鳴動中にプロセスが落ちた・
     * 強制停止された、といったときに鎖が切れ、そのタームが二度と鳴らなくなる。
     * 事前通知はここでは触らない。鳴っている最中に「次のアラーム」を出し直すと、
     * 鳴動側が消したものが後から復活して残ってしまう。
     */
    suspend fun scheduleNextBeforeRinging(context: Context, id: Long, firedAt: ZonedDateTime) {
        val schedule = repository(context).getById(id) ?: return
        val next = nextTriggerAfterFiring(schedule, firedAt, ZonedDateTime.now()) ?: return
        registerAlarmClock(context, id, AlarmReservation.RINGING, next)
    }

    /**
     * 全アラームの予約を再計算して登録し直す。再起動・時刻の変更・アプリの起動・権限の許可などを契機に使う。
     *
     * 二度寝チェックは、予約したときに保存した時刻（pendingWakeCheckAt）から戻す。
     * その時刻がまだ来ていなければ予約し直し、過ぎていれば鳴らさずに保存した時刻を消す。
     * 再起動で電源が切れていた間に過ぎた確認を後から鳴らすと、もう起きている利用者を驚かせるため。
     */
    suspend fun rescheduleAll(context: Context) {
        val now = ZonedDateTime.now()
        // 1件で失敗しても残りを止めない。1つの取りこぼしで他のアラームまで
        // 鳴らなくなる方が被害が大きい。ただし原因を追えるよう記録は残す
        repository(context).observeAll().first().forEach { schedule ->
            runCatching {
                scheduleNextOccurrence(context, schedule)
                restorePendingWakeCheck(context, schedule, now)
            }.onFailure { Log.e(LOG_TAG, "予約の入れ直しに失敗した id=${schedule.id}", it) }
        }
    }

    // 保存しておいた二度寝チェックの予約を、戻すべきなら入れ直し、過ぎているか確認を切っていれば捨てる
    private suspend fun restorePendingWakeCheck(context: Context, schedule: AlarmSchedule, now: ZonedDateTime) {
        val atMillis = schedule.pendingWakeCheckAt ?: return
        if (shouldRestoreWakeCheck(schedule, now)) {
            registerWakeCheck(context, schedule.id, ZonedDateTime.ofInstant(Instant.ofEpochMilli(atMillis), now.zone))
        } else {
            cancelReservations(context, schedule.id, setOf(AlarmReservation.WAKE_CHECK))
        }
    }

    /**
     * 二度寝チェックが鳴ったときに呼ぶ。予約はもう使われたので、再起動の後に戻す元の時刻を消す。
     * 消さないと、再起動のたびに過ぎた時刻として判定され続ける。
     */
    suspend fun onWakeCheckFired(context: Context, id: Long) {
        repository(context).setPendingWakeCheck(id, null)
    }

    /**
     * 指定idの予約をすべて取り消す。鳴動・事前通知・二度寝チェックの予約と、掲示中の事前通知を片付ける。
     * 利用者がオフにしたとき、削除したときに使う。切ったのに後から確認が鳴ると驚かせるため、
     * 二度寝チェックとその保存した時刻もここで消す。
     */
    suspend fun cancel(context: Context, id: Long) {
        cancelReservations(context, id, AlarmReservation.entries)
    }

    /**
     * 有効・無効を切り替え、予約もそれに合わせる。
     * 保存だけだと、オンにしても鳴らず、オフにしても鳴り続ける。
     * オンにするときは、一回きりのタームが範囲の途中なら翌日から鳴らす（AlarmRepository.turnOn()）。
     */
    suspend fun setEnabled(context: Context, id: Long, enabled: Boolean) {
        val repo = repository(context)
        if (enabled) {
            repo.turnOn(id, ZonedDateTime.now())
            reschedule(context, id)
        } else {
            repo.setEnabled(id, false)
            cancel(context, id)
        }
    }

    /**
     * タームの内容を保存し、予約もそれに合わせる。
     * 時刻・間隔・曜日のどれが変わっても、次に鳴る回は変わりうる。
     * オンにした保存、時刻を変えた保存、曜日をすべて外した保存では、一回きりのタームが範囲の途中なら翌日から鳴らす（[withOneShotStartRule]）。
     */
    suspend fun updateSchedule(context: Context, schedule: AlarmSchedule) {
        val repo = repository(context)
        val before = repo.getById(schedule.id)
        repo.update(withOneShotStartRule(before, schedule, ZonedDateTime.now()))
        // どれを取り消すかは[reservationsToCancelOnSave]が決める
        cancelReservations(context, schedule.id, reservationsToCancelOnSave(before, schedule))
        if (schedule.enabled) reschedule(context, schedule.id)
    }

    /**
     * タームを新しく登録し、予約も入れる。登録したidを返す。
     * 一回きりのタームを範囲の途中で作ったときは、翌日から鳴らす（[withOneShotStartRule]）。
     */
    suspend fun addSchedule(context: Context, schedule: AlarmSchedule): Long {
        val id = repository(context).add(withOneShotStartRule(null, schedule, ZonedDateTime.now()))
        reschedule(context, id)
        return id
    }

    /**
     * 予約・事前通知・二度寝チェックとその保存した時刻を取り消してから、タームを削除する。
     * 先に行を消すと、二度寝チェックの時刻を消す書き込みの宛先が無くなる。
     */
    suspend fun deleteSchedule(context: Context, id: Long) {
        cancel(context, id)
        val repo = repository(context)
        val schedule = repo.getById(id) ?: return
        repo.delete(schedule)
    }

    /**
     * 鳴動画面の「停止」、および無操作タイムアウト時に呼ぶ。
     * 曜日を指定していないタームはここで鳴り終わりを判定し、自分でオフにする。
     * そうでなければ次の1回を予約し直す。
     * 二度寝チェックを止めたときと、今日を飛ばす印の付いたセッションの回を止めたときは、
     * 鳴り終わりを判定しない（[shouldCheckOneShotFinishedOnStop]）。
     */
    suspend fun onStopped(
        context: Context,
        id: Long,
        occurrenceAt: ZonedDateTime = ZonedDateTime.now(),
        isWakeCheck: Boolean = false,
    ) {
        val schedule = repository(context).getById(id)
        val disabled = schedule != null &&
            shouldCheckOneShotFinishedOnStop(schedule, occurrenceAt, isWakeCheck) &&
            disableIfOneShotFinished(context, id)
        if (!disabled) {
            reschedule(context, id)
        }
        // 二度寝チェックを止めたときは、もう一度チェックを入れない。そのセッションはここで終わる
        if (schedule != null && !isWakeCheck) {
            scheduleWakeCheckIfSessionDone(context, schedule, occurrenceAt)
        }
    }

    /**
     * 範囲の最後の回を止めたときだけ、二度寝チェックを1回予約する。
     *
     * 範囲の中では間隔で鳴り続けるため、途中に確認を挟むと役目が重なる。
     * だから範囲の外に1回だけ置く（docs/SPEC.md「二度寝チェック」）。
     * 「タームを終了」で終わらせたセッションでは確認しない。その判定は
     * [shouldPerformWakeCheck] が skippedSessionStart を見て行う。
     */
    private suspend fun scheduleWakeCheckIfSessionDone(
        context: Context,
        schedule: AlarmSchedule,
        occurrenceAt: ZonedDateTime,
    ) {
        if (!shouldPerformWakeCheck(schedule, occurrenceAt)) return
        // まだ範囲の中に鳴る回が残っているなら、最後の回ではない
        if (remainingOccurrenceCount(schedule, occurrenceAt) > 0) return
        val minutes = Repositories.settings(context).observe().first().wakeCheckMinutes
        val at = wakeCheckTime(schedule, ZonedDateTime.now(), minutes) ?: return
        registerWakeCheck(context, schedule.id, at)
    }

    /**
     * 二度寝チェックを予約し、再起動の後に戻せるよう時刻を保存する。
     * 鳴らす予約なので、通常の鳴動と同じく確実な方法で登録する。予約できなかったときは時刻を残さない。
     */
    private suspend fun registerWakeCheck(context: Context, id: Long, at: ZonedDateTime) {
        val registered = registerAlarmClock(context, id, AlarmReservation.WAKE_CHECK, at)
        repository(context).setPendingWakeCheck(id, if (registered) at.toInstant().toEpochMilli() else null)
    }

    /**
     * 曜日を指定していないタームのぶんが鳴り終わっていたら、オフにして予約を片付ける。
     * オフにしたときだけtrueを返す。
     * 利用者が切ったわけではなく、最後の回を止めた直後でもあるため、二度寝チェックの予約は残す。
     */
    private suspend fun disableIfOneShotFinished(context: Context, id: Long): Boolean {
        val repo = repository(context)
        val schedule = repo.getById(id) ?: return false
        if (!isOneShotSessionFinished(schedule, ZonedDateTime.now())) return false
        repo.setEnabled(id, false)
        cancelReservations(context, id, RESERVATIONS_WITHOUT_NEXT)
        return true
    }

    /**
     * 当日のタームを終了する。
     * occurrenceAt が属するセッションを飛ばす印を付けて保存し、次回を予約し直す。
     * 曜日を指定していないタームで、もう鳴る回が無ければオフにする。
     */
    suspend fun onSessionEnded(context: Context, id: Long, occurrenceAt: ZonedDateTime) {
        // 終了の規則と保存はAlarmRepository.endTodaySession()に一本化する
        val ended = repository(context).endTodaySession(id, occurrenceAt, ZonedDateTime.now()) ?: return
        cancelReservations(context, id, RESERVATIONS_CANCELLED_ON_SESSION_END)
        // オフになったタームは次の回が無いため、鳴動と事前通知の予約が片付く
        scheduleNextOccurrence(context, ended)
    }

    private suspend fun scheduleNextOccurrence(context: Context, schedule: AlarmSchedule) {
        val now = ZonedDateTime.now()

        val next = nextTrigger(schedule, now)
        if (next == null) {
            cancelReservations(context, schedule.id, RESERVATIONS_WITHOUT_NEXT)
        } else if (registerAlarmClock(context, schedule.id, AlarmReservation.RINGING, next)) {
            refreshUpcomingNotification(context, schedule, next, now)
        } else {
            // 権限が無く予約できなかった。鳴らない時刻を「次のアラーム」として知らせない
            cancelReservations(context, schedule.id, setOf(AlarmReservation.UPCOMING))
        }
    }

    /**
     * 事前通知（「次のアラーム」）の面倒を見る。純正の時計アプリと同じく鳴動の2時間前から出すため、
     * まだ2時間より前なら通知を消したうえで、出す時刻に起きるための予約だけを入れておく。
     */
    private fun refreshUpcomingNotification(
        context: Context,
        schedule: AlarmSchedule,
        next: ZonedDateTime,
        now: ZonedDateTime,
    ) {
        val showFrom = next.minus(UPCOMING_LEAD)
        if (now.isBefore(showFrom)) {
            AlarmNotifications.cancelUpcoming(context, schedule.id)
            registerUpcomingWake(context, schedule.id, showFrom)
        } else {
            AlarmNotifications.postUpcoming(context, schedule, next)
        }
    }

    // 事前通知を出す時刻に一度だけ起きるための予約。鳴らすわけではないので、
    // 正確さより電池を優先するsetAndAllowWhileIdle()で足りる（多少ずれても通知が出る時刻が前後するだけ）
    private fun registerUpcomingWake(context: Context, id: Long, at: ZonedDateTime) {
        alarmManager(context).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            at.toInstant().toEpochMilli(),
            pendingIntent(context, id, AlarmReservation.UPCOMING),
        )
    }

    /**
     * setAlarmClock()で厳密な時刻に1回だけ予約する。Doze中も確実に発火し、ステータスバーに次のアラームが表示される。
     * 予約できたときだけtrueを返す。
     */
    private fun registerAlarmClock(
        context: Context,
        id: Long,
        reservation: AlarmReservation,
        at: ZonedDateTime,
    ): Boolean {
        // 権限が無い状態でsetAlarmClock()を呼ぶとSecurityExceptionになるため、無ければ予約しない。
        // 権限が戻ったときの再予約は、AlarmRescheduleReceiverが権限の変化を受けて、
        // またはui層がcanScheduleExactAlarms()を確認してrescheduleAll()を呼ぶ
        if (!ExactAlarmPermission.isGranted(context)) return false
        val triggerAtMillis = at.toInstant().toEpochMilli()
        val info = AlarmManager.AlarmClockInfo(triggerAtMillis, showPendingIntent(context, id))
        alarmManager(context).setAlarmClock(info, pendingIntent(context, id, reservation, triggerAtMillis))
        return true
    }

    /**
     * 指定した種類の予約を取り消す。予約だけを消して残りを放っておかないよう、付随するものもここで片付ける。
     * 事前通知の予約を消すときは掲示中の事前通知も消す。残すと、もう鳴らない時刻を通知欄で知らせ続ける。
     * 二度寝チェックを消すときは保存した時刻も消す。残すと、再起動の後に取り消したはずの確認が戻る。
     */
    private suspend fun cancelReservations(context: Context, id: Long, reservations: Collection<AlarmReservation>) {
        reservations.forEach { alarmManager(context).cancel(pendingIntent(context, id, it)) }
        if (AlarmReservation.UPCOMING in reservations) AlarmNotifications.cancelUpcoming(context, id)
        if (AlarmReservation.WAKE_CHECK in reservations) repository(context).setPendingWakeCheck(id, null)
    }

    private fun alarmManager(context: Context): AlarmManager =
        context.getSystemService(AlarmManager::class.java)

    private fun repository(context: Context): AlarmRepository =
        Repositories.alarm(context)

    /**
     * AlarmManagerが発火時に送るPendingIntent。requestCodeをidにすることでアラームごとに別々の予約として扱い、
     * 種類は[AlarmReservation.action]で区別する。
     * triggerAtMillisは鳴らす予約にだけ渡し、鳴動画面の残り回数・次回時刻の基準にする。
     * 取り消すときは省略してよい（extraはPendingIntentの同一判定に使われない）。
     */
    private fun pendingIntent(
        context: Context,
        id: Long,
        reservation: AlarmReservation,
        triggerAtMillis: Long? = null,
    ): PendingIntent {
        val intent = Intent(context, AlarmTriggerReceiver::class.java)
            .setAction(reservation.action)
            .putExtra(EXTRA_ALARM_ID, id)
        if (triggerAtMillis != null) intent.putExtra(EXTRA_TRIGGER_AT_MILLIS, triggerAtMillis)
        return PendingIntent.getBroadcast(
            context,
            id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    // ステータスバーの「次のアラーム」表示をタップしたときに開く画面。アプリの入口(MainActivity)を指す
    private fun showPendingIntent(context: Context, id: Long): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(
            context,
            id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
