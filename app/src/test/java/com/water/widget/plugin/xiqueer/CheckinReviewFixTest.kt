package com.water.widget.plugin.xiqueer

import com.water.widget.plugin.xiqueer.api.CheckinParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 代码审查查出的缺陷的回归测试。
 *
 * 每条都对应一个**真实的误判路径**，不是假想的：
 *
 * 1. `contains("签到成功")` 会命中「未签到成功」→ 把失败当成功
 * 2. `contains("已签到")` 会命中「未检测到已签到记录」→ 把失败当成功
 * 3. `{}` 被解析成「未发起」→ 把接口异常伪装成正常状态
 * 4. `{"state":"1","result":{}}` 盲取 result → 丢掉顶层的「签到中」
 */
class CheckinReviewFixTest {

    // ---------- 否定优先 ----------

    @Test
    fun `未签到成功不能被当作成功`() {
        val r = CheckinParsers.parseSubmit("""{"flag":"0","msg":"未签到成功"}""")
        assertFalse("含「签到成功」但是否定句", r.accepted)
        assertFalse(r.done)
    }

    @Test
    fun `未检测到已签到记录不能被当作已签`() {
        val r = CheckinParsers.parseSubmit(
            """{"flag":"0","msg":"签到失败，未检测到已签到记录"}"""
        )
        assertFalse("含「已签到」但是否定句", r.alreadySigned)
        assertFalse(r.done)
    }

    @Test
    fun `真正的成功仍然判成功`() {
        assertTrue(CheckinParsers.parseSubmit("""{"flag":"1"}""").accepted)
        assertTrue(
            CheckinParsers.parseSubmit("""{"msg":"签到成功"}""").accepted
        )
        assertTrue(
            CheckinParsers.parseSubmit("""{"msg":"你已签到，无需重复签到"}""")
                .alreadySigned
        )
    }

    @Test
    fun `flag 为 1 时不因提示文案被否定`() {
        // 服务端偶尔在 flag=1 时也带一句无关提示，不该被否定词误伤
        val r = CheckinParsers.parseSubmit("""{"flag":"1","msg":"操作完成"}""")
        assertTrue(r.accepted)
    }

    // ---------- 空值与包裹层 ----------

    @Test
    fun `空对象应报解析失败而不是未发起`() {
        assertNull(
            "{} 里没有 state，不能伪造一个「未发起」",
            CheckinParsers.parseState("{}")
        )
    }

    @Test
    fun `顶层有 state 而 result 为空时用顶层`() {
        val s = CheckinParsers.parseState("""{"state":"1","qdfs":"1","result":{}}""")
        assertNotNull(s)
        assertEquals("1", s!!.code)
        assertTrue("这是「签到中」，不能因为 result 空就丢掉", s.canSubmit)
    }

    @Test
    fun `内层有 state 时优先内层`() {
        val s = CheckinParsers.parseState(
            """{"state":"-1","result":{"state":"1","qdfs":"2"}}"""
        )
        assertEquals("1", s!!.code)
        assertEquals("gesture", s.method)
    }

    @Test
    fun `两层都没有 state 但内层非空时仍可解析`() {
        val s = CheckinParsers.parseState("""{"result":{"qdfs":"1"}}""")
        assertNotNull(s)
        assertEquals("", s!!.code)
        assertFalse(s.canSubmit)
    }

    // ---------- 考勤记录 ----------

    @Test
    fun `内层无 skqd 时要回退到顶层 data`() {
        val json = """{"result":{},"data":[{"rq":"2000-01-01","jc":"1-2","qdztdm":"00"}]}"""
        val rows = CheckinParsers.parseAttendance(json)
        assertEquals("顶层 data 不能被 result 空对象挡住", 1, rows.size)
        assertTrue(rows[0].isNormal)
    }

    @Test
    fun `合法空数组返回空列表`() {
        assertEquals(0, CheckinParsers.parseAttendance("""{"skqd":[]}""").size)
        assertEquals(0, CheckinParsers.parseAttendance("""{"result":{"skqd":[]}}""").size)
    }
}
