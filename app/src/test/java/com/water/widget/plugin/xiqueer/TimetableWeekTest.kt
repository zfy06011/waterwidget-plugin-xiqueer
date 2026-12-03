package com.water.widget.plugin.xiqueer

import com.water.widget.plugin.xiqueer.model.Course
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 课表周次与过滤的回归测试。
 *
 * 以下使用合成课程数据覆盖课表周次问题：
 *
 * 1. `week1..week7` 是「周一..周日」，不是「第 1..7 周」
 * 2. `zc` 字段是「本次请求的周次」补零，不是「当前周」
 * 3. `qssj` 是「该周周一」，不是学期起始日
 * 4. `skzs` 排课计划串不可信，不能用它过滤课表
 */
class TimetableWeekTest {

    private fun course(
        name: String = "测试课",
        weekday: Int = 3,
        start: Int = 3,
        end: Int = 4,
        weeks: Set<Int> = emptySet(),
        rawWeeks: String? = null,
        classId: String? = null,
        sectionText: String? = null,
    ) = Course(
        id = "$name-$weekday-$start-$end",
        courseId = "DEMO-COURSE",
        name = name,
        weekday = weekday,
        startSection = start,
        endSection = end,
        weeks = weeks,
        semesterId = "20260",
        rawWeeks = rawWeeks,
        classId = classId,
        sectionText = sectionText,
    )

    // ---------- skzs 不能用来过滤 ----------

    @Test
    fun `计划串与实际不符时 occursIn 会误导`() {
        // 合成示例：示例课程A skzs="4周"，实际第 5~15 周都上。
        // 如果按 occursIn 过滤，第 12 周就会被判为「不上」，整门课消失。
        val c = course(name = "示例课程A", weeks = setOf(4), rawWeeks = "4周")

        assertTrue("按计划串：第 4 周上", c.occursIn(4))
        assertFalse("按计划串：第 12 周不上（但实际是上的）", c.occursIn(12))

        // 所以课表渲染不能依赖这个判断 —— 服务端下发什么就显示什么。
    }

    @Test
    fun `计划串不一致的示例`() {
        // 示例：skzs="1,5,7,9,11,13,15周"，实际 16 周全上
        val declared = setOf(1, 5, 7, 9, 11, 13, 15)
        val c = course(name = "示例课程B", weeks = declared,
            rawWeeks = "1,5,7,9,11,13,15周")

        // occursIn 在偶数周会返回 false，但实际课表可能有
        for (week in listOf(2, 4, 6, 8, 10, 12, 14, 16)) {
            assertFalse("week=$week 按计划串不上", c.occursIn(week))
        }
    }

    @Test
    fun `周次为空时 occursIn 返回 true`() {
        // 「未知」不等于「不上」——这个语义是对的，保留
        val c = course(weeks = emptySet(), rawWeeks = null)
        assertTrue(c.occursIn(1))
        assertTrue(c.occursIn(20))
    }

    // ---------- 签到必需字段 ----------

    @Test
    fun `课程带签到所需的两个字段`() {
        val c = course(
            classId = "DEMO-CLASS-01",
            sectionText = "3-4",
        )
        assertEquals("DEMO-CLASS-01", c.classId)
        assertEquals("3-4", c.sectionText)
    }

    @Test
    fun `节次原串必须保留区间形态`() {
        // 签到接口要求区间串；如果这里被转成 startSection=3 再拼回去，
        // 就会变成 "3"，导致一直返回「老师还未发起签到」
        val c = course(sectionText = "3-4", start = 3, end = 4)
        assertEquals("3-4", c.sectionText)
        assertEquals(3, c.startSection)
        assertEquals(4, c.endSection)
        // 不能用 "${startSection}" 代替 sectionText
        assertTrue(c.sectionText != "${c.startSection}")
    }

    // ---------- 天桶语义 ----------

    @Test
    fun `weekday 用 1 到 7 表示周一到周日`() {
        // 服务端 week1..week7 = 周一..周日，解析后 weekday 保持这个编号
        val monday = course(weekday = 1)
        val sunday = course(weekday = 7)
        assertEquals(1, monday.weekday)
        assertEquals(7, sunday.weekday)
    }

    @Test
    fun `同一门课一天多节次是两条记录`() {
        // 课表里同一门课出现两次（不同节次）很正常，
        // 不能用 courseId 去重
        val a = course(name = "示例课程C", weekday = 2, start = 1, end = 2)
        val b = course(name = "示例课程C", weekday = 2, start = 3, end = 4)

        assertEquals("同一 courseId", a.courseId, b.courseId)
        assertTrue("但是不同的 Course 实例", a.id != b.id)
        assertEquals(1, a.startSection)
        assertEquals(3, b.startSection)
    }
}
