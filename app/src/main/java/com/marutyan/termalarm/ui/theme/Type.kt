package com.marutyan.termalarm.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.marutyan.termalarm.R

/**
 * IBM Plex Monoの太さをvariationSettingsで指定したFontを生成する。
 * 可変フォントの太さ(200〜500)を単一ファイルから柔軟に取り出すために用いる。
 */
fun ibmPlexMonoFont(weight: Int, fontWeight: FontWeight = FontWeight(weight)): Font = Font(
    resId = R.font.ibm_plex_mono_var,
    weight = fontWeight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/**
 * IBM Plex Monoの太さ200から500までを束ねたFontFamily。
 * 時刻や数字の描画において、ウェイトに応じた可変フォントグリフを適用するために用いる。
 */
val IbmPlexMono = FontFamily(
    ibmPlexMonoFont(200, FontWeight.W200),
    ibmPlexMonoFont(300, FontWeight.W300),
    ibmPlexMonoFont(400, FontWeight.W400),
    ibmPlexMonoFont(500, FontWeight.W500),
)

/**
 * 指定した太さ(200〜500)のIBM Plex Monoフォントファミリーを生成する。
 * 画面側で特定のウェイトをピンポイントで指定して描画したい場合に用いる。
 */
fun ibmPlexMonoFontFamily(weight: Int): FontFamily = FontFamily(
    ibmPlexMonoFont(weight),
)

// --- 基本テキストスタイル ---

/**
 * 時刻表示用の基本スタイル。
 * 可変フォントIBM Plex Monoの太さ200と等幅数字(tnum)を適用して時刻のちらつきを防ぐために用いる。
 */
val TimeStyle = TextStyle(
    fontFamily = IbmPlexMono,
    fontWeight = FontWeight.W200,
    fontFeatureSettings = "tnum",
    fontSize = 44.sp,
    lineHeight = 52.sp,
)

/**
 * 見出し用の基本スタイル。
 * 日本語文章を正しくレンダリングするため端末標準フォントを適用して画面の各見出しに用いる。
 */
val HeadlineStyle = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight.Normal,
    fontSize = 28.sp,
    lineHeight = 36.sp,
)

/**
 * 本文用の基本スタイル。
 * 日本語文章の可読性を確保するため端末標準フォントを適用して通常の説明文や項目テキストに用いる。
 */
val BodyStyle = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight.Normal,
    fontSize = 16.sp,
    lineHeight = 24.sp,
)

/**
 * 画面に出す文字の下限。
 *
 * これより小さい文字は読めない人が出る（docs/SPEC.md「読みやすさと操作しやすさの基準」）。
 * 値を1か所へ置き、下限を動かすときに取りこぼしが出ないようにする。
 */
val TEXT_MIN_SIZE = 13.sp

/**
 * 補助文字用の基本スタイル。
 *
 * 画面の文字は13spを下限にする。11spはAppleのHIGが定める読みやすさの最低線だが、
 * 実機で見ると小さすぎた（docs/SPEC.md「読みやすさと操作しやすさの基準」）。
 */
val CaptionStyle = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight.Normal,
    fontSize = TEXT_MIN_SIZE,
    lineHeight = 18.sp,
)

/**
 * TermAlarm全体で使うTypography。
 * 時刻用には可変フォント(太さ200、等幅数字)を用い、文章には端末標準フォントを適用する。最小文字サイズはTEXT_MIN_SIZE(13sp)を保つ。
 */
val AppTypography = Typography(
    displayLarge = TimeStyle.copy(fontSize = 57.sp, lineHeight = 64.sp),
    displayMedium = TimeStyle.copy(fontSize = 45.sp, lineHeight = 52.sp),
    displaySmall = TimeStyle.copy(fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = HeadlineStyle.copy(fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = HeadlineStyle.copy(fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = HeadlineStyle.copy(fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = HeadlineStyle.copy(fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = HeadlineStyle.copy(fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = HeadlineStyle.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = BodyStyle.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = BodyStyle.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = BodyStyle.copy(fontSize = TEXT_MIN_SIZE, lineHeight = 18.sp),
    labelLarge = CaptionStyle.copy(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = CaptionStyle.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
    labelSmall = CaptionStyle.copy(fontSize = TEXT_MIN_SIZE, lineHeight = 18.sp),
)
