package com.marutyan.termalarm.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.marutyan.termalarm.notification.runAsync

/**
 * TimerScheduler.setExactAndAllowWhileIdle()の発火先。予約はタイマーごとの完了予定時刻ちょうどに
 * 1回だけ届く。ここで期限が来たタイマーを鳴動中へ移し、音を鳴らすサービスを起こす。
 *
 * 動作中はTimerForegroundServiceも見回っているが、端末が深く眠っている間は見回りが遅れる。
 * 予約で起こされたここでも判定し、完了時刻ちょうどに鳴らす。
 * 複数のタイマーが同時に期限を迎える場合もまとめて処理する。
 *
 * ここで持つwakeLockは鳴動中への保存とサービスの起動の依頼までを守り、サービスを起こしたときは
 * 上限の時間まで持ち続ける。サービスは起きると自分でもwakeLockを持ち、音を用意し終えるまで守る
 * （TimerForegroundService.onStartCommand）。2つが重なる間があるので、受け渡しの隙間で眠らない。
 */
class TimerTriggerReceiver : BroadcastReceiver() {

    private companion object {
        // wakeLockの上限。サービスを起こしたときはこの時間で切れるまで持つため、長くしすぎない
        const val WAKE_LOCK_TIMEOUT_MILLIS = 10_000L

        // 電池の使用状況で、どこが端末を起こしていたかを見分けるための名前
        const val WAKE_LOCK_TAG = "termalarm:timer-trigger"
    }

    override fun onReceive(context: Context, intent: Intent) {
        // Doze中でもCPUを維持したまま、保存と鳴動の開始まで終わらせる
        val wakeLock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MILLIS)

        // Receiverが受け取るContextは短命なので、アプリ全体のものへ持ち替える
        val appContext = context.applicationContext
        runAsync {
            var serviceStarted = false
            try {
                if (TimerActions.markDueTimersFinished(appContext)) {
                    TimerForegroundService.start(appContext)
                    serviceStarted = true
                }
            } finally {
                // サービスを起こしたときは放さず、上限の時間で切れるのに任せる。
                // 起動の依頼は非同期で、ここで放すとサービスが自分のwakeLockを取るまでの間に眠ることがある
                if (!serviceStarted) runCatching { wakeLock.release() }
            }
        }
    }
}
