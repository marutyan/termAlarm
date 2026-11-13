package com.marutyan.termalarm.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.marutyan.termalarm.alarm.ScheduleStore
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.ui.alarmedit.AlarmEditScreen
import com.marutyan.termalarm.ui.alarmedit.AlarmEditViewModel
import com.marutyan.termalarm.ui.alarmedit.AlarmEditViewModelFactory

/**
 * 開いている編集シートの対象。alarmIdがnullなら新規作成、値があればそのidの編集。
 */
internal data class EditTarget(val alarmId: Long?)

// 保存するときに新規作成を表す値。idは1から振られるため負の値とは重ならない
private const val NEW_ALARM_SAVED_ID = -1L

/**
 * [EditTarget]をrememberSaveableへ保存するための変換。
 * 画面を回転してもシートが閉じず、入力途中の内容を失わないようにするために用いる。
 * 閉じている(null)ときは何も保存しない。
 */
internal val EditTargetSaver: Saver<EditTarget?, Long> = Saver(
    save = { target -> target?.let { it.alarmId ?: NEW_ALARM_SAVED_ID } },
    restore = { saved -> EditTarget(alarmId = saved.takeIf { it != NEW_ALARM_SAVED_ID }) },
)

/**
 * 編集シートのViewModelを入れておく箱。シートを閉じたら[viewModelStore]を空にして破棄する。
 *
 * 画面(NavBackStackEntry)の入れ物へ直接置くと、開くたびに新しいViewModelがたまり、
 * その画面を離れるまで残る。この箱自体は画面の入れ物に置くため、回転しても中身は残る。
 */
internal class EditSheetViewModelHolder : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()

    override fun onCleared() {
        viewModelStore.clear()
    }
}

/**
 * ホームとアラームの画面に重ねる編集シート。開く処理を2つの画面で同じにするためにまとめる。
 * 閉じるときに編集用のViewModelを破棄してから[onClose]を呼ぶ。
 */
@Composable
internal fun EditSheetHost(
    target: EditTarget,
    isSingleAlarm: Boolean,
    repository: AlarmRepository,
    scheduleStore: ScheduleStore,
    onClose: () -> Unit,
) {
    val holder: EditSheetViewModelHolder = viewModel()
    val editViewModel: AlarmEditViewModel = viewModel(
        viewModelStoreOwner = holder,
        key = "edit_${target.alarmId ?: "new"}",
        factory = AlarmEditViewModelFactory(repository, scheduleStore, target.alarmId, isSingleAlarm),
    )
    AlarmEditScreen(
        viewModel = editViewModel,
        onClose = {
            holder.viewModelStore.clear()
            onClose()
        },
    )
}
