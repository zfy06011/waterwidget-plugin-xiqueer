package com.water.widget.plugin.xiqueer

import com.water.widget.plugin.xiqueer.api.CheckinParsers
import com.water.widget.plugin.xiqueer.model.CheckinState
import com.water.widget.plugin.xiqueer.model.SkqdProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 签到解析测试。
 *
 * 测试响应使用合成样本，
 * 示例如下：
 *
 * ```
 * {"msg":"老师还未发起签到","jssj":"","qdfs":"","jsjwd":"",
 *  "qdsc":"","state":"-1","qdssm":"","qdewm":""}
 * ```
 *
 * 协议细节来自社区项目 kingosoft-api-notes（docs/03-checkin.md），
 * 用于验证状态解析。
 */
class CheckinParsingTest {

    // ---------- 状态解析 ----------

    @Test
    fun `解析示例未发起响应`() {
        val json = """
            {"msg":"老师还未发起签到","jssj":"","qdfs":"","jsjwd":"",
             "qdsc":"","state":"-1","qdssm":"","qdewm":""}
        """.trimIndent()
        val s = CheckinParsers.parseState(json)!!
        assertEquals("-1", s.code)
        assertEquals("未发起", s.label)
        assertFalse(s.canSubmit)
        assertFalse(s.signed)
        assertEquals("底层的字段全空", "", s.qdfs)
    }

    @Test
    fun `解析签到中且为定位方式`() {
        val json = """
            {"msg":"","state":"1","qdfs":"1","jsjwd":"0.00,0.00",
             "qdsc":"600","kssj":"2000-01-01 10:00:00","qdztdm":""}
        """.trimIndent()
        val s = CheckinParsers.parseState(json)!!
        assertTrue(s.canSubmit)
        assertEquals("签到中", s.label)
        assertEquals("location", s.method)
        assertEquals("0.00,0.00", s.teacherPoint)
        assertEquals("600", s.duration)
    }

    @Test
    fun `解析手势签到带上图案原文`() {
        val json = """{"state":"1","qdfs":"2","qdssm":"3,1,4,1,5"}"""
        val s = CheckinParsers.parseState(json)!!
        assertEquals("gesture", s.method)
        assertEquals("3,1,4,1,5", s.gesture)
    }

    @Test
    fun `解析二维码签到带上码值`() {
        val json = """{"state":"1","qdfs":"3","qdewm":"ABC123"}"""
        val s = CheckinParsers.parseState(json)!!
        assertEquals("qrcode", s.method)
        assertEquals("ABC123", s.qrCode)
    }

    @Test
    fun `已结束状态不可提交`() {
        for (code in listOf("-4", "-2")) {
            val s = CheckinParsers.parseState("""{"state":"$code"}""")!!
            assertFalse("code=$code 不应可提交", s.canSubmit)
            assertTrue("code=$code 应视为已结束", s.closed)
        }
    }

    @Test
    fun `已签判断用考勤码 00`() {
        val signed = CheckinParsers.parseState("""{"state":"1","qdztdm":"00"}""")!!
        assertTrue(signed.signed)

        val absent = CheckinParsers.parseState("""{"state":"-4","qdztdm":"01"}""")!!
        assertFalse(absent.signed)
        assertEquals("缺勤", SkqdProtocol.attendanceLabel("01"))
    }

    @Test
    fun `业务字段包在 result 里也能解析`() {
        val json = """{"result":{"state":"1","qdfs":"1"},"errno":0}"""
        val s = CheckinParsers.parseState(json)!!
        assertEquals("1", s.code)
        assertTrue(s.canSubmit)
    }

    // ---------- 考勤记录 ----------

    @Test
    fun `解析考勤记录`() {
        val json = """
            {"result":{"skqd":[
              {"rq":"2000-01-01","jc":"3-4","qdztdm":"00","qdztmc":"正常"},
              {"rq":"2000-01-02","jc":"3-4","qdztdm":"01","qdztmc":"缺勤"}
            ]}}
        """.trimIndent()
        val rows = CheckinParsers.parseAttendance(json)
        assertEquals(2, rows.size)
        assertTrue(rows[0].isNormal)
        assertFalse(rows[1].isNormal)
        assertEquals("缺勤", rows[1].label)
    }

