package com.marutyan.termalarm.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 置かれた大きさからウィジェットの配置を決めるcomputeWidgetLayoutを確かめるテスト。
 * 横並びと縦並びの切り替え、月日と次の鳴動を出す高さの閾値、行の並び順を固定する。
 *
 * 外枠の余白は高さの3.5%（上限4dp）で、影のずれ1dpも描ける高さから引かれる。
 * 閾値の前後を選ぶ高さは、この引き算を手で計算して決めている。
 */
class WidgetLayoutTest {

    @Test
    fun `正方形に近い大きさでは縦並びで3行を上から月日・時刻・次の鳴動の順に置く`() {
        val layout = computeWidgetLayout(150f, 150f, WidgetFontStyle.STANDARD, hasNextRing = true)

        assertFalse(layout.isHorizontal)
        assertTrue(layout.showDate)
        assertTrue(layout.showNextRing)
        assertTrue(layout.dateTopDp < layout.timeTopDp)
        assertTrue(layout.timeTopDp < layout.nextRingTopDp)
        assertTrue(layout.secondaryFontSizeDp < layout.timeFontSizeDp)
    }

    @Test
    fun `最小の大きさでは時刻だけを出す`() {
        val layout = computeWidgetLayout(40f, 40f, WidgetFontStyle.STANDARD, hasNextRing = true)

        assertFalse(layout.isHorizontal)
        assertFalse(layout.showDate)
        assertFalse(layout.showNextRing)
        assertTrue(layout.timeFontSizeDp > 0f)
    }

    @Test
    fun `縦並びでは描ける高さが56dp以上で月日を出す`() {
        // 横並びにならないよう幅は100dpにする（描ける幅は高さの2倍未満）。
        // 高さ60dp → 描ける高さ 60 - 2.1 * 2 - 1 = 54.8dp
        val below = computeWidgetLayout(100f, 60f, WidgetFontStyle.STANDARD, hasNextRing = false)
        // 高さ62dp → 描ける高さ 62 - 2.17 * 2 - 1 = 56.66dp
        val above = computeWidgetLayout(100f, 62f, WidgetFontStyle.STANDARD, hasNextRing = false)

        assertFalse(below.isHorizontal)
        assertFalse(below.showDate)
        assertFalse(above.isHorizontal)
        assertTrue(above.showDate)
    }

    @Test
    fun `縦並びでは描ける高さが84dp以上で次の鳴動を出す`() {
        // 高さ89dp → 描ける高さ 89 - 3.115 * 2 - 1 = 81.77dp
        val below = computeWidgetLayout(150f, 89f, WidgetFontStyle.STANDARD, hasNextRing = true)
        // 高さ92dp → 描ける高さ 92 - 3.22 * 2 - 1 = 84.56dp
        val above = computeWidgetLayout(150f, 92f, WidgetFontStyle.STANDARD, hasNextRing = true)

        assertFalse(below.isHorizontal)
        assertFalse(above.isHorizontal)
        assertFalse(below.showNextRing)
        assertTrue(above.showNextRing)
    }

    @Test
    fun `次の鳴動が無ければ広くても次の鳴動の行は出さない`() {
        val layout = computeWidgetLayout(300f, 300f, WidgetFontStyle.STANDARD, hasNextRing = false)

        assertTrue(layout.showDate)
        assertFalse(layout.showNextRing)
    }

    @Test
    fun `縦並びでは次の鳴動の有無で時刻の大きさが変わらない`() {
        for (fontStyle in WidgetFontStyle.entries) {
            val withNext = computeWidgetLayout(180f, 180f, fontStyle, hasNextRing = true)
            val withoutNext = computeWidgetLayout(180f, 180f, fontStyle, hasNextRing = false)

            assertEquals(fontStyle.name, withNext.timeFontSizeDp, withoutNext.timeFontSizeDp, 0f)
        }
    }

    @Test
    fun `幅が描ける高さの2倍以上なら横並びにする`() {
        // 高さ100dp → 描ける高さ 100 - 3.5 * 2 - 1 = 92dp。
        // 幅194dp → 描ける幅186dp（約2.02倍）、幅190dp → 描ける幅182dp（約1.98倍）
        val horizontal = computeWidgetLayout(194f, 100f, WidgetFontStyle.STANDARD, hasNextRing = true)
        val vertical = computeWidgetLayout(190f, 100f, WidgetFontStyle.STANDARD, hasNextRing = true)

        assertTrue(horizontal.isHorizontal)
        assertFalse(vertical.isHorizontal)
    }

    @Test
    fun `横並びで描ける高さが40dp未満なら次の鳴動を優先して月日を出さない`() {
        // 高さ40dp → 描ける高さ 40 - 1.4 * 2 - 1 = 36.2dp
        val low = computeWidgetLayout(300f, 40f, WidgetFontStyle.STANDARD, hasNextRing = true)
        // 高さ48dp → 描ける高さ 48 - 1.68 * 2 - 1 = 43.64dp
        val high = computeWidgetLayout(300f, 48f, WidgetFontStyle.STANDARD, hasNextRing = true)

        assertTrue(low.isHorizontal)
        assertFalse(low.showDate)
        assertTrue(low.showNextRing)
        assertTrue(high.isHorizontal)
        assertTrue(high.showDate)
        assertTrue(high.showNextRing)
        // 右の列では月日が次の鳴動より上に来る
        assertTrue(high.dateTopDp < high.nextRingTopDp)
    }

    @Test
    fun `横並びで次の鳴動が無ければ低くても月日を出す`() {
        val layout = computeWidgetLayout(300f, 40f, WidgetFontStyle.STANDARD, hasNextRing = false)

        assertTrue(layout.isHorizontal)
        assertTrue(layout.showDate)
        assertFalse(layout.showNextRing)
    }

    @Test
    fun `時刻と月日は描ける幅からはみ出さない`() {
        // 実機で測った横幅比を真の値として、解いた文字の大きさが幅に収まることを確かめる
        for (fontStyle in WidgetFontStyle.entries) {
            for (width in 40..640 step 40) {
                for (height in 40..480 step 40) {
                    val layout = computeWidgetLayout(width.toFloat(), height.toFloat(), fontStyle, hasNextRing = true)
                    val drawableWidth = width - layout.paddingDp * 2f - 1f
                    val message = "$fontStyle ${width}x$height"

                    assertTrue(message, layout.timeFontSizeDp * fontStyle.timeWidthRatio <= drawableWidth)
                    if (layout.showDate) {
                        assertTrue(message, layout.secondaryFontSizeDp * fontStyle.dateWidthRatio <= drawableWidth)
                    }
                }
            }
        }
    }
}
