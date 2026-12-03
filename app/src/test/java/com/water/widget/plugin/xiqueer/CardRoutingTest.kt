package com.water.widget.plugin.xiqueer

import com.water.widget.plugin.xiqueer.model.CardIds
import com.water.widget.plugin.xiqueer.model.CardRoute
import com.water.widget.plugin.xiqueer.model.CardRoutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 卡片路由完整性。
 *
 * **这条测试守的是一个真实缺陷**：`CardProvider` 会产出 5 种卡片 id，
 * 而 `XiqueerActivity` 的 `when` 里只覆盖了 4 种 —— 漏了 `xiqueer.sync`。
 *
 * 缺陷的表现很隐蔽：用户点「数据同步」卡片，宿主正常打开插件，
 * 但停在首页，没有任何报错。从日志到界面都看不出问题，
 * 只能靠人肉对照两个文件的字符串才能发现。
 *
 * 现在 id 集中在 [CardIds]，路由集中在 [CardRoutes]，
 * 这条测试断言「产出的每一个 id 都必须能解析出路由」。
 */
class CardRoutingTest {

    /** 每个可能产出的卡片 id 都必须有路由，否则就是死卡片 */
    @Test
    fun `每张卡片都有跳转路由`() {
        val unrouted = CardIds.ALL.filter { CardRoutes.routeFor(it) == null }
        assertEquals(
            "以下卡片会被 CardProvider 产出，但点击后没有对应页面：" +
                unrouted.joinToString(", "),
            emptyList<String>(),
            unrouted
        )
    }

    /** 具体映射写死，防止路由被改成「都跳首页」这种假覆盖 */
    @Test
    fun `卡片到页面的映射是明确的`() {
        assertEquals(CardRoute.SETTINGS, CardRoutes.routeFor(CardIds.ACCOUNT))
        assertEquals(CardRoute.TIMETABLE, CardRoutes.routeFor(CardIds.TIMETABLE))
        assertEquals(CardRoute.EXAM, CardRoutes.routeFor(CardIds.EXAM))
        assertEquals(CardRoute.GRADES, CardRoutes.routeFor(CardIds.GRADES))
        assertEquals(CardRoute.SYNC, CardRoutes.routeFor(CardIds.SYNC))
    }

    /** 未知 id 与 null 必须安全返回 null，而不是抛异常或误跳 */
    @Test
    fun `未知卡片返回 null 而不是崩溃`() {
        assertNull(CardRoutes.routeFor(null))
        assertNull(CardRoutes.routeFor(""))
        assertNull(CardRoutes.routeFor("其它插件的卡片"))
        assertNull(CardRoutes.routeFor("xiqueer.unknown"))
    }

    /** 卡片 id 不能重复，也不该空串 */
    @Test
    fun `卡片 id 集合自洽`() {
        assertNotNull(CardIds.ALL)
        assertEquals(5, CardIds.ALL.size)
        assertEquals(emptyList<String>(), CardIds.ALL.filter { it.isBlank() })
        // 全部以插件前缀开头，避免与其它插件的卡片 id 撞车
        assertEquals(emptyList<String>(), CardIds.ALL.filterNot { it.startsWith("xiqueer.") })
    }

    /** CardRoute 的每个取值都必须被 routeFor 用到（防止加了枚举却忘了接） */
    @Test
    fun `每个路由枚举值都有对应的卡片`() {
        val used = CardIds.ALL.mapNotNull { CardRoutes.routeFor(it) }.toSet()
        val unused = CardRoute.entries.filterNot { it in used }
        assertEquals(
            "以下路由枚举没有任何卡片指向它：" + unused.joinToString(", "),
            emptyList<CardRoute>(),
            unused
        )
    }
}
