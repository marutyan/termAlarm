package com.marutyan.termalarm.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.ui.common.dayShortLabel
import com.marutyan.termalarm.ui.theme.IbmPlexMono
import com.marutyan.termalarm.ui.theme.customColors
import com.marutyan.termalarm.ui.theme.ibmPlexMonoFontFamily
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * ホーム最上部の現在時刻(秒つき)と日付。
 * 毎秒描き直すのはこの部分だけにするため、秒で進む時刻をここの中だけで読む。
 */
@Composable
internal fun HomeClock(timePattern: String) {
    val now = rememberCurrentSecond()
    Column {
        // 1. 現在時刻。78sp、太さ200、等幅数字。秒を33spで右へ添える
        val currentTimeString = remember(now, timePattern) {
            now.format(DateTimeFormatter.ofPattern(timePattern, Locale.getDefault()))
        }
        val currentSecondString = remember(now) {
            now.format(DateTimeFormatter.ofPattern("ss", Locale.getDefault()))
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = currentTimeString,
                modifier = Modifier.alignByBaseline(),
                style = TextStyle(
                    fontFamily = ibmPlexMonoFontFamily(200),
                    fontWeight = FontWeight.W200,
                    fontSize = 78.sp,
                    lineHeight = 70.sp,
                    fontFeatureSettings = "tnum",
                    letterSpacing = (-0.05).em,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = currentSecondString,
                modifier = Modifier.alignByBaseline(),
                style = TextStyle(
                    fontFamily = ibmPlexMonoFontFamily(200),
                    fontWeight = FontWeight.W200,
                    fontSize = 33.sp,
                    lineHeight = 35.sp,
                    fontFeatureSettings = "tnum",
                    letterSpacing = (-0.04).em,
                ),
                color = MaterialTheme.customColors.subtleText,
            )
        }

        Spacer(modifier = Modifier.height(7.dp))

        // 2. 日付と曜日。17sp、薄い文字の色。左へ9dpずらす（等幅数字の余白のぶん）
        // 「ターム」「次の鳴動」の小見出し(13sp)よりはっきり大きくして、時刻の次に読ませる
        val today = now.toLocalDate()
        val dayLabel = dayShortLabel(today.dayOfWeek)
        val dateString = remember(today, dayLabel) {
            today.format(DateTimeFormatter.ofPattern("MM.dd ", Locale.getDefault())) + dayLabel
        }
        Text(
            text = dateString,
            style = TextStyle(
                fontFamily = IbmPlexMono,
                fontSize = 17.sp,
                color = MaterialTheme.customColors.subtleText,
            ),
            modifier = Modifier.padding(start = 9.dp),
        )
    }
}
