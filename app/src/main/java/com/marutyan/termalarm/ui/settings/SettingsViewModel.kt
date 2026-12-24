package com.marutyan.termalarm.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.marutyan.termalarm.data.SettingsRepository
import com.marutyan.termalarm.domain.AppSettings
import com.marutyan.termalarm.domain.AppTheme
import com.marutyan.termalarm.domain.GameType
import com.marutyan.termalarm.domain.canToggleGame
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 設定画面の状態を持つViewModel。変更はすべて[SettingsRepository.update]へ「どう変えるか」だけを渡し、
 * 保存されている値を読み直してから書き換える。表示用の[settings]（読み込み前は既定値）を元に保存しないため、
 * 続けて操作したときや読み込みの前に操作したときに、ほかの項目を消さない。
 */
class SettingsViewModel(
    private val repository: SettingsRepository,
) : ViewModel() {

    // 画面に出す設定。読み込みが終わるまでは既定値を流すため、保存の元の値には使わない
    val settings: StateFlow<AppSettings> = repository.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    // 保存されている値にtransformを当てて保存する。項目ごとの保存処理を増やさないため、変更はすべてここを通す
    private fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repository.update(transform) }
    }

    // 以下は画面の項目ごとの保存。それぞれ対応する1項目だけを書き換える。音のnullは、アラームでは既定の音、
    // タイマーではアラームと同じ音を表す。消音までの時間のnullは自動で止めないことを表す
    fun setAlarmSoundUri(uri: String?) = update { it.copy(alarmSoundUri = uri) }
    fun setTimerSoundUri(uri: String?) = update { it.copy(timerSoundUri = uri) }
    fun setVibration(enabled: Boolean) = update { it.copy(vibration = enabled) }
    fun setFadeInSeconds(seconds: Int) = update { it.copy(fadeInSeconds = seconds) }
    fun setSilenceAfterMinutes(minutes: Int?) = update { it.copy(silenceAfterMinutes = minutes) }
    fun setWakeCheckMinutes(minutes: Int) = update { it.copy(wakeCheckMinutes = minutes) }

    /**
     * アプリ全体の配色テーマを更新する。
     * NAVY / LIGHT / BLACK / DYNAMICの指定値をDBに保存するために用いる。
     */
    fun setTheme(theme: AppTheme) = update { it.copy(theme = theme) }

    /**
     * 指定されたミニゲームの有効/無効を切り替える。
     * この端末で出題できる種類が0になる外し方は[canToggleGame]が拒み、そのときは何も変えない。
     * 判定は保存されている最新の値に対して行う。
     */
    fun toggleGame(game: GameType, hasAccelerometer: Boolean) = update { current ->
        val enabled = current.enabledGames
        when {
            !canToggleGame(enabled, game, hasAccelerometer) -> current
            game in enabled -> current.copy(enabledGames = enabled - game)
            else -> current.copy(enabledGames = enabled + game)
        }
    }
}

// 依存注入フレームワークを使わないための手作りファクトリ
class SettingsViewModelFactory(
    private val repository: SettingsRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(repository) as T
}
