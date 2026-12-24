package com.marutyan.termalarm.ui.settings

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.marutyan.termalarm.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 設定の値を、画面へ出す言葉へ変える。
 * 設定画面が長くなりすぎたため、表示のための変換だけをこちらへ分けている。
 */

// 徐々に音量を上げるの秒数の表示。0は「なし」にする。設定画面の行とポップアップの選択肢で同じ表記にする
@Composable
internal fun fadeInLabel(seconds: Int): String =
    if (seconds == 0) {
        stringResource(R.string.settings_fade_in_off)
    } else {
        stringResource(R.string.settings_seconds_format, seconds.toString())
    }

/**
 * 選択中の音の名前を、描画を止めずに取り出す。
 * 音の名前の取得は音のファイルを開くため時間がかかることがあり、メインスレッドで行うと画面が引っかかる。
 * 取り出すまでの間は空文字を返す。
 */
@Composable
internal fun rememberSoundLabel(uriString: String?): String {
    val context = LocalContext.current
    val label by produceState(initialValue = "", context, uriString) {
        value = withContext(Dispatchers.IO) { soundLabel(context, uriString) }
    }
    return label
}

// 選択中のUriからタイトルを取り出す。未設定・取得失敗時は既定の音の表記にする。時間がかかるためIOスレッドで呼ぶ
private fun soundLabel(context: Context, uriString: String?): String {
    val defaultLabel = context.getString(R.string.sound_default)
    val uri = uriString?.let(Uri::parse) ?: return defaultLabel
    return runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull() ?: defaultLabel
}
