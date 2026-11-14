package com.marutyan.termalarm.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import com.marutyan.termalarm.R
import com.marutyan.termalarm.data.AlarmDatabase
import com.marutyan.termalarm.data.AlarmRepository
import com.marutyan.termalarm.ui.alarmedit.AlarmEditScreen
import com.marutyan.termalarm.ui.alarmedit.AlarmEditViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * ターム編集画面(AlarmEditScreen)単体の振る舞いを保証するUIテスト。
 * 間隔設定シートでの回数プレビュー追従・入力検証・ラベル設定と保存を検証する。
 */
@OptIn(ExperimentalTestApi::class)
class AlarmEditScreenTest {
    @get:Rule
    val screenWakeRule = ScreenWakeRule()

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: AlarmDatabase
    private lateinit var repository: AlarmRepository

    @Before
    fun setUp() {
        val (database, repo) = createTestRepository()
        db = database
        repository = repo
    }

    @After
    fun tearDown() {
    }

    private fun string(resId: Int) = composeTestRule.activity.getString(resId)

    // 新規作成の編集ViewModel。予約は本物の窓口を通す
    private fun newEditViewModel() = AlarmEditViewModel(repository, TestScheduleStore(repository), null)

    // 間隔設定シートを開き、間隔チップを変えると「全N回」のプレビューが追従することを保証する
    @Test
    fun 間隔を変えると回数プレビューが追従する() {
        composeTestRule.setContent {
            AlarmEditScreen(
                viewModel = remember { newEditViewModel() },
                onClose = {},
            )
        }
        // 間隔行をタップして間隔設定シートを開く
        composeTestRule.onNodeWithText(string(R.string.term_edit_interval_label)).performClick()
        composeTestRule.onNodeWithText("全25回").assertExists()

        // 10分チップをタップすると全13回に更新される
        composeTestRule.onNodeWithText("10").performClick()
        composeTestRule.onNodeWithText("全13回").assertExists()
    }

    // 範囲外の間隔(0分や150分)は1〜120分の範囲に丸められ、その値で保存されることを保証する
    @Test
    fun 範囲外の間隔は1から120分に丸めて保存される() {
        lateinit var viewModel: AlarmEditViewModel
        composeTestRule.setContent {
            val created = remember { newEditViewModel() }
            viewModel = created
            AlarmEditScreen(viewModel = created, onClose = {})
        }

        // 範囲外の値(0分)を指定しようとしても最小値1分に丸められる
        composeTestRule.runOnIdle {
            viewModel.setInterval(isVariable = false, startInterval = 0, endInterval = 0)
        }
        assertEquals(1, viewModel.uiState.startIntervalMinutes)

        // 範囲外の値(150分)を指定しようとしても最大値120分に丸められる
        composeTestRule.runOnIdle {
            viewModel.setInterval(isVariable = false, startInterval = 150, endInterval = 150)
        }
        assertEquals(120, viewModel.uiState.startIntervalMinutes)

        // 7:00〜9:00を120分間隔にすると7:00と9:00の2回鳴るので、保存できる
        composeTestRule.onNodeWithText(string(R.string.save)).performClick()
        composeTestRule.waitUntil(5_000) { viewModel.uiState.isSaved }

        val count = runBlocking { repository.observeAll().first().size }
        assertEquals(1, count)
        val savedSchedule = runBlocking { repository.observeAll().first().first() }
        assertEquals(120, savedSchedule.startIntervalMinutes)
    }

    // 保存できない入力では、保存ボタンの近くに理由が出て、シートが閉じないことを保証する
    @Test
    fun 開始と終了が同じタームは理由を出して保存しない() {
        lateinit var viewModel: AlarmEditViewModel
        var closed = false
        composeTestRule.setContent {
            val created = remember { newEditViewModel() }
            viewModel = created
            AlarmEditScreen(viewModel = created, onClose = { closed = true })
        }
        composeTestRule.runOnIdle { viewModel.setEndMinutes(7 * 60) }

        composeTestRule.onNodeWithText("開始と終了を別の時刻にしてください").assertExists()
        composeTestRule.onNodeWithText(string(R.string.save)).performClick()
        composeTestRule.runOnIdle {
            assertFalse(viewModel.uiState.isSaved)
            assertFalse(closed)
        }
    }

