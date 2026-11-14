package com.marutyan.termalarm.ui.alarmedit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.marutyan.termalarm.alarm.ScheduleStore
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.ChallengeLevel
import com.marutyan.termalarm.domain.ChallengeTiming
import com.marutyan.termalarm.domain.occurrenceCount
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 間隔選択チップに並べる既定値。これ以外の値は「他」から任意指定する。 */
val INTERVAL_PRESETS_MINUTES = listOf(1, 3, 5, 10, 15)

/** 任意指定できる間隔の最小値(1分)。0分以下のアラーム鳴動を防ぐために必要。 */
const val CUSTOM_INTERVAL_MIN = 1

/** 任意指定できる間隔の最大値(120分)。極端に長い間隔による計算不正を防ぐために必要。 */
const val CUSTOM_INTERVAL_MAX = 120

/** 新しく作るタームと通常アラームの既定の開始時刻(7:00)。深夜0時からの経過分。 */
const val DEFAULT_START_MINUTES = 7 * 60

/** 新しく作るタームの既定の終了時刻(9:00)。深夜0時からの経過分。 */
const val DEFAULT_END_MINUTES = 9 * 60

/** 保存を妨げる入力エラーの種類。ViewModelに文字列を持たせずUI側で解決するために用いる。 */
enum class AlarmEditValidationError {
    /** 間隔が正の値でない */
    INTERVAL_NOT_POSITIVE,
    /** 間隔が範囲に対して大きすぎて2回以上鳴らない */
    INTERVAL_TOO_LARGE,
    /** タームの開始と終了が同じ時刻。保存すると通常アラームに変わり、ホームから消えてしまう */
    SAME_START_AND_END,
}

/**
 * 「他」で入力された間隔の文字列を分へ変える。1〜120分の範囲外や数値でない場合はnullを返す。
 * 範囲外の値を黙って別の値へ置き換えると、入れた値と違う間隔で保存されるため、受け付けずにOKを押せなくする。
 */
internal fun parseCustomIntervalMinutes(input: String): Int? =
    input.toIntOrNull()?.takeIf { it in CUSTOM_INTERVAL_MIN..CUSTOM_INTERVAL_MAX }

/**
 * タームとして2回以上鳴らない間隔か。間隔の画面の「決定」と保存時の検証で同じ規則を使うために置く。
 * 開始と終了が同じ時刻のときは別のエラーとして扱うため、ここではfalseを返す。
 */
internal fun isIntervalTooLarge(schedule: AlarmSchedule): Boolean =
    !schedule.isSingleAlarm && occurrenceCount(schedule) <= 1

/**
 * ターム編集画面の入力状態を表すデータクラス。
 * 新規作成(id=null)と既存編集(id!=null)の両方を保持し、加速間隔や二度寝チェックなどの全設定を管理する。
 */
data class AlarmEditUiState(
    val id: Long? = null,
    val startMinutes: Int = DEFAULT_START_MINUTES,
    val endMinutes: Int = DEFAULT_END_MINUTES,
    val isSingleAlarm: Boolean = false,
    val isVariableInterval: Boolean = false,
    val startIntervalMinutes: Int = 5,
    val endIntervalMinutes: Int = 5,
    val repeatDays: Set<DayOfWeek> = emptySet(),
    val label: String = "",
    val enabled: Boolean = true,
    val challengeTiming: ChallengeTiming = ChallengeTiming.NEVER,
    val challenge: ChallengeLevel = ChallengeLevel.EASY,
    val wakeCheck: Boolean = false,
    val isLoading: Boolean = false,
    val validationError: AlarmEditValidationError? = null,
    // 保存の処理中。二度押しで新規のタームが2件できないよう、この間の保存は受け付けない
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    // 削除した、または開いたタームが既に消えていた。どちらもシートを閉じる
    val isDeleted: Boolean = false,
) {
    /**
     * UI状態を永続化・計算用のAlarmScheduleへ変換する。
     * skippedSessionStartは編集画面から変更しないため既存値をそのまま保持する。
     */
    fun toSchedule(existingSkippedSessionStart: LocalDate?): AlarmSchedule = AlarmSchedule(
        id = id ?: 0L,
        startMinutes = startMinutes,
        endMinutes = endMinutes,
        startIntervalMinutes = startIntervalMinutes,
        endIntervalMinutes = if (isVariableInterval) endIntervalMinutes else startIntervalMinutes,
        repeatDays = repeatDays,
        label = label,
        enabled = enabled,
        skippedSessionStart = existingSkippedSessionStart,
        challengeTiming = challengeTiming,
        challenge = challenge,
        wakeCheck = wakeCheck,
    )
}

