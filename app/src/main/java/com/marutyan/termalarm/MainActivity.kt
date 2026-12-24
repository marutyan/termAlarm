package com.marutyan.termalarm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import com.marutyan.termalarm.alarm.AlarmScheduler
import com.marutyan.termalarm.alarm.RingingActivity
import com.marutyan.termalarm.alarm.RingingOccurrence
import com.marutyan.termalarm.alarm.RingingService
import com.marutyan.termalarm.alarm.keepsEndTermFlowMark
import com.marutyan.termalarm.alarm.shouldOpenRingingScreen
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.domain.AppSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.marutyan.termalarm.timer.TimerActions
import kotlinx.coroutines.launch
import com.marutyan.termalarm.ui.navigation.readEndTermFlowOccurrence
import com.marutyan.termalarm.ui.navigation.ringingOccurrenceFromSavedState
import com.marutyan.termalarm.ui.navigation.toSavedState
import com.marutyan.termalarm.ui.navigation.TermAlarmNavHost
import com.marutyan.termalarm.ui.skipgame.hasShakeSensor
import com.marutyan.termalarm.ui.theme.TermAlarmTheme

/**
 * アプリの起点となるActivity。Repositoryを1つだけ組み立ててNavHostへ渡す(依存注入フレームワークは使わない手作り配線)。
 */
class MainActivity : ComponentActivity() {

    /**
     * 鳴動画面の「タームを終了」から始まった、タームを終了する流れ(確認画面とミッション)を始めたときに鳴っていた回。
     * 流れの外、またはその回がもう鳴っていなければnull。
     * 流れの間にその回の鳴動画面を上に開くと、確認画面やミッションが隠れるため、開くのを控える目印にする。
     * 起動Intentのextraは最初の描画で消されるため、onCreateで読んで回転をまたいで持つ。
     */
    private var endTermFlowMark: RingingOccurrence? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        endTermFlowMark = if (savedInstanceState != null) {
            savedInstanceState.getLongArray(STATE_END_TERM_FLOW_MARK)?.let(::ringingOccurrenceFromSavedState)
        } else {
            readEndTermFlowOccurrence(intent)
        }
        // 目印の回が鳴り終わった(止まった、別の回に替わった)時点で目印を消す。アプリが裏にある間も見張り、
        // 自動消音から翌朝の鳴動まで残って、開いたときに鳴動画面ではなく前夜の確認画面が出ることを防ぐ
        lifecycleScope.launch {
            RingingService.currentRinging.collect { status ->
                if (!keepsEndTermFlowMark(endTermFlowMark, status?.occurrence)) endTermFlowMark = null
            }
        }
        // ステータスバー/ナビゲーションバーの裏まで描画するエッジツーエッジ表示を有効化
        enableEdgeToEdge()
        // 回転などで作り直されたときは、すでに済ませているので繰り返さない
        if (savedInstanceState == null) {
            // 動いているタイマーがあれば、その通知を出し直す。
            // 通知を消してしまっても、アプリを開けば戻るようにするため
            lifecycleScope.launch { TimerActions.refreshNotification(applicationContext) }
            // アラームの予約をすべて入れ直す。
            // 強制停止や電池最適化で予約が消えても、端末を再起動せずアプリを開くだけで戻るようにする。
            // 同じ宛先への登録は上書きになるので、重ねて入ることはない
            lifecycleScope.launch { AlarmScheduler.rescheduleAll(applicationContext) }
        }
        setContent {
            val context = LocalContext.current
            // 設定で選んだ配色を反映する。読み込みが終わるまでは既定値のまま描く
            val settings by remember { Repositories.settings(context).observe() }
                .collectAsStateWithLifecycle(initialValue = AppSettings())
            TermAlarmTheme(appTheme = settings.theme) {
                // 明るい配色のときは、状態表示の文字と記号を暗くしないと地に埋もれて読めない
                val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                LaunchedEffect(isLightSurface) {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = isLightSurface
                        isAppearanceLightNavigationBars = isLightSurface
                    }
                }
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val repository = remember { Repositories.alarm(context) }
                    val hasShakeSensor = remember { hasShakeSensor(context) }
                    TermAlarmNavHost(
                        repository = repository,
                        hasShakeSensor = hasShakeSensor,
                        onEndTermFlowFinished = { endTermFlowMark = null },
                    )
                }
            }
        }
    }

    // 起動したときも、裏から戻ってきたときも確かめるため、onCreateの後にも必ず呼ばれるonResumeで行う
    override fun onResume() {
        super.onResume()
        openRingingScreenIfRinging()
    }

    /**
     * 鳴動中なら鳴動画面を開く。通知を拒否していたり鳴動の通知チャンネルを切っていたりすると全画面通知が出ず、
     * アプリを開く以外に鳴動画面へ入って止める経路が無いため。
     */
    private fun openRingingScreenIfRinging() {
        val ringing = RingingService.currentRinging.value?.occurrence ?: return
        if (!shouldOpenRingingScreen(ringing, endTermFlowMark)) return
        startActivity(RingingActivity.launchIntent(this, ringing))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        endTermFlowMark?.let { outState.putLongArray(STATE_END_TERM_FLOW_MARK, it.toSavedState()) }
    }

    private companion object {
        // 回転をまたいで、タームを終了する流れの目印を持つための鍵
        const val STATE_END_TERM_FLOW_MARK = "end_term_flow_mark"
    }
}