    // 1回しか鳴らない間隔では、間隔の画面の「決定」が押せず、理由が出ることを保証する
    @Test
    fun 一回しか鳴らない間隔では決定を押せない() {
        lateinit var viewModel: AlarmEditViewModel
        composeTestRule.setContent {
            val created = remember { newEditViewModel() }
            viewModel = created
            AlarmEditScreen(viewModel = created, onClose = {})
        }
        // 7:00〜7:10に15分間隔なら7:00の1回だけになる
        composeTestRule.runOnIdle { viewModel.setEndMinutes(7 * 60 + 10) }
        composeTestRule.onNodeWithText(string(R.string.term_edit_interval_label)).performClick()
        composeTestRule.onNodeWithText("15").performClick()

        composeTestRule.onNodeWithText("この間隔では1回しか鳴りません").assertExists()
        composeTestRule.onNodeWithText(string(R.string.decide)).assertIsNotEnabled()
    }

    // 「他」では1〜120分の範囲外を受け付けず、別の値へ置き換えないことを保証する
    @Test
    fun 他の間隔は範囲外だとOKを押せない() {
        composeTestRule.setContent {
            AlarmEditScreen(viewModel = remember { newEditViewModel() }, onClose = {})
        }
        composeTestRule.onNodeWithText(string(R.string.term_edit_interval_label)).performClick()
        composeTestRule.onNodeWithText(string(R.string.term_edit_interval_other)).performClick()

        val field = composeTestRule.onNode(hasSetTextAction())
        listOf("", "0", "500").forEach { input ->
            field.performTextReplacement(input)
            composeTestRule.onNodeWithText(string(R.string.ok)).assertIsNotEnabled()
            composeTestRule.onNodeWithText("1〜120分で入力してください").assertExists()
        }
        field.performTextReplacement("30")
        composeTestRule.onNodeWithText(string(R.string.ok)).assertIsEnabled()
    }

    // ラベルを設定して保存するとリポジトリへ反映されることを保証する
    @Test
    fun ラベルを設定して保存すると復元される() {
        lateinit var newViewModel: AlarmEditViewModel
        composeTestRule.setContent {
            newViewModel = remember { newEditViewModel() }
            AlarmEditScreen(viewModel = newViewModel, onClose = {})
        }
        newViewModel.setLabel("朝のアラーム")
        composeTestRule.onNodeWithText(string(R.string.save)).performClick()
        composeTestRule.waitUntil(5_000) { newViewModel.uiState.isSaved }

        val savedSchedule = runBlocking { repository.observeAll().first().first() }
        assertEquals("朝のアラーム", savedSchedule.label)
    }

    // ターム編集画面の曜日のタップ当たり判定が44dp以上であることを保証する
    @Test
    fun ターム編集の曜日の当たり判定が44dp以上である() {
        composeTestRule.setContent {
            AlarmEditScreen(
                viewModel = remember { newEditViewModel() },
                onClose = {},
            )
        }
        // 月曜の丸は、当たり判定の箱と見た目の丸が入れ子になっている。
        // どちらも44dp以上であることを確かめ、内側だけが小さい状態を見逃さないようにする
        val mondayNodes = composeTestRule.onAllNodes(
            androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasAnyDescendant(
                androidx.compose.ui.test.hasText(string(R.string.day_monday_short)),
            ),
        )
        mondayNodes.assertCountEquals(2)
        repeat(2) { index ->
            mondayNodes[index].assertWidthIsAtLeast(44.dp)
            mondayNodes[index].assertHeightIsAtLeast(44.dp)
        }
    }

    // ターム編集のシートが画面の6割前後であることを保証する
    @Test
    fun ターム編集のシートが画面の6割前後である() {
        composeTestRule.setContent {
            AlarmEditScreen(
                viewModel = remember { newEditViewModel() },
                onClose = {},
            )
        }
        // シートの上端の閉じる操作から、下端に固定した保存ボタンまでの高さを測る
        val closeBounds = composeTestRule.onNodeWithContentDescription(string(R.string.close)).getBoundsInRoot()
        val saveBounds = composeTestRule.onNodeWithText(string(R.string.save)).getBoundsInRoot()
        val rootBounds = composeTestRule.onRoot().getBoundsInRoot()
        val sheetHeight = (saveBounds.bottom - closeBounds.top).value
        val rootHeight = (rootBounds.bottom - rootBounds.top).value
        val ratio = sheetHeight / rootHeight
        assertTrue("シート高さ割合($ratio)が0.55以上であること", ratio >= 0.55f)
    }

    // 見出しの×は、変更が無ければ確認を出さずに閉じることを保証する
    @Test
    fun 変更が無ければ閉じるですぐ閉じる() {
        var closed = false
        composeTestRule.setContent {
            AlarmEditScreen(viewModel = remember { newEditViewModel() }, onClose = { closed = true })
        }
        composeTestRule.onNodeWithContentDescription(string(R.string.close)).performClick()

        composeTestRule.waitUntil(5_000) { closed }
        composeTestRule.onNodeWithText(string(R.string.term_edit_discard_title)).assertDoesNotExist()
    }

