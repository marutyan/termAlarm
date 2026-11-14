package com.marutyan.termalarm.ui.alarmedit

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.SheetValue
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
import kotlinx.coroutines.launch

/**
 * ターム編集画面の最上位Composable。design/TermEdit.dc.htmlを再現する。
 * 下から持ち上がるModalBottomSheet形式で構成し、時刻範囲、曜日、設定行、二度寝チェック、保存・削除ボタンを提供する。
 * 見出しの×と下端の削除・保存は常に見せ、保存していない変更があるまま閉じようとしたときは確認を出す。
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
    // 保存していない変更があるまま閉じようとしたときの確認。回転しても出したままにする
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }

    // 確認で「閉じる」を選んだ後だけtrue。この後はシートが隠れるのを止めない
    var discardConfirmed by remember { mutableStateOf(false) }
    // 保存していない変更があるときは、下へ引く・外を押す操作で隠れるのを止め、代わりに確認を出す。
    // シートの状態はこの関数を鍵に作り直されるため、同じ関数を使い続けるようrememberする
    val confirmSheetValueChange: (SheetValue) -> Boolean = remember(viewModel) {
        { target ->
            if (target != SheetValue.Hidden || discardConfirmed || !viewModel.hasUnsavedChanges) {
                true
            } else {
                showDiscardConfirm = true
                false
            }
        }
    }
    // 半分の高さで止まると保存ボタンが画面の外に隠れることがあるため、最初から全体を出す
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = confirmSheetValueChange,
    )
    val scope = rememberCoroutineScope()

    // シートを下へ隠してから閉じる。確認で「閉じる」を選んだ後と、変更が無いときの×で使う
    val hideAndClose: () -> Unit = {
        discardConfirmed = true
        scope.launch { sheetState.hide() }.invokeOnCompletion { onClose() }
    }

    // 見出しの×。変更があれば確認を出し、無ければすぐ閉じる
    val onCloseClick: () -> Unit = {
        if (viewModel.hasUnsavedChanges) showDiscardConfirm = true else hideAndClose()
    }

    // 外を押す・下へ引く操作はonDismissRequestより先にconfirmValueChangeを通り、
    // 変更があるときの戻る操作は中身のBackHandlerが先に受ける。ここへ来るのは変更が無いときだけ
    ModalBottomSheet(
        onDismissRequest = onClose,
        modifier = modifier,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        // 変更があるときの戻る操作は、シートより先に受けて確認を出す。
        // シートに任せると戻るジェスチャーの途中でシートが縮み、隠れるのを止めても縮んだまま残るため
        BackHandler(enabled = viewModel.hasUnsavedChanges && !discardConfirmed) {
            showDiscardConfirm = true
        }

        val screenHeight = LocalConfiguration.current.screenHeightDp.dp
        // ターム編集シートの高さを画面の6割前後に設定する（デザイン TermEdit.dc.html に合わせる）
        val sheetMinHeight = screenHeight * 0.60f

        if (uiState.isLoading) {
            // 読み込みが終わるまでは中身を出さない。既定値の7:00–9:00が一瞬見えてしまうため
            Box(modifier = Modifier.fillMaxWidth().heightIn(min = sheetMinHeight))
            return@ModalBottomSheet
        }

        val sheetTitle = stringResource(
            when {
                uiState.isSingleAlarm && uiState.id == null -> R.string.alarm_edit_title_new
                uiState.isSingleAlarm -> R.string.alarm_edit_title_edit
                uiState.id == null -> R.string.term_edit_title_new
                else -> R.string.term_edit_title_edit
            },
        )

        Box(modifier = Modifier.fillMaxWidth()) {
            // 見出しと下端の「削除・保存」は常に見せ、その間の中身だけをスクロールさせる。
            // 中身が短いときは下端の行をシートの底へ寄せ、長いとき（文字が大きいときなど）は画面の高さまで伸びる
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = sheetMinHeight),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    EditSheetHeader(title = sheetTitle, onCloseClick = onCloseClick)

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        // 1. 時刻の範囲と有効・無効切り替え。文字が大きいときはスイッチや終了時刻を次の行へ送る
                        val timePattern = remember { clockTimePattern(false) }
                        EditTimeRow(
                            isSingleAlarm = uiState.isSingleAlarm,
                            startText = formatClockMinutes(uiState.startMinutes, timePattern),
                            endText = formatClockMinutes(uiState.endMinutes, timePattern),
                            // 通常アラームは時刻を1つだけ選ばせる（開始と終了へ同じ時刻を入れる）
                            onStartClick = {
                                if (uiState.isSingleAlarm) showSinglePicker = true else showStartPicker = true
                            },
                            onEndClick = { showEndPicker = true },
                            enabled = uiState.enabled,
                            onEnabledChange = viewModel::setEnabled,
                        )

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
                    }
                }

                // 5. シートの下端に固定する行。保存できない理由と、削除・保存ボタン（ピル形）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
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

        // 保存していない変更を捨てて閉じるかの確認。見た目は削除の確認と揃える
        if (showDiscardConfirm) {
            AlertDialog(
                onDismissRequest = { showDiscardConfirm = false },
                title = { Text(stringResource(R.string.term_edit_discard_title)) },
                text = { Text(stringResource(R.string.term_edit_discard_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDiscardConfirm = false
                            hideAndClose()
                        },
                    ) {
                        Text(stringResource(R.string.close), color = MaterialTheme.colorScheme.primary)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDiscardConfirm = false }) {
                        Text(stringResource(R.string.term_edit_discard_keep_editing))
                    }
                },
            )
        }
    }
}
