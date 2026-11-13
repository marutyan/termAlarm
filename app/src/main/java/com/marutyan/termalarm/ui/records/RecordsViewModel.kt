package com.marutyan.termalarm.ui.records

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.data.SettingsRepository
import com.marutyan.termalarm.data.WakeRecordRepository
import com.marutyan.termalarm.ui.common.clockTimePattern
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZonedDateTime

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
 * isDoneはその日の結果が決まって塗りつぶしの棒で描く日を表し、起床した日と、鳴ったのに全部放置した日の両方でtrueになる。
 */
data class WeeklyBarUiModel(
    val dayOfWeekText: String,
    val valueText: String,
    val heightRatio: Float,
    val isDone: Boolean,
    val isToday: Boolean,
    val isFuture: Boolean,
    val isWarningColor: Boolean,
    // 結果がまだ決まっていない進行中のセッションの日か。日をまたぐタームでは今日でない日も点線で描くために使う
    val isOngoing: Boolean,
)

/**
 * 1日ごとの実績一覧行を表すUIモデル。
 * 日付、タームの名前、起床回数、所要時間および強調色フラグを保持する。
 * 同じ日に複数のタームがあればタームごとに1行になるため、termNameで見分ける。タームが削除されていればnull。
 */
data class DailyRowUiModel(
    val dateText: String,
    val termName: String?,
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
 * WakeRecordRepositoryからセッション記録を、AlarmRepositoryからタームの設定を取得し、指標やグラフデータを算出する。
 *
 * [settingsRepository]からは自動消音までの分数を読み、進行中の判定の上限に使う。
 * nullなら設定を読めないものとして、上限を置かずに最後の回の記録が書かれるまで進行中とする。
 * [currentTime]は分ごとの現在時刻を流すFlow。日付が変わったら集計範囲と「今日」を、
 * 範囲が終わったら「進行中」の表示を作り直す。[clockPattern]はタームの時刻の範囲を書く書式を返す。
 * どちらもテストでは差し替える。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecordsViewModel(
    private val wakeRecordRepository: WakeRecordRepository,
    private val alarmRepository: AlarmRepository,
    private val settingsRepository: SettingsRepository? = null,
    private val currentTime: Flow<ZonedDateTime> = currentTimeFlow(),
    private val clockPattern: () -> String = { clockTimePattern() },
) : ViewModel() {

    private val selectedPeriod = MutableStateFlow(RecordsPeriod.THIS_WEEK)

    // 集計範囲は日付だけで決まるため、分ごとの時刻から日付が変わったときだけ流す
    private val currentDate: Flow<LocalDate> = currentTime.map { it.toLocalDate() }.distinctUntilChanged()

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
     * 選んだ期間と今日の日付から、必要な3つの期間のセッションとタームの設定を監視してUIStateを流す。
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
            observeSessionContext(),
        ) { sessions, weekSessions, previousSessions, context ->
            buildUiState(
                period = period,
                today = today,
                week = week,
                entries = toSessionEntries(sessions, context),
                weekEntries = toSessionEntries(weekSessions, context),
                previousEntries = toSessionEntries(previousSessions, context),
            )
        }
    }

    /**
     * セッションの判定に使うタームの設定、現在時刻、自動消音までの分数をまとめて流す。
     */
    private fun observeSessionContext(): Flow<SessionContext> {
        val silenceAfterMinutesFlow: Flow<Int?> =
            settingsRepository?.observe()?.map { it.silenceAfterMinutes } ?: flowOf(null)
        return combine(alarmRepository.observeAll(), currentTime, silenceAfterMinutesFlow) { schedules, now, silenceAfterMinutes ->
            SessionContext(schedules.associateBy { it.id }, now, clockPattern(), silenceAfterMinutes)
        }
    }

    /**
     * 判定を添えたセッションからUIStateを組み立てる。
     * 進行中のセッションを除いた平均と前の期間との差、週棒グラフ、1日ごとの一覧行をまとめる。
     */
    private fun buildUiState(
        period: RecordsPeriod,
        today: LocalDate,
        week: DateRange,
        entries: List<SessionEntry>,
        weekEntries: List<SessionEntry>,
        previousEntries: List<SessionEntry>,
    ): RecordsUiState {
        val averages = wakeRecordRepository.calculateAverages(finishedSessions(entries))
        val previousAverages = wakeRecordRepository.calculateAverages(finishedSessions(previousEntries))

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
            weeklyBars = buildWeeklyBars(week, today, weekEntries),
            dailyRows = buildDailyRows(entries),
            isEmpty = entries.isEmpty(),
        )
    }
}

/**
 * RecordsViewModelを生成するファクトリクラス。
 * 必要なリポジトリの依存関係を渡してViewModelをインスタンス化する。
 * settingsRepositoryを渡さないと、進行中の判定に自動消音までの分数の上限が付かない。
 */
class RecordsViewModelFactory(
    private val wakeRecordRepository: WakeRecordRepository,
    private val alarmRepository: AlarmRepository,
    private val settingsRepository: SettingsRepository? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        RecordsViewModel(wakeRecordRepository, alarmRepository, settingsRepository) as T
}