    // 変更があるときの×は確認を出し、「編集に戻る」なら入力を残し、「閉じる」なら閉じることを保証する
    @Test
    fun 変更があるとき閉じると確認が出る() {
        lateinit var viewModel: AlarmEditViewModel
        var closed = false
        composeTestRule.setContent {
            val created = remember { newEditViewModel() }
            viewModel = created
            AlarmEditScreen(viewModel = created, onClose = { closed = true })
        }
        composeTestRule.runOnIdle { viewModel.setLabel("朝") }

        composeTestRule.onNodeWithContentDescription(string(R.string.close)).performClick()
        composeTestRule.onNodeWithText(string(R.string.term_edit_discard_title)).assertExists()

        composeTestRule.onNodeWithText(string(R.string.term_edit_discard_keep_editing)).performClick()
        composeTestRule.onNodeWithText(string(R.string.term_edit_discard_title)).assertDoesNotExist()
        composeTestRule.runOnIdle {
            assertFalse(closed)
            assertEquals("朝", viewModel.uiState.label)
        }

        // もう一度×を押し、確認の「閉じる」（文字のボタン。×は読み上げ名だけを持つ）を選ぶ
        composeTestRule.onNodeWithContentDescription(string(R.string.close)).performClick()
        composeTestRule.onNodeWithText(string(R.string.close)).performClick()
        composeTestRule.waitUntil(5_000) { closed }
    }

    // 変更があるときの戻る操作でも確認が出て、シートが閉じないことを保証する
    @Test
    fun 変更があるとき戻る操作で確認が出る() {
        lateinit var viewModel: AlarmEditViewModel
        var closed = false
        composeTestRule.setContent {
            val created = remember { newEditViewModel() }
            viewModel = created
            AlarmEditScreen(viewModel = created, onClose = { closed = true })
        }
        composeTestRule.runOnIdle { viewModel.setLabel("朝") }

        Espresso.pressBack()

        composeTestRule.onNodeWithText(string(R.string.term_edit_discard_title)).assertExists()
        composeTestRule.runOnIdle { assertFalse(closed) }
    }

    // 時刻の文字と右上のスイッチに、何を指すかの読み上げ名が付いていることを保証する
    @Test
    fun ターム編集の時刻とスイッチに読み上げ名がある() {
        composeTestRule.setContent {
            AlarmEditScreen(viewModel = remember { newEditViewModel() }, onClose = {})
        }
        composeTestRule.onNodeWithContentDescription("開始時刻", substring = true).assertExists()
        composeTestRule.onNodeWithContentDescription("終了時刻", substring = true).assertExists()
        composeTestRule.onNodeWithContentDescription(string(R.string.term_edit_enabled_label)).assertIsOn()
    }

    // 二度寝チェックは見出しと説明とスイッチをまとめた1つの切り替えとして読まれ、行を押すと切り替わることを保証する
    @Test
    fun 二度寝チェックは行全体で1つの切り替えになる() {
        lateinit var viewModel: AlarmEditViewModel
        composeTestRule.setContent {
            val created = remember { newEditViewModel() }
            viewModel = created
            AlarmEditScreen(viewModel = created, onClose = {})
        }
        val wakeCheckToggles = composeTestRule.onAllNodes(
            isToggleable() and hasText(string(R.string.term_edit_wake_check_label)),
        )
        wakeCheckToggles.assertCountEquals(1)
        wakeCheckToggles[0].assertIsOff().performClick()
        wakeCheckToggles[0].assertIsOn()
        composeTestRule.runOnIdle { assertTrue(viewModel.uiState.wakeCheck) }
    }

    // タームの削除確認は「ターム」と呼ぶことを保証する(画面の文言は「ターム」で揃える)
    @Test
    fun タームの削除確認はタームと呼ぶ() {
        val id = runBlocking { repository.add(defaultTestSchedule()) }
        composeTestRule.setContent {
            AlarmEditScreen(
                viewModel = remember { AlarmEditViewModel(repository, TestScheduleStore(repository), id) },
                onClose = {},
            )
        }
        composeTestRule.onNodeWithText(string(R.string.term_edit_delete)).performClick()
        composeTestRule.onNodeWithText(string(R.string.delete_term)).assertExists()
        composeTestRule.onNodeWithText(string(R.string.delete_alarm)).assertDoesNotExist()
    }
}
