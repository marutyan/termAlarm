package com.marutyan.termalarm.ui.stopwatch

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.marutyan.termalarm.data.StopwatchRepository
import com.marutyan.termalarm.domain.StopwatchLap
import com.marutyan.termalarm.domain.StopwatchRunState
import com.marutyan.termalarm.domain.StopwatchState
import com.marutyan.termalarm.domain.elapsedMillis
import com.marutyan.termalarm.domain.pauseStopwatch
import com.marutyan.termalarm.domain.recordLap
import com.marutyan.termalarm.domain.resetStopwatch
import com.marutyan.termalarm.domain.resumeStopwatch
import com.marutyan.termalarm.domain.startStopwatch
import com.marutyan.termalarm.stopwatch.StopwatchForegroundService
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * ストップウォッチタブの状態を持つViewModel。RepositoryのFlowをそのままUI状態として公開し、
 * 開始・一時停止・再開・ラップ・リセットの各操作を仲介する。
 * 操作は画面に出ている状態ではなく保存された状態をもとに決め、読み書きはRepositoryのトランザクションで行う。
 * 動作中になりうる操作の後はStopwatchForegroundService.ensureRunningを呼び、
 * 不要ならサービスが自分で止まる契約とする(timer機能のTimerViewModelと同じ方針)。
 */
class StopwatchViewModel(private val repository: StopwatchRepository, context: Context) : ViewModel() {

    // PendingIntent発行やサービス起動にはApplication Contextで十分なため、生成時点で切り替えて保持する
    private val appContext: Context = context.applicationContext

    // DBの変更が自動的に反映される状態。経過時間そのものは画面側で描画のたびに再計算する。
    // 読み込みが終わるまではnullを流す。先に初期状態を流すと、計測中でも一瞬「0:00」と「開始」が見えてしまう
    val state: StateFlow<StopwatchState?> = repository.observeState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // 刻んだラップの一覧。番号の昇順
    val laps: StateFlow<List<StopwatchLap>> = repository.observeLaps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // 保存された状態がIDLEのときだけ始める。計測中や一時停止中に押されても、経過を0へ戻さない
    fun start() = updateAndEnsureService { current, now, nowWall ->
        if (current.runState == StopwatchRunState.IDLE) startStopwatch(now, nowWall) else current
    }

    // 計測を止める。サービスは保存された状態を見て自分で止まるため、ここでは起こさない
    fun pause() = viewModelScope.launch {
        val (now, nowWall) = nowPair()
        repository.updateStateAtomically { pauseStopwatch(it, now, nowWall) }
    }

    // 一時停止した時点の経過時間から計測を続ける
    fun resume() = updateAndEnsureService(::resumeStopwatch)

    // リセットは経過時間を0に戻すと同時にラップも全て消す(docs/SPEC.md「ストップウォッチ」)
    fun reset() = viewModelScope.launch {
        val (now, nowWall) = nowPair()
        repository.resetAtomically(resetStopwatch(now, nowWall))
    }

    // 動作中(RUNNING)以外での呼び出しは無視する。画面側もRUNNING時だけ受け付けるが、保存された状態で確かめ直す
    fun lap() = viewModelScope.launch {
        val (now, nowWall) = nowPair()
        repository.addLapAtomically { current, previousLaps ->
            if (current.runState != StopwatchRunState.RUNNING) return@addLapAtomically null
            recordLap(elapsedMillis(current, now, nowWall), previousLaps)
        }
    }

    // 状態を書き換えた後、動作中になっていれば通知を出すサービスを起こす(不要ならサービスが自分で止まる)
    private fun updateAndEnsureService(transform: (StopwatchState, Long, Long) -> StopwatchState) =
        viewModelScope.launch {
            val (now, nowWall) = nowPair()
            repository.updateStateAtomically { transform(it, now, nowWall) }
            StopwatchForegroundService.ensureRunning(appContext)
        }

    // 操作した瞬間の時刻の組（elapsedRealtime、壁時計）。基準時刻は必ずこの2つを対で保存する
    private fun nowPair(): Pair<Long, Long> = SystemClock.elapsedRealtime() to System.currentTimeMillis()
}

// 依存注入フレームワークを使わないための手作りファクトリ
class StopwatchViewModelFactory(private val repository: StopwatchRepository, private val context: Context) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = StopwatchViewModel(repository, context) as T
}
