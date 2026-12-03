package com.water.widget.plugin.xiqueer

import com.water.widget.plugin.xiqueer.model.CheckinState
import com.water.widget.plugin.xiqueer.model.CheckinVerify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.water.widget.plugin.xiqueer.model.SectionMatch

/**
 * 签到页面依赖的判定逻辑测试。
 *
 * 重点验证「能不能提交」与「算不算签上」这两件事，
 * 它们是三层判定模型的入口与出口。
 */
class CheckinFlowTest {

    // ---------- 能否提交 ----------

    @Test
    fun `只有进行中才允许提交`() {
        val cases = listOf(
            "1" to true,    // 签到中
            "-1" to false,  // 未发起
            "0" to false,
            "" to false,
            "-4" to false,  // 已结束
            "-2" to false,
        )
        for ((code, can) in cases) {
            val s = CheckinState(code = code)
            assertEquals("state=$code", can, s.canSubmit)
        }
    }

    @Test
    fun `三种签到方式都能识别`() {
        assertEquals("location", CheckinState(code = "1", qdfs = "1").method)
        assertEquals("gesture", CheckinState(code = "1", qdfs = "2").method)
        assertEquals("qrcode", CheckinState(code = "1", qdfs = "3").method)
        assertEquals("none", CheckinState(code = "1", qdfs = "").method)
    }

    @Test
    fun `手势与二维码不会被误当成可一键提交`() {
        // UI 上只有 location 给「签到」按钮；手势/二维码要用户去原 App 做
        val gesture = CheckinState(code = "1", qdfs = "2")
        val qr = CheckinState(code = "1", qdfs = "3")
        assertTrue("状态上是可提交的", gesture.canSubmit && qr.canSubmit)
        assertTrue("但方式不同，UI 需分流", gesture.method != "location")
        assertTrue(qr.method != "location")
    }

    // ---------- 落库核验 ----------

    @Test
    fun `考勤码 00 才算签上`() {
        val ok = CheckinVerify(verified = true, code = "00", label = "正常")
        assertTrue(ok.verified)
        assertFalse(ok.unsure)

        val late = CheckinVerify(verified = false, code = "02", label = "迟到")
        assertFalse("迟到不算正常签到", late.verified)
        assertFalse("但这是确定结论，不是未核实", late.unsure)
    }

    @Test
    fun `查不到记录是未核实而不是失败`() {
        // 落库有延迟，处理方式是稍后重试，不是报错
        val v = CheckinVerify.unsure("该节次仍无考勤记录（落库可能有延迟）", tried = 3)
        assertFalse(v.verified)
        assertTrue("必须标记为未核实", v.unsure)
        assertEquals(3, v.tried)
        assertTrue(v.detail.contains("延迟"))
    }

    @Test
    fun `未核实的说明里不能出现失败字样`() {
        // UI 会把它展示给用户，措辞必须区分「没查到」和「失败了」
        val v = CheckinVerify.unsure("该节次仍无考勤记录（落库可能有延迟）")
        assertFalse(v.detail.contains("失败"))
    }

    // ---------- 节次交集（回查匹配用）----------

    @Test
    fun `节次区间相交判定`() {
        // 直接测真实实现 SectionMatch，不再在测试里复制一份逻辑。
        // 之前这里是本地模拟的 set/hit，真实实现写错了它照样通过。
        assertTrue("\"3-4\" 与 \"3\" 相交", SectionMatch.overlap("3-4", "3"))
        assertTrue("\"3-4\" 与 \"3-4\" 相交", SectionMatch.overlap("3-4", "3-4"))
        assertTrue("\"1-2\" 与 \"2-3\" 相交", SectionMatch.overlap("1-2", "2-3"))
        assertFalse("\"3-4\" 与 \"5-6\" 不相交", SectionMatch.overlap("3-4", "5-6"))
        assertFalse("\"1-2\" 与 \"7-8\" 不相交", SectionMatch.overlap("1-2", "7-8"))
    }

    @Test
    fun `节次解析支持多种分隔符`() {
        assertEquals(setOf(1, 2), SectionMatch.sections("1-2"))
        assertEquals(setOf(1, 3, 5), SectionMatch.sections("1,3,5"))
        assertEquals(setOf(1, 3, 5), SectionMatch.sections("1，3，5"))
        assertEquals(setOf(3, 4), SectionMatch.sections("03,04"))
        assertEquals(emptySet<Int>(), SectionMatch.sections(""))
    }

    @Test
    fun `无法解析的节次不匹配任何东西`() {
        // 宁可走「未核实」，也不要错误匹配到别的节的考勤
        assertFalse(SectionMatch.overlap("", "3-4"))
        assertFalse(SectionMatch.overlap("3-4", ""))
        assertFalse(SectionMatch.overlap("abc", "3-4"))
        assertFalse(SectionMatch.overlap("3-4", "xyz"))
    }
}
