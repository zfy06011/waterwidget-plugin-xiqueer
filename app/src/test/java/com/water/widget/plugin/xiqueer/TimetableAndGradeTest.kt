package com.water.widget.plugin.xiqueer

import com.water.widget.plugin.xiqueer.model.Course
import com.water.widget.plugin.xiqueer.model.Grade
import com.water.widget.plugin.xiqueer.model.GradeSummary
import com.water.widget.plugin.xiqueer.model.PassStatus
import com.water.widget.plugin.xiqueer.model.WeekParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 课表周次解析与成绩统计测试。
 *
 * 这两块是业务里最容易算错的部分：
 *   - 单双周、跨周区间解析错 → 课表整体错位；
 *   - 补考/重修重复计学分、缺失成绩当 0 分 → 绩点统计失真。
 */
class WeekParserTest {

    @Test
    fun `连续区间解析`() {
        assertEquals((1..8).toSet(), WeekParser.parse("1-8"))
    }

    @Test
    fun `多段区间解析`() {
        assertEquals(
            (1..8).toSet() + (10..16).toSet(),
            WeekParser.parse("1-8,10-16")
        )
    }

    @Test
    fun `中文逗号也能分隔`() {
        assertEquals(
            (1..4).toSet() + (6..8).toSet(),
            WeekParser.parse("1-4，6-8")
        )
    }

    @Test
    fun `单周只取奇数周`() {
        val weeks = WeekParser.parse("1-8单周")
        assertEquals(setOf(1, 3, 5, 7), weeks)
    }

    @Test
    fun `双周只取偶数周`() {
        val weeks = WeekParser.parse("1-8双周")
        assertEquals(setOf(2, 4, 6, 8), weeks)
    }

    @Test
    fun `单个周次`() {
        assertEquals(setOf(5), WeekParser.parse("5"))
    }

    @Test
    fun `空输入返回 null 表示未知`() {
        assertNull(WeekParser.parse(null))
        assertNull(WeekParser.parse(""))
        assertNull(WeekParser.parse("   "))
    }

    @Test
    fun `无法识别的文本返回 null 而不是空集合`() {
        // 空集合会被误当成「每周都上」，必须区分
        assertNull(WeekParser.parse("待定"))
    }

    @Test
    fun `区间颠倒视为非法`() {
        assertNull(WeekParser.parse("8-1"))
    }

    @Test
    fun `超出合理范围视为非法`() {
        assertNull(WeekParser.parse("1-99"))
    }
}

class CourseOccurrenceTest {

    @Test
    fun `有明确周次时按周次判断`() {
        val c = course(weeks = setOf(1, 3, 5))
        assertTrue(c.occursIn(1))
        assertFalse(c.occursIn(2))
        assertTrue(c.occursIn(5))
    }

    @Test
    fun `周次未知时不排除任何周`() {
        // weeks 为空表示「服务端没给」，不能当作「不上课」
        val c = course(weeks = emptySet())
        assertTrue(c.occursIn(1))
        assertTrue(c.occursIn(20))
    }

    private fun course(weeks: Set<Int>) = Course(
        id = "c1",
        courseId = "course-1",
        name = "高等数学",
        weekday = 1,
        startSection = 1,
        endSection = 2,
        weeks = weeks,
        semesterId = "20240"
    )
}

class GradeSummaryTest {

    @Test
    fun `按学分加权计算平均分`() {
        val grades = listOf(
            grade("数学", credit = 4.0, score = "90", passed = true),
            grade("英语", credit = 2.0, score = "60", passed = true)
        )
        val s = GradeSummary.of("20240", grades)
        // (90*4 + 60*2) / 6 = 80
        assertEquals(80.0, s.weightedAverage!!, 0.001)
        assertEquals(6.0, s.earnedCredits, 0.001)
        assertEquals(2, s.courseCount)
    }

    @Test
    fun `缺失成绩不计零分`() {
        val grades = listOf(
            grade("数学", credit = 4.0, score = "90", passed = true),
            grade("英语", credit = 2.0, score = null, passed = PassStatus.UNKNOWN)
        )
        val s = GradeSummary.of("20240", grades)
        // 只按数学算：90
        assertEquals(90.0, s.weightedAverage!!, 0.001)
        assertEquals(1, s.courseCount)
        assertEquals(1, s.skippedCount)
    }

    @Test
    fun `补考记录不重复计学分`() {
        val grades = listOf(
            grade("数学", credit = 4.0, score = "90", passed = true),
            grade("数学", credit = 4.0, score = "75", passed = true, isMakeup = true)
        )
        val s = GradeSummary.of("20240", grades)
        // 已获得学分只算一次
        assertEquals(4.0, s.earnedCredits, 0.001)
        // 已修学分也只算一次
        assertEquals(4.0, s.attemptedCredits, 0.001)
    }

    @Test
    fun `不及格课程计入失败数但不给学分`() {
        val grades = listOf(
            grade("数学", credit = 4.0, score = "50", passed = false)
        )
        val s = GradeSummary.of("20240", grades)
        assertEquals(1, s.failedCount)
        assertEquals(0.0, s.earnedCredits, 0.001)
        assertEquals(4.0, s.attemptedCredits, 0.001)
    }

    @Test
    fun `服务端未提供绩点时不自造绩点`() {
        val grades = listOf(
            grade("数学", credit = 4.0, score = "90", passed = true, gp = null)
        )
        val s = GradeSummary.of("20240", grades)
        // 必须为 null，禁止按别的学校的换算规则估算
        assertNull(s.weightedGradePoint)
    }

    @Test
    fun `服务端提供绩点时加权计算`() {
        val grades = listOf(
            grade("数学", credit = 4.0, score = "90", passed = true, gp = 4.0),
            grade("英语", credit = 2.0, score = "80", passed = true, gp = 3.0)
        )
        val s = GradeSummary.of("20240", grades)
        // (4.0*4 + 3.0*2) / 6 = 3.6667
        assertEquals(3.6667, s.weightedGradePoint!!, 0.001)
    }

    @Test
    fun `无有效成绩时平均值为 null 而非 0`() {
        val s = GradeSummary.of("20240", emptyList())
        assertNull(s.weightedAverage)
        assertNull(s.weightedGradePoint)
        assertEquals(0, s.courseCount)
    }

    private fun grade(
        name: String,
        credit: Double,
        score: String?,
        passed: Boolean,
        isMakeup: Boolean = false,
        gp: Double? = null
    ) = grade(
        name, credit, score,
        if (passed) PassStatus.PASSED else PassStatus.FAILED,
        isMakeup, gp
    )

    private fun grade(
        name: String,
        credit: Double,
        score: String?,
        passed: PassStatus,
        isMakeup: Boolean = false,
        gp: Double? = null
    ) = Grade(
        id = "g-$name",
        courseName = name,
        credit = credit,
        score = score,
        gradePoint = gp,
        semesterId = "20240",
        passStatus = passed,
        isMakeup = isMakeup
    )
}
