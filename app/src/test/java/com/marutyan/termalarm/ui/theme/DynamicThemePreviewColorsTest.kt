package com.marutyan.termalarm.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * アプリ本体の設定画面で、テーマの「端末の色」の選択肢に描くグラデーションの3色を固定するテスト。
 * 意図せず色が変わるのを防ぐ。
 */
class DynamicThemePreviewColorsTest {

    @Test
    fun `端末の色の見本は3色で固定する`() {
        val expected = listOf(
            Color(0xFFB79CE8),
            Color(0xFFE8A0B4),
            Color(0xFFF0C48A),
        )
        assertEquals(expected, DynamicThemePreviewColors)
    }
}
