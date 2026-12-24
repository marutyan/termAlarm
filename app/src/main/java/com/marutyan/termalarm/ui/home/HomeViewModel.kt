package com.marutyan.termalarm.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.marutyan.termalarm.alarm.ScheduleStore
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import java.time.DayOfWeek
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * ホーム画面のデータ状態と操作イベントを管轄するViewModel。
 * AlarmRepositoryを通じてターム一覧を購読し、トグル状態の永続化を行うために用いる。
 */
class HomeViewModel(
    private val repository: AlarmRepository,
    // 保存と予約の入れ直しを対で行う窓口。省略できる形にすると、テストが副作用を見ない方へ倒れる
    private val scheduleStore: ScheduleStore,
) : ViewModel() {

    /** 登録されているタームの最新一覧を提供するStateFlow。通常アラーム（開始と終了が同じもの）は除外する。 */
    val terms: StateFlow<List<AlarmSchedule>> = repository.observeAll()
        .map { list -> list.filterNot { it.isSingleAlarm } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    /**
     * 指定されたタームの有効・無効状態を更新する。
     * 保存するだけでなく予約も入れ直す。保存だけだと、切り替えても鳴らない・鳴り続けるため。
     */
    fun toggleEnabled(schedule: AlarmSchedule, enabled: Boolean) {
        viewModelScope.launch {
            cardEditMutex.withLock { scheduleStore.setEnabled(schedule.id, enabled) }
        }
    }

    /**
     * カードの上の操作（有効・無効の切り替えと曜日の切り替え）を1件ずつ順に行うための鍵。
     * 曜日の保存は行全体を書き戻すため、続けて押したときに読み直しと書き込みが入れ違うと、
     * 先の操作の結果が古い行で上書きされて消える。
     */
    private val cardEditMutex = Mutex()

    /**
     * カードの上で押された曜日を、繰り返す曜日へ入れたり外したりする。
     * 編集画面を開かずにその場で直せるようにするために用いる。
     * 画面に出ている行は古いことがある（自動オフや「タームを終了」の直後など）ため、
     * 保存の直前に最新の行を読み、曜日だけを書き換える。
     */
    fun toggleDay(id: Long, day: DayOfWeek) {
        viewModelScope.launch {
            cardEditMutex.withLock {
                val latest = repository.getById(id) ?: return@withLock
                val days = if (day in latest.repeatDays) latest.repeatDays - day else latest.repeatDays + day
                scheduleStore.update(latest.copy(repeatDays = days))
            }
        }
    }

}

/**
 * HomeViewModelのインスタンスを生成するファクトリクラス。
 * 必要な依存リポジトリを注入してViewModelを初期化するために用いる。
 */
class HomeViewModelFactory(
    private val repository: AlarmRepository,
    private val scheduleStore: ScheduleStore,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(HomeViewModel::class.java)) {
            return HomeViewModel(repository, scheduleStore) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
