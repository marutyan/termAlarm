package com.marutyan.termalarm.ui.alarmedit

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.marutyan.termalarm.R
import com.marutyan.termalarm.alarm.NotificationPermission
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.domain.AppSettings
import com.marutyan.termalarm.ui.common.TermAlarmSwitch
import com.marutyan.termalarm.ui.common.clockTimePattern
import com.marutyan.termalarm.ui.common.formatClockMinutes
import com.marutyan.termalarm.ui.permission.isNotificationPermissionRequested
import com.marutyan.termalarm.ui.permission.setNotificationPermissionRequested
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily

/**
 * ターム編集画面の最上位Composable。design/TermEdit.dc.htmlを再現する。
 * 下から持ち上がるModalBottomSheet形式で構成し、時刻範囲、曜日、設定行、二度寝チェック、保存・削除ボタンを提供する。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditScreen(
    viewModel: AlarmEditViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uiState = viewModel.uiState

    // 二度寝チェックの説明に出す待ち時間。全体の設定で変えられるため、読んで反映する
    val wakeCheckMinutes by remember(context) { Repositories.settings(context).observe() }
        .collectAsStateWithLifecycle(initialValue = AppSettings())
        .let { state -> remember { derivedStateOf { state.value.wakeCheckMinutes } } }

    // 通知権限の要求ランチャー。初回保存時に要求し、結果受け取り後に保存を実行する
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        setNotificationPermissionRequested(context)
        viewModel.save()
    }

    // ターム保存時のアクション。初回保存時かつ未要求の場合は通知権限を先に求め、それ以外は直接保存する
    val onSave = {
        val shouldRequestPermission = NotificationPermission.isRuntimeRequestRequired() &&
            !NotificationPermission.isGranted(context) &&
            !isNotificationPermissionRequested(context)

        if (shouldRequestPermission) {
            notificationPermissionLauncher.launch(NotificationPermission.PERMISSION)
        } else {
            viewModel.save()
        }
    }

    // 保存または削除が完了したら閉じる。開いたタームが既に消えていた場合も閉じる
    LaunchedEffect(uiState.isSaved, uiState.isDeleted) {
        if (uiState.isSaved || uiState.isDeleted) onClose()
    }

    var showStartPicker by rememberSaveable { mutableStateOf(false) }
    var showEndPicker by rememberSaveable { mutableStateOf(false) }
    var showSinglePicker by rememberSaveable { mutableStateOf(false) }
    var showLabelDialog by rememberSaveable { mutableStateOf(false) }
    var showIntervalSheet by rememberSaveable { mutableStateOf(false) }
    var showChallengePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    // 半分の高さで止まると保存ボタンが画面の外に隠れることがあるため、最初から全体を出す
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onClose,
        modifier = modifier,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        val screenHeight = LocalConfiguration.current.screenHeightDp.dp
        // ターム編集シートの高さを画面の6割前後に設定する（デザイン TermEdit.dc.html に合わせる）
        val sheetMinHeight = screenHeight * 0.60f

        if (uiState.isLoading) {
            // 読み込みが終わるまでは中身を出さない。既定値の7:00–9:00が一瞬見えてしまうため
            Box(modifier = Modifier.fillMaxWidth().heightIn(min = sheetMinHeight))
            return@ModalBottomSheet
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sheetMinHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // 1. 時刻の範囲と有効・無効切り替え
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val timePattern = remember { clockTimePattern(false) }
                    if (uiState.isSingleAlarm) {
                        // 通常アラーム: 時刻を1つだけ選ばせる（開始と終了へ同じ時刻を入れる）
                        val singleText = formatClockMinutes(uiState.startMinutes, timePattern)
                        EditTimeText(
                            text = singleText,
                            contentDescription = stringResource(R.string.alarm_edit_time_description, singleText),
                            onClick = { showSinglePicker = true },
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            val startText = formatClockMinutes(uiState.startMinutes, timePattern)
                            val endText = formatClockMinutes(uiState.endMinutes, timePattern)
                            EditTimeText(
                                text = startText,
                                contentDescription = stringResource(R.string.term_edit_start_time_description, startText),
                                onClick = { showStartPicker = true },
                            )
                            // 前後の時刻を「開始時刻」「終了時刻」と読むため、区切りの記号は読ませない
                            Text(
                                text = "–",
                                fontSize = 20.sp,
                                color = MaterialTheme.customColors.subtleText,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                            EditTimeText(
                                text = endText,
                                contentDescription = stringResource(R.string.term_edit_end_time_description, endText),
                                onClick = { showEndPicker = true },
                            )
                        }
                    }

                    // タームの有効・無効スイッチ。絵だけでは何のスイッチか分からないため、読み上げる名前を付ける
                    val enabledSwitchDesc = stringResource(
                        if (uiState.isSingleAlarm) R.string.alarm_edit_enabled_switch_description else R.string.term_edit_enabled_switch_description,
                    )
                    TermAlarmSwitch(
                        checked = uiState.enabled,
                        onCheckedChange = viewModel::setEnabled,
                        modifier = Modifier.semantics { contentDescription = enabledSwitchDesc },
                        offTrackColor = MaterialTheme.colorScheme.outlineVariant,
                        animated = true,
                    )
                }

                // 2. 曜日（直径44dpの丸7つ、月から日の順で均等配置。当たり判定44dp以上を確保）
                EditDayRow(repeatDays = uiState.repeatDays, onToggleDay = viewModel::toggleDay)

                // 3. カード1枚にまとめた3行（ラベル、間隔、問題。各行58dp）
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        EditSettingRow(
                            icon = TermTagIcon,
                            title = stringResource(R.string.label_title),
                            value = uiState.label,
                            onClick = { showLabelDialog = true },
                        )
                        EditSettingDivider()

                        // 間隔（通常アラーム時は表示しない）
                        if (!uiState.isSingleAlarm) {
                            EditSettingRow(
                                icon = TermIntervalBarsIcon,
                                title = stringResource(R.string.term_edit_interval_label),
                                value = intervalSummaryText(uiState),
                                valueFontFamily = ibmPlexMonoFontFamily(400),
                                onClick = { showIntervalSheet = true },
                            )
                            EditSettingDivider()
                        }

                        EditSettingRow(
                            icon = TermQuestionCircleIcon,
                            title = stringResource(R.string.term_edit_challenge_label),
                            value = challengeSummaryText(uiState.challengeTiming, uiState.challenge),
                            onClick = { showChallengePicker = true },
                        )
                    }
                }

                // 4. カード1枚の二度寝チェック（58dp、左にアイコン、右に切り替え、下に説明1行）。
                // 見出しと説明とスイッチを1つの切り替えとして読ませるため、行全体で切り替えを受け持つ
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .toggleable(
                                value = uiState.wakeCheck,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(),
                                role = Role.Switch,
                                onValueChange = viewModel::setWakeCheck,
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            imageVector = TermWakeCheckIcon,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.customColors.subtleText,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.term_edit_wake_check_label),
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.term_edit_wake_check_desc, wakeCheckMinutes),
                                fontSize = 13.sp,
                                color = MaterialTheme.customColors.subtleText,
                            )
                        }
                        TermAlarmSwitch(
                            checked = uiState.wakeCheck,
                            onCheckedChange = null,
                            offTrackColor = MaterialTheme.colorScheme.outlineVariant,
                            animated = true,
                        )
                    }
                }

                // 保存できない理由。保存ボタンの近くに出し、押しても閉じない理由が分かるようにする。
                // 画面を見ていない人にも伝わるよう、出たときに読み上げさせる
                uiState.validationError?.let { error ->
                    Text(
                        text = validationErrorText(error),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                // 5. 削除と保存ボタン（ピル形）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 削除ボタン（既存タームの場合に表示）
                    if (uiState.id != null) {
                        EditPillButton(
                            text = stringResource(R.string.term_edit_delete),
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            horizontalPadding = 28.dp,
                            onClick = { showDeleteConfirm = true },
                        )
                    } else {
                        Spacer(modifier = Modifier.size(1.dp))
                    }

                    // 保存ボタン。保存中は押せなくし、二度押しで同じタームが2件できないようにする
                    EditPillButton(
                        text = stringResource(R.string.save),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        horizontalPadding = 36.dp,
                        onClick = onSave,
                        enabled = !uiState.isSaving,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // 間隔設定ポップアップ
            if (showIntervalSheet) {
                IntervalEditDialog(
                    startMinutes = uiState.startMinutes,
                    endMinutes = uiState.endMinutes,
                    initialIsVariable = uiState.isVariableInterval,
                    initialStartInterval = uiState.startIntervalMinutes,
                    initialEndInterval = uiState.endIntervalMinutes,
                    onDismiss = { showIntervalSheet = false },
                    onConfirm = { isVariable, startInt, endInt ->
                        viewModel.setInterval(isVariable, startInt, endInt)
                        showIntervalSheet = false
                    },
                )
            }
        }

        // --- サブ画面・ダイアログ ---

        // 単一時刻選択ダイアログ（通常アラーム用）
        if (showSinglePicker) {
            TimePickerDialogBox(
                initialMinutes = uiState.startMinutes,
                onDismiss = { showSinglePicker = false },
                onConfirm = { minutes ->
                    viewModel.setSingleMinutes(minutes)
                    showSinglePicker = false
                },
            )
        }

        // 開始時刻選択ダイアログ
        if (showStartPicker) {
            TimePickerDialogBox(
                initialMinutes = uiState.startMinutes,
                onDismiss = { showStartPicker = false },
                onConfirm = { minutes ->
                    viewModel.setStartMinutes(minutes)
                    showStartPicker = false
                },
            )
        }

        // 終了時刻選択ダイアログ
        if (showEndPicker) {
            TimePickerDialogBox(
                initialMinutes = uiState.endMinutes,
                onDismiss = { showEndPicker = false },
                onConfirm = { minutes ->
                    viewModel.setEndMinutes(minutes)
                    showEndPicker = false
                },
            )
        }

        // ラベル入力ポップアップ
        if (showLabelDialog) {
            LabelInputDialog(
                initialLabel = uiState.label,
                onDismiss = { showLabelDialog = false },
                onConfirm = { newLabel ->
                    viewModel.setLabel(newLabel)
                    showLabelDialog = false
                },
            )
        }

        // 問題選択ポップアップ
        if (showChallengePicker) {
            ChallengePickerDialog(
                initialTiming = uiState.challengeTiming,
                initialLevel = uiState.challenge,
                onDismiss = { showChallengePicker = false },
                onConfirm = { timing, level ->
                    viewModel.setChallenge(timing, level)
                    showChallengePicker = false
                },
            )
        }

        // 削除確認ダイアログ。タームと通常アラームで呼び方を合わせる
        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = {
                    Text(stringResource(if (uiState.isSingleAlarm) R.string.delete_alarm else R.string.delete_term))
                },
                text = {
                    Text(
                        stringResource(
                            if (uiState.isSingleAlarm) R.string.delete_alarm_confirm_message else R.string.delete_term_confirm_message,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDeleteConfirm = false
                            viewModel.delete()
                        },
                    ) {
                        Text(stringResource(R.string.term_edit_delete), color = MaterialTheme.colorScheme.primary)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }
    }
}
