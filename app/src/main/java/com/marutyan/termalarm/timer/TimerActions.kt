package com.marutyan.termalarm.timer

import android.content.Context
import android.os.SystemClock
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.data.TimerRepository
import com.marutyan.termalarm.domain.TimerState
import com.marutyan.termalarm.domain.extendTimer
import com.marutyan.termalarm.domain.finishTimer
import com.marutyan.termalarm.domain.hasTickingTimer
import com.marutyan.termalarm.domain.isDue
import com.marutyan.termalarm.domain.pauseTimer
import com.marutyan.termalarm.domain.isAnchorFromCurrentBoot
import com.marutyan.termalarm.domain.rebaseTimerAfterReboot
import com.marutyan.termalarm.domain.resetTimer
import com.marutyan.termalarm.domain.resumeTimer
import com.marutyan.termalarm.domain.startTimer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * タイマーの状態を変える操作を1か所へまとめる。
 *
 * 同じ操作を画面（TimerViewModel）、通知のボタン、期限が来たときの処理から呼ぶ。
 * どこから変えても「保存する → 完了時刻を予約し直す → 通知を出し直す」の3つが必ず揃うようにするため、
 * 呼び出し側それぞれに手順を書き写さない。
 */
object TimerActions {

    /**
     * 保存されたタイマーを読んでから書き戻すまでを、1つずつ順番に行うための鍵。
     * 画面や通知の操作と、期限が来たときの処理は別々のコルーチンから同じ行を書く。
     * 重なると、0になる瞬間に押した「+1分」が鳴動中への書き換えで上書きされて消えることがある。
     * すべての呼び出しは同じプロセスの中なので、この1つで足りる。
     */
    private val stateMutex = Mutex()

    /**
     * 新しいタイマーを始める。戻り値は作られたタイマーのid。
     *
     * 名前は空にしておく。以前は「0:05」のような設定時間の文字列を入れていたが、
     * 延長すると設定時間だけが変わって名前が古いまま残り、通知の見出しにも
     * その古い数字が出ていた。設定時間は保存された長さから作れば足りる。
     */
    suspend fun start(context: Context, durationMillis: Long): Long {
        val state = startTimer(
            id = 0L,
            label = "",
            durationMillis = durationMillis,
            nowElapsedRealtime = SystemClock.elapsedRealtime(),
            nowWallClockMillis = System.currentTimeMillis(),
        )
        val id = repository(context).add(state)
        TimerScheduler.reschedule(context, id)
        afterChange(context)
        return id
    }

    /**
     * 通知や画面の「停止」。鳴るのをやめ、延長する前の設定時間へ戻して一覧に残す。
     * 消すのは「×」の役目とする（純正の時計アプリも停止では消えない）。
     */
    suspend fun stop(context: Context, id: Long) {
        mutate(context, id, ::resetTimer)
    }

    /** 「×」。タイマーを一覧から消す。 */
    suspend fun delete(context: Context, id: Long) {
        stateMutex.withLock { repository(context).delete(id) }
        TimerScheduler.cancel(context, id)
        afterChange(context)
    }

    /** 通知や画面の「+1分」 */
    suspend fun extendOneMinute(context: Context, id: Long) {
        mutate(context, id) { state, now, wall -> extendTimer(state, 60_000L, now, wall) }
    }

    /** 通知や画面の「一時停止」 */
    suspend fun pause(context: Context, id: Long) {
        mutate(context, id, ::pauseTimer)
    }

    /** 通知や画面の「再開」 */
    suspend fun resume(context: Context, id: Long) {
        mutate(context, id, ::resumeTimer)
    }

    /**
     * 期限が来たタイマーを鳴動中へ移す。予約で起こされたときに呼ぶ。
     * 1つ鳴らすつもりで起こされても、同時に期限が来ているものはまとめて移す。
     * 戻り値は、この呼び出しで新しく鳴り始めたタイマーがあるかどうか。
     */
    suspend fun markDueTimersFinished(context: Context): Boolean {
        val repo = repository(context)
        val finishedIds = stateMutex.withLock {
            // 時刻は鍵を取った後で測る。待っている間に他の操作で延長されていれば、その結果で判定する
            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            // 予約の取り消しも鍵の中で行う。外で行うと、直後の「+1分」が入れ直した予約まで消してしまう
            repo.observeAll().first()
                .filter { isDue(it, nowElapsed, nowWall) }
                .onEach {
                    repo.update(finishTimer(it, nowElapsed, nowWall))
                    TimerScheduler.cancel(context, it.id)
                }
                .map { it.id }
        }
        if (finishedIds.isNotEmpty()) refreshNotification(context)
        return finishedIds.isNotEmpty()
    }

    /**
     * 端末の再起動やアプリの更新の後に、動作中のタイマーを立て直す。
     * 消えた完了の予約を入れ直し、止まっていた間に期限が過ぎたものは鳴動中へ移し、通知とサービスを出し直す。
     *
     * [rebooted]がtrueのとき（起動完了の受け口から呼ぶとき）だけ、残り時間を壁時計の差分で
     * 今のelapsedRealtimeへ張り直す。アプリの更新のように再起動していない契機で壁時計を使うと、
     * それまでに利用者が時計を変えた分だけ残り時間がずれる。
     */
    suspend fun restoreAfterRestart(context: Context, rebooted: Boolean) {
        val repo = repository(context)
        val runningIds = stateMutex.withLock {
            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            repo.getAllRunningOnce().map { state ->
                // ロック解除の前後で2回届く起動完了のうち、2回目では張り直さない（isAnchorFromCurrentBootの説明を参照）
                val alreadyRebased = isAnchorFromCurrentBoot(
                    state.anchorElapsedRealtime,
                    state.anchorWallClockMillis,
                    nowElapsed,
                    nowWall,
                )
                if (rebooted && !alreadyRebased) repo.update(rebaseTimerAfterReboot(state, nowElapsed, nowWall))
                state.id
            }
        }
        runningIds.forEach { TimerScheduler.reschedule(context, it) }
        markDueTimersFinished(context)
        afterChange(context)
    }

    // 状態を1件変えて、予約と通知を合わせ直す。読みと書きの間に他の操作が割り込まないよう鍵を取る
    private suspend fun mutate(context: Context, id: Long, transform: (TimerState, Long, Long) -> TimerState) {
        val repo = repository(context)
        stateMutex.withLock {
            val state = repo.getById(id) ?: return
            repo.update(transform(state, SystemClock.elapsedRealtime(), System.currentTimeMillis()))
        }
        TimerScheduler.reschedule(context, id)
        afterChange(context)
    }

    /** いまの一覧に合わせて通知を出し直す */
    suspend fun refreshNotification(context: Context) {
        TimerNotifications.refresh(context, repository(context).observeAll().first())
    }

    /**
     * 状態を変えた後に必ず行うこと。
     *
     * 数字が進むタイマー（動作中か、0を過ぎて数え上げているもの）が1件でもあれば、
     * 秒ごとに通知を出し直すサービスを起こす。
     *
     * 止めるのはサービス自身に任せる。通知を残すか消すかも同時に決める必要があり、
     * 判断を2か所へ置くと、止めたはずの通知が残るような食い違いが起きる。
     */
    suspend fun afterChange(context: Context) {
        refreshNotification(context)
        if (hasTickingTimer(repository(context).observeAll().first())) TimerForegroundService.start(context)
    }

    private fun repository(context: Context): TimerRepository =
        Repositories.timer(context)
}
