package com.marutyan.termalarm.ui.settings

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.marutyan.termalarm.R
import com.marutyan.termalarm.ui.common.TOP_BAR_TOP_INSET
import com.marutyan.termalarm.ui.theme.HeadlineStyle
import com.marutyan.termalarm.ui.theme.customColors

/**
 * 設定画面で表示するポップアップピッカーの対象項目種別。
 * 徐々に音量を上げる、消音までの時間、二度寝チェックまでの選択に用いる。
 */
private enum class SettingsPickerType {
    FADE_IN,
    SILENCE_AFTER,
    WAKE_CHECK,
}

/**
 * 設定画面。design/Settings.dc.htmlの設計に基づき、アイコン・項目名・値の行を配置し、
 * アラーム・タイマー・見た目の3つのまとまりに整理して表示する。
 * 選択式の項目はタップでdesign/SettingsPicker.dc.htmlに基づく中央ポップアップを開き、決定で保存する。
 * 音はシステムの音選択画面、ミニゲームは別の画面で選ぶ。行の部品はSettingsRows.kt、ポップアップはSettingsPickerPopup.ktにある。
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
    onOpenGameList: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // タイマーの音選択で「アラームと同じ」へ戻す基準となる、現在のアラーム音のUri。
    // ピッカーのデフォルト行に渡す値と、選択結果がアラーム音と同じかを判定する比較対象を1か所に揃えるために保持する。
    // settings.alarmSoundUriがnullの場合は端末既定のアラーム音が鳴る仕様であるため、
    // RingtoneManager.getDefaultUriで取得した既定音のUriを採用し、既定音選択時も正しく一致判定できるようにしている。
    val currentAlarmSoundUri = settings.alarmSoundUri?.toUri()
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

    var currentPicker by rememberSaveable { mutableStateOf<SettingsPickerType?>(null) }

    // いま選んでいるのがアラームの音かタイマーの音か。ピッカーは1つを使い回すため、
    // 戻ってきた結果をどちらへ入れるかをここで覚えておく
    var pickingTimerSound by rememberSaveable { mutableStateOf(false) }

    // システムの音選択ピッカー。アラームとタイマーの両方で使う
    val soundPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.let { intent ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
        }
        if (pickingTimerSound) {
            val timerUri = if (uri == currentAlarmSoundUri) null else uri?.toString()
            viewModel.setTimerSoundUri(timerUri)
        } else {
            viewModel.setAlarmSoundUri(uri?.toString())
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                top = statusBarTop + TOP_BAR_TOP_INSET,
                start = 20.dp,
                end = 20.dp,
                bottom = 24.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 戻るボタンと見出し「設定」。下のナビから外れた画面なので、戻る道をここに置く
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(bottom = 6.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = MaterialTheme.customColors.subtleText,
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = TextStyle(
                    fontFamily = HeadlineStyle.fontFamily,
                    fontWeight = FontWeight.W300,
                    fontSize = 28.sp,
                    letterSpacing = (-0.01).em,
                    color = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }

        // 1. アラーム セクション
        SettingsSectionHeader(text = stringResource(R.string.settings_section_alarm))
        SettingsCard {
            // 音
            val currentSoundTitle = rememberSoundLabel(settings.alarmSoundUri)
            SettingsRow(
                icon = SettingsSoundIcon,
                title = stringResource(R.string.settings_sound_item_title),
                value = currentSoundTitle,
                isLast = false,
                onClick = {
                    pickingTimerSound = false
                    soundPickerLauncher.launch(soundPickerIntent(settings.alarmSoundUri))
                },
            )

            // バイブレーション
            SettingsSwitchRow(
                icon = SettingsVibrationIcon,
                title = stringResource(R.string.vibration_title),
                isChecked = settings.vibration,
                isLast = false,
                onCheckedChange = { viewModel.setVibration(it) },
            )

            // 徐々に音量を上げる
            SettingsRow(
                icon = SettingsFadeInIcon,
                title = stringResource(R.string.settings_fade_in_title),
                value = fadeInLabel(settings.fadeInSeconds),
                isLast = false,
                onClick = { currentPicker = SettingsPickerType.FADE_IN },
            )

            // 消音までの時間
            val silenceText = settings.silenceAfterMinutes?.let {
                stringResource(R.string.settings_minutes_format, it)
            } ?: stringResource(R.string.settings_picker_none)
            SettingsRow(
                icon = SettingsSilenceAfterIcon,
                title = stringResource(R.string.settings_silence_after_item_title),
                value = silenceText,
                isLast = false,
                onClick = { currentPicker = SettingsPickerType.SILENCE_AFTER },
            )

            // 二度寝チェックまで
            val wakeCheckText = stringResource(R.string.settings_minutes_format, settings.wakeCheckMinutes)
            SettingsRow(
                icon = SettingsWakeCheckIcon,
                title = stringResource(R.string.settings_wake_check_item_title),
                value = wakeCheckText,
                isLast = false,
                onClick = { currentPicker = SettingsPickerType.WAKE_CHECK },
            )

            // ミニゲーム
            val gamesCountText = stringResource(R.string.settings_mini_games_count_format, settings.enabledGames.size)
            SettingsRow(
                icon = SettingsMiniGamesIcon,
                title = stringResource(R.string.settings_mini_games_item_title),
                value = gamesCountText,
                isLast = true,
                onClick = onOpenGameList,
            )
        }

        // 2. タイマー セクション。アラームとは別の音を選べる
        SettingsSectionHeader(text = stringResource(R.string.settings_section_timer), topPadding = 10.dp)
        SettingsCard {
            // 選んでいなければアラームと同じ音で鳴るため、そのことが分かる表記にする
            val timerSoundLabel = rememberSoundLabel(settings.timerSoundUri)
            val timerSoundTitle = if (settings.timerSoundUri == null) {
                stringResource(R.string.settings_timer_sound_same_as_alarm)
            } else {
                timerSoundLabel
            }
            SettingsRow(
                icon = SettingsSoundIcon,
                title = stringResource(R.string.settings_timer_sound_item_title),
                value = timerSoundTitle,
                isLast = true,
                onClick = {
                    pickingTimerSound = true
                    soundPickerLauncher.launch(
                        soundPickerIntent(
                            currentUri = settings.timerSoundUri,
                            defaultUri = currentAlarmSoundUri,
                        )
                    )
                },
            )
        }

        // 3. 見た目 セクション
        SettingsSectionHeader(text = stringResource(R.string.settings_section_appearance), topPadding = 10.dp)
        SettingsCard {
            SettingsThemeRow(
                selectedTheme = settings.theme,
                onSelectTheme = { viewModel.setTheme(it) },
            )
        }
    }

    // 各種設定選択の中央ポップアップ
    currentPicker?.let { picker ->
        when (picker) {
            SettingsPickerType.FADE_IN -> {
                val options = listOf(0, 5, 10, 15, 20, 25, 30).map { sec ->
                    PickerOption(value = sec, label = fadeInLabel(sec))
                }
                SettingsPickerPopup(
                    title = stringResource(R.string.settings_fade_in_title),
                    icon = SettingsFadeInIcon,
                    options = options,
                    selectedValue = settings.fadeInSeconds,
                    onSelect = {
                        viewModel.setFadeInSeconds(it)
                        currentPicker = null
                    },
                    onDismiss = { currentPicker = null },
                )
            }
            SettingsPickerType.SILENCE_AFTER -> {
                val noneLabel = stringResource(R.string.settings_picker_none)
                val options = listOf<Int?>(null, 1, 5, 10, 15).map { min ->
                    val label = min?.let { stringResource(R.string.settings_minutes_format, it) } ?: noneLabel
                    PickerOption(value = min, label = label)
                }
                SettingsPickerPopup(
                    title = stringResource(R.string.settings_silence_after_item_title),
                    icon = SettingsSilenceAfterIcon,
                    options = options,
                    selectedValue = settings.silenceAfterMinutes,
                    onSelect = {
                        viewModel.setSilenceAfterMinutes(it)
                        currentPicker = null
                    },
                    onDismiss = { currentPicker = null },
                )
            }
            SettingsPickerType.WAKE_CHECK -> {
                val options = listOf(1, 3, 5, 10, 15).map { min ->
                    PickerOption(value = min, label = stringResource(R.string.settings_minutes_format, min))
                }
                SettingsPickerPopup(
                    title = stringResource(R.string.settings_wake_check_item_title),
                    icon = SettingsWakeCheckIcon,
                    options = options,
                    selectedValue = settings.wakeCheckMinutes,
                    onSelect = {
                        viewModel.setWakeCheckMinutes(it)
                        currentPicker = null
                    },
                    onDismiss = { currentPicker = null },
                )
            }
        }
    }
}

/**
 * 端末の音を選ぶ画面を開くIntentを作る。
 * アラームの音とタイマーの音で同じ作りにするため、ここだけで組み立てる。
 */
private fun soundPickerIntent(
    currentUri: String?,
    defaultUri: Uri? = null,
): Intent =
    Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        currentUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, it.toUri()) }
        defaultUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, it) }
    }