/**
 * ターム追加・編集画面のViewModel。
 * スケジュールの読み込み、各入力値の更新、入力検証、保存および削除処理を担う。
 */
class AlarmEditViewModel(
    private val repository: AlarmRepository,
    // 保存と予約の入れ直しを対で行う窓口。テストから予約の呼び出しを確かめられるよう差し替えられる形で受け取る
    private val scheduleStore: ScheduleStore,
    alarmId: Long?,
    isSingleAlarm: Boolean = false,
) : ViewModel() {

    var uiState by mutableStateOf(
        AlarmEditUiState(
            id = alarmId,
            isLoading = alarmId != null,
            isSingleAlarm = isSingleAlarm,
            // 通常アラームは開始と終了を同じ時刻にする
            endMinutes = if (isSingleAlarm && alarmId == null) DEFAULT_START_MINUTES else DEFAULT_END_MINUTES,
        ),
    )
        private set

    // 開いた時点の有効・無効。保存時に、利用者がシートで切り替えたかどうかを見分けるために持つ
    private var loadedEnabled: Boolean = true

    // 保存済みの内容（新規なら初期値）。閉じるときに、保存していない変更があるかを比べる基準にする
    private var savedContent: AlarmSchedule = uiState.toSchedule(existingSkippedSessionStart = null)

    /**
     * 保存していない変更があるか。シートを閉じようとしたときに確認を出すかどうかの判断に使う。
     * 保存する値（[AlarmEditUiState.toSchedule]）どうしで比べるため、加速を選んで同じ分数に戻した場合など、
     * 保存しても結果が変わらない操作は変更として数えない。読み込み中と、保存・削除の後は変更なしとする。
     */
    val hasUnsavedChanges: Boolean
        get() {
            val state = uiState
            if (state.isLoading || state.isSaving || state.isSaved || state.isDeleted) return false
            return state.toSchedule(existingSkippedSessionStart = null) != savedContent
        }

    init {
        if (alarmId != null) {
            viewModelScope.launch {
                val schedule = repository.getById(alarmId)
                uiState = if (schedule != null) {
                    loadedEnabled = schedule.enabled
                    val single = isSingleAlarm || schedule.isSingleAlarm
                    AlarmEditUiState(
                        id = schedule.id,
                        startMinutes = schedule.startMinutes,
                        endMinutes = if (single) schedule.startMinutes else schedule.endMinutes,
                        isSingleAlarm = single,
                        isVariableInterval = schedule.startIntervalMinutes != schedule.endIntervalMinutes,
                        startIntervalMinutes = schedule.startIntervalMinutes,
                        endIntervalMinutes = schedule.endIntervalMinutes,
                        repeatDays = schedule.repeatDays,
                        label = schedule.label,
                        enabled = schedule.enabled,
                        challengeTiming = schedule.challengeTiming,
                        challenge = schedule.challenge,
                        wakeCheck = schedule.wakeCheck,
                        isLoading = false,
                    ).also { loaded -> savedContent = loaded.toSchedule(existingSkippedSessionStart = null) }
                } else {
                    // 開く前に削除されていた。空の新規入力として見せると別のタームを作ってしまうため閉じる
                    uiState.copy(isLoading = false, isDeleted = true)
                }
            }
        }
    }

    /**
     * 通常アラーム用の単一時刻(0..1439分)を設定する。
     * 開始時刻と終了時刻に同じ値を設定し、1回のみ鳴動するアラームとして整合性を保つために用いる。
     */
    fun setSingleMinutes(minutes: Int) {
        uiState = revalidate(uiState.copy(startMinutes = minutes, endMinutes = minutes))
    }

    /** 開始時刻(0..1439分)を設定する。 */
    fun setStartMinutes(minutes: Int) {
        uiState = revalidate(uiState.copy(startMinutes = minutes))
    }

    /** 終了時刻(0..1439分)を設定する。 */
    fun setEndMinutes(minutes: Int) {
        uiState = revalidate(uiState.copy(endMinutes = minutes))
    }

    /** 間隔の種別(等間隔/加速)と値を一括設定する。値は1〜120分へ丸める。 */
    fun setInterval(isVariable: Boolean, startInterval: Int, endInterval: Int) {
        val clampedStart = startInterval.coerceIn(CUSTOM_INTERVAL_MIN, CUSTOM_INTERVAL_MAX)
        val clampedEnd = endInterval.coerceIn(CUSTOM_INTERVAL_MIN, CUSTOM_INTERVAL_MAX)
        uiState = revalidate(
            uiState.copy(
                isVariableInterval = isVariable,
                startIntervalMinutes = clampedStart,
                endIntervalMinutes = if (isVariable) clampedEnd else clampedStart,
            ),
        )
    }

    /** 曜日の有効・無効をトグルする。 */
    fun toggleDay(day: DayOfWeek) {
        val days = uiState.repeatDays.toMutableSet().apply {
            if (!add(day)) remove(day)
        }
        uiState = uiState.copy(repeatDays = days)
    }

    /** タームの有効・無効を切り替える。 */
    fun setEnabled(enabled: Boolean) {
        uiState = uiState.copy(enabled = enabled)
    }

    /** タームのラベルを設定する。 */
    fun setLabel(label: String) {
        uiState = uiState.copy(label = label)
    }

    /** 解除チャレンジのタイミングと難易度を設定する。 */
    fun setChallenge(timing: ChallengeTiming, level: ChallengeLevel) {
        uiState = uiState.copy(challengeTiming = timing, challenge = level)
    }

    /** 二度寝チェックの有無を設定する。 */
    fun setWakeCheck(wakeCheck: Boolean) {
        uiState = uiState.copy(wakeCheck = wakeCheck)
    }

    /**
     * 保存前の入力検証を行う。
     * タームは開始と終了が別の時刻で、2回以上鳴ることを確かめる。通常アラームは時刻が1つなので確かめない。
     */
    private fun revalidate(state: AlarmEditUiState): AlarmEditUiState {
        val error = when {
            state.startIntervalMinutes <= 0 || (state.isVariableInterval && state.endIntervalMinutes <= 0) ->
                AlarmEditValidationError.INTERVAL_NOT_POSITIVE
            state.isSingleAlarm -> null
            state.startMinutes == state.endMinutes -> AlarmEditValidationError.SAME_START_AND_END
            isIntervalTooLarge(state.toSchedule(null)) -> AlarmEditValidationError.INTERVAL_TOO_LARGE
            else -> null
        }
        return state.copy(validationError = error)
    }

    /**
     * タームの変更または新規登録を保存する。
     * 保存中・読み込み中は何もしない。二度押しで新規のタームが2件できるのを防ぐため。
     */
    fun save() {
        if (uiState.isSaving || uiState.isLoading || uiState.isSaved) return
        val validated = revalidate(uiState)
        if (validated.validationError != null) {
            uiState = validated
            return
        }
        uiState = validated.copy(isSaving = true)
        viewModelScope.launch {
            // 保存の途中でシートが閉じてViewModelが破棄されても、書き込みと予約を途中で止めない
            val savedId = withContext(NonCancellable) { persist(validated) }
            uiState = if (savedId != null) {
                // 登録したidを持たせる。持たせないと、続けてもう一度押したときにもう1件できてしまう
                uiState.copy(id = savedId, isSaving = false, isSaved = true)
            } else {
                // 編集中に別の場所で削除されていた
                uiState.copy(isSaving = false, isDeleted = true)
            }
        }
    }

    /**
     * 入力内容を書き込み、予約を合わせる。保存したidを返す。編集中に行が削除されていた場合はnullを返す。
     *
     * 既存の行は保存の直前に読み直し、編集画面で扱わない列は最新の値を使う。
     * 開いた時点の値で上書きすると、編集中に起きた自動オフや「タームを終了」を元に戻してしまうため。
     * 有効・無効は、シートで切り替えた場合だけその値を使う。
     */
    private suspend fun persist(state: AlarmEditUiState): Long? {
        val id = state.id
        if (id == null) {
            return scheduleStore.add(state.toSchedule(existingSkippedSessionStart = null))
        }
        val latest = repository.getById(id) ?: return null
        val enabled = if (state.enabled != loadedEnabled) state.enabled else latest.enabled
        scheduleStore.update(
            state.toSchedule(existingSkippedSessionStart = latest.skippedSessionStart).copy(enabled = enabled),
        )
        return id
    }

    /** タームを削除する。 */
    fun delete() {
        val id = uiState.id ?: return
        if (uiState.isSaving) return
        viewModelScope.launch {
            withContext(NonCancellable) { scheduleStore.delete(id) }
            uiState = uiState.copy(isDeleted = true)
        }
    }
}

/** 依存注入を用いずにViewModelを生成するファクトリクラス。通常アラームとしての起動フラグを保持する。 */
class AlarmEditViewModelFactory(
    private val repository: AlarmRepository,
    private val scheduleStore: ScheduleStore,
    private val alarmId: Long?,
    private val isSingleAlarm: Boolean = false,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        AlarmEditViewModel(repository, scheduleStore, alarmId, isSingleAlarm) as T
}