    @Test
    fun `考勤记录键名用 data 也能解析`() {
        val json = """{"data":[{"rq":"2000-01-01","jc":"1-2","qdztdm":"00"}]}"""
        val rows = CheckinParsers.parseAttendance(json)
        assertEquals(1, rows.size)
        assertTrue(rows[0].isNormal)
    }

    @Test
    fun `考勤记录为空返回空列表`() {
        assertEquals(0, CheckinParsers.parseAttendance("""{"result":{"skqd":[]}}""").size)
        assertEquals(0, CheckinParsers.parseAttendance("{}").size)
        assertEquals(0, CheckinParsers.parseAttendance("").size)
    }

    @Test
    fun `考勤码缺失时用状态表兜底`() {
        val json = """{"skqd":[{"rq":"2000-01-01","jc":"1-2","qdztdm":"02"}]}"""
        val rows = CheckinParsers.parseAttendance(json)
        assertEquals("迟到", rows[0].label)
    }

    // ---------- 提交结果 ----------

    @Test
    fun `flag 为 1 视为受理`() {
        val r = CheckinParsers.parseSubmit("""{"flag":"1","msg":""}""")
        assertTrue(r.accepted)
        assertFalse(r.alreadySigned)
        assertTrue(r.done)
    }

    @Test
    fun `已签到提示算成功而不是失败`() {
        // 这是文档强调的坑：把「已签到」当失败会导致误报
        for (msg in listOf("你已签到，无需重复签到", "已经签到过了", "重复签到")) {
            val r = CheckinParsers.parseSubmit("""{"flag":"0","msg":"$msg"}""")
            assertTrue("「$msg」应算成功证据", r.alreadySigned)
            assertTrue(r.done)
        }
    }

    @Test
    fun `成功文案即使没有 flag 也算受理`() {
        val r = CheckinParsers.parseSubmit("""{"msg":"签到成功"}""")
        assertTrue(r.accepted)
        assertTrue(r.done)
    }

    @Test
    fun `纯失败响应`() {
        val r = CheckinParsers.parseSubmit("""{"flag":"0","msg":"签到已结束"}""")
        assertFalse(r.accepted)
        assertFalse(r.alreadySigned)
        assertFalse(r.done)
        assertEquals("签到已结束", r.message)
    }

    @Test
    fun `无法解析的响应不当作成功`() {
        val r = CheckinParsers.parseSubmit("<html>500</html>")
        assertFalse(r.accepted)
        assertFalse(r.done)
    }

    // ---------- 状态码表 ----------

    @Test
    fun `状态码文案映射`() {
        assertEquals("签到中", SkqdProtocol.stateLabel("1"))
        assertEquals("未发起", SkqdProtocol.stateLabel("-1"))
        assertEquals("已结束", SkqdProtocol.stateLabel("-4"))
        // 未知码原样返回，不吞掉
        assertEquals("99", SkqdProtocol.stateLabel("99"))
    }

    @Test
    fun `考勤码七种映射`() {
        val expect = mapOf(
            "00" to "正常", "01" to "缺勤", "02" to "迟到",
            "03" to "事假", "04" to "早退", "05" to "病假", "06" to "公假",
        )
        for ((code, label) in expect) {
            assertEquals(label, SkqdProtocol.attendanceLabel(code))
        }
    }

    // ---------- 结构性约束 ----------

    @Test
    fun `只有签到中才能提交`() {
        // 这条是防止「未发起/已结束也去提交」这类请求噪音
        for ((code, can) in listOf(
            "1" to true, "-1" to false, "0" to false,
            "-4" to false, "-2" to false, "" to false,
        )) {
            val s = CheckinState(code = code)
            assertEquals("code=$code", can, s.canSubmit)
        }
    }
}
