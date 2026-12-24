package com.marutyan.termalarm.notification

import android.content.BroadcastReceiver
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * BroadcastReceiverの中で、保存などの時間のかかる処理を安全に走らせる。
 *
 * onReceiveを抜けるとシステムはプロセスを止めてよいと判断するため、
 * そのまま非同期で始めると途中で消える。goAsync()で終わりを待たせる必要がある。
 * この手順をアラーム・タイマー・ストップウォッチの各受け口で書き写さないための置き場所。
 *
 * 失敗しても必ず終わりを知らせる。知らせないとシステムがプロセスを掴んだままになる。
 * 例外は記録して止める。外へ投げると、受け口1つの失敗で同じプロセスにある鳴動やタイマーごと落ちる。
 */
fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    val receiverName = javaClass.simpleName
    CoroutineScope(Dispatchers.Default).launch {
        try {
            block()
        } catch (e: CancellationException) {
            // 取り消しはコルーチンの正規の終わり方なので、失敗として扱わずそのまま伝える
            throw e
        } catch (e: Exception) {
            Log.e(receiverName, "受け口の非同期処理に失敗した", e)
        } finally {
            pending.finish()
        }
    }
}
