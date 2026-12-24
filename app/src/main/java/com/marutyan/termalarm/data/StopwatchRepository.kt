package com.marutyan.termalarm.data

import com.marutyan.termalarm.domain.StopwatchLap
import com.marutyan.termalarm.domain.StopwatchState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * ストップウォッチの永続化を担うリポジトリ。公開APIはdomain.StopwatchState/StopwatchLapのみを扱い、
 * Room固有の型(Entity)をstopwatch/ui層に漏らさない(data.TimerRepositoryと同じ方針)。
 * 状態の遷移計算はdomain層(StopwatchCalculator)の責務とし、ここでは読み書きと、その排他だけを行う。
 */
class StopwatchRepository(private val dao: StopwatchDao) {

    // 行がまだ無い(初回起動時)場合はStopwatchState.INITIALを返す
    fun observeState(): Flow<StopwatchState> =
        dao.observeState().map { it?.toDomain() ?: StopwatchState.INITIAL }

    // 今の状態を1回だけ読む。行がまだ無ければStopwatchState.INITIALを返す
    suspend fun getStateOnce(): StopwatchState = dao.getStateOnce()?.toDomain() ?: StopwatchState.INITIAL

    // 状態を書き込む。今の値をもとに変えるときは、先に読んだ値で上書きしないよう[updateStateAtomically]を使う
    suspend fun updateState(state: StopwatchState) = dao.upsertState(state.toEntity())

    /**
     * いまの状態を読み、[transform]の結果を書き込むまでを1つのトランザクションで行う。
     * 画面に出ている状態ではなく保存された状態をもとに決めるため、読み込み前の表示や
     * 別の操作と重なっても、計測中の値を古い値で上書きしない。
     */
    suspend fun updateStateAtomically(transform: (StopwatchState) -> StopwatchState) {
        dao.runInTransaction {
            val current = getStateOnce()
            val next = transform(current)
            if (next != current) updateState(next)
        }
    }

    // ラップを番号の昇順で流す。DBの変更が自動的に反映される
    fun observeLaps(): Flow<List<StopwatchLap>> =
        dao.observeLaps().map { entities -> entities.map { it.toDomain() } }

    // ラップを1回だけ読む
    suspend fun getLapsOnce(): List<StopwatchLap> = dao.getLapsOnce().map { it.toDomain() }

    /**
     * 状態と既存のラップを読み、[makeLap]が返したラップを1件足すまでを1つのトランザクションで行う。
     * [makeLap]がnullを返したら何も足さない（動作中でないときなど）。
     * 連打しても番号が重ならず、リセットと重なっても消したはずのラップが残らない。
     */
    suspend fun addLapAtomically(makeLap: (StopwatchState, List<StopwatchLap>) -> StopwatchLap?) {
        dao.runInTransaction {
            val lap = makeLap(getStateOnce(), getLapsOnce()) ?: return@runInTransaction
            addLap(lap)
        }
    }

    // 状態の書き換えと全ラップの削除を1つのトランザクションで行う。リセットに使う
    suspend fun resetAtomically(state: StopwatchState) {
        dao.runInTransaction {
            dao.clearLaps()
            updateState(state)
        }
    }

    // ラップを1件足す。番号の重なりを防ぐため、画面からは[addLapAtomically]を通す
    suspend fun addLap(lap: StopwatchLap) = dao.insertLap(lap.toEntity())
}
