package com.marutyan.termalarm.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 起動時のディープリンクで開く先の決め方を固定するテスト。
 * SET_ALARMから来たときに、通常アラームのタブで編集シートを開くことを確かめる。
 */
class NavDeepLinkTest {

    @Test
    fun `通常アラームの編集シートを開くときは通常アラームのタブへ移る`() {
        assertEquals(DeepLinkTab.Tab(NavItem.STANDARD_ALARM), deepLinkStartTab(tabName = null, opensStandardAlarmEdit = true))
    }

    @Test
    fun `通常アラームの編集シートはタブ名より優先する`() {
        assertEquals(
            DeepLinkTab.Tab(NavItem.STANDARD_ALARM),
            deepLinkStartTab(tabName = NavItem.TIMER.name, opensStandardAlarmEdit = true),
        )
    }

    @Test
    fun `編集シートを開かないときはタブ名のとおりに移る`() {
        assertEquals(DeepLinkTab.Tab(NavItem.TIMER), deepLinkStartTab(tabName = NavItem.TIMER.name, opensStandardAlarmEdit = false))
        assertEquals(DeepLinkTab.Settings, deepLinkStartTab(tabName = "SETTINGS", opensStandardAlarmEdit = false))
    }

    @Test
    fun `指定が無いか知らないタブ名なら移らない`() {
        assertNull(deepLinkStartTab(tabName = null, opensStandardAlarmEdit = false))
        assertNull(deepLinkStartTab(tabName = "UNKNOWN", opensStandardAlarmEdit = false))
    }

    @Test
    fun `起動時のディープリンクはまだ処理していないときだけ読む`() {
        var reads = 0
        val readTab = {
            reads++
            DeepLinkTab.Tab(NavItem.STANDARD_ALARM)
        }

        assertEquals(DeepLinkTab.Tab(NavItem.STANDARD_ALARM), startDeepLinkTabOnce(alreadyHandled = false, readTab = readTab))
        // プロセスの作り直し後は起動Intentにextraが戻っているが、処理済みなので読まずに移らない
        assertNull(startDeepLinkTabOnce(alreadyHandled = true, readTab = readTab))
        assertEquals(1, reads)
    }
}
