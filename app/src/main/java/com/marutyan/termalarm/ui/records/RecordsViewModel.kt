package com.marutyan.termalarm.ui.records

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.WakeRecordRepository
import com.marutyan.termalarm.domain.SessionRecord
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/**
 * 記録画面で表示対象とする集計期間の種別。
 * 今週(月曜〜日曜)と直近30日の切り替えに用いる。
 */
enum class RecordsPeriod {
    THIS_WEEK,
    LAST_30_DAYS,
}

/**
 * 週の棒グラフで1日分の描画状態を表すUIモデル。
 * 曜日名、棒の高さ比率(0..1)、表示数値、完了・今日・未来の状態種別を保持する。
 */
data class WeeklyBarUiModel(
    val dayOfWeekText: String,
    val valueText: String,
    val heightRatio: Float,
    val isDone: Boolean,
    val isToday: Boolean,
    val isFuture: Boolean,
    val isWarningColor: Boolean,
)

/**
 * 1日ごとの実績一覧行を表すUIモデル。
 * 日付、起床回数、所要時間および強調色フラグを保持する。
 */
data class DailyRowUiModel(
    val dateText: String,
    val occurrenceText: String,
    val durationText: String,
    val isWarningOccurrence: Boolean,
    val isOngoing: Boolean,
)

/**
 * 記録画面全体の表示状態を保持するデータクラス。
 * 選択期間、3つの集計指標、週棒グラフデータ、日別一覧行をUIへ渡すために用いる。
 */
data class RecordsUiState(
    val selectedPeriod: RecordsPeriod = RecordsPeriod.THIS_WEEK,
    val averageOccurrence: Double? = null,
    val averageDurationMinutes: Double? = null,
    /**
     * 前の期間（今週なら先週、直近30日なら前の30日）との平均起床回数の差。
     * 継続による改善度合いを把握できるようにするために保持する。
     * 指標カードの3つ目に符号付き（減っていれば主役色、増えていれば警告色）で表示する。どちらかの期間に実績がない場合は null。
     */
    val averageOccurrenceDiff: Double? = null,
    val weekDateRangeText: String = "",
    val weeklyBars: List<WeeklyBarUiModel> = emptyList(),
    val dailyRows: List<DailyRowUiModel> = emptyList(),
    val isEmpty: Boolean = true,
)

/**
 * 記録画面のビジネスロジックと状態管理を担当するViewModel。
 * WakeRecordRepositoryからセッション記録を取得し、domainの集計関数を通じて指標やグラフデータを算出する。
 *
 * [alarmRepository]は今は使っていない。呼び出し側（画面の組み立てと計測テスト）を変えずに済むよう引数だけ残している。
 * [currentDate]は今日の日付を流すFlow。日付が変わったら集計範囲と「今日」の表示を作り直す。テストでは差し替える。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecordsViewModel(
    private val wakeRecordRepository: WakeRecordRepository,
    @Suppress("UNUSED_PARAMETER") alarmRepository: AlarmRepository,
    currentDate: Flow<LocalDate> = currentDateFlow(),
) : ViewModel() {

    private val selectedPeriod = MutableStateFlow(RecordsPeriod.THIS_WEEK)

    val uiState: StateFlow<RecordsUiState> = combine(selectedPeriod, currentDate) { period, today -> period to today }
        .flatMapLatest { (period, today) -> observeUiState(period, today) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            RecordsUiState(),
        )

    /**
     * 表示対象の集計期間（今週 / 直近30日）を切り替える。
     * 画面上部のタブ操作時に呼び出される。
     */
    fun selectPeriod(period: RecordsPeriod) {
        selectedPeriod.value = period
    }

    /**
     * 選んだ期間と今日の日付から、必要な3つの期間のセッションを監視してUIStateを流す。
     * 3つは、選んだ期間、週グラフ用の今週、平均起床回数の差を出すための前の期間。
     */
    private fun observeUiState(period: RecordsPeriod, today: LocalDate): Flow<RecordsUiState> {
        val range = periodRange(period, today)
        val week = weekOf(today)
        val previousRange = previousPeriodRange(period, today)

        val currentSessionsFlow = wakeRecordRepository.observeSessionsBetween(range.from, range.to)
        // 今週を選んでいるときは、選んだ期間と週グラフの範囲が同じなので同じFlowを使う
        val weekSessionsFlow = if (period == RecordsPeriod.THIS_WEEK) {
            currentSessionsFlow
        } else {
            wakeRecordRepository.observeSessionsBetween(week.from, week.to)
        }
        val previousSessionsFlow = wakeRecordRepository.observeSessionsBetween(previousRange.from, previousRange.to)

        return combine(
            currentSessionsFlow,
            weekSessionsFlow,
            previousSessionsFlow,
        ) { sessions, weekSessions, previousSessions ->
            buildUiState(period, today, week, sessions, weekSessions, previousSessions)
        }
    }

    /**
     * 取得したセッションデータからUIStateを組み立てる。
     * 現在と前の期間の平均の差、週棒グラフ、1日ごとの一覧行をまとめる。
     */
    private fun buildUiState(
        period: RecordsPeriod,
        today: LocalDate,
        week: DateRange,
        sessions: List<SessionRecord>,
        weekSessions: List<SessionRecord>,
        previousSessions: List<SessionRecord>,
    ): RecordsUiState {
        val averages = wakeRecordRepository.calculateAverages(sessions)
        val previousAverages = wakeRecordRepository.calculateAverages(previousSessions)

        // どちらかの期間に起床の実績が無ければ、差は出さない
        val averageOccurrenceDiff = if (averages != null && previousAverages != null) {
            averages.averageOccurrence - previousAverages.averageOccurrence
        } else {
            null
        }

        return RecordsUiState(
            selectedPeriod = period,
            averageOccurrence = averages?.averageOccurrence,
            averageDurationMinutes = averages?.averageDurationMinutes,
            averageOccurrenceDiff = averageOccurrenceDiff,
            weekDateRangeText = weekRangeText(week),
            weeklyBars = buildWeeklyBars(week, today, weekSessions),
            dailyRows = buildDailyRows(sessions),
            isEmpty = sessions.isEmpty(),
        )
    }
}

/**
 * RecordsViewModelを生成するファクトリクラス。
 * 必要なリポジトリの依存関係を渡してViewModelをインスタンス化する。
 */
class RecordsViewModelFactory(
    private val wakeRecordRepository: WakeRecordRepository,
    private val alarmRepository: AlarmRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        RecordsViewModel(wakeRecordRepository, alarmRepository) as T
}
