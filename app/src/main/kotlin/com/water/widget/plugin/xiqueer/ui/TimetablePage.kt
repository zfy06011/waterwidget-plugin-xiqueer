package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.Course
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 课表页：周网格。
 *
 * 布局：左侧节次列 + 右侧 7 天，可横向滚动。
 * 同一格子里有多门课时竖排显示。
 *
 * 关键处理：
 *   - 单双周用 weeks 集合过滤，当前周不在集合里就不显示
 *   - 周次未知（空集合）的课**始终显示**，因为「未知」不等于「不上」
 *   - 调课（sftk=1）在格子上打标
 */
internal class TimetablePage(
    private val ctx: Context,
    private val repo: XiqueerRepository,
    private val scope: CoroutineScope,
    private val semesterId: String,
    private val onBack: () -> Unit,
    /** 打开签到页。签到入口在课程详情里，由宿主 Activity 负责切页。 */
    private val onOpenCheckin: (Course) -> Unit = {},
) {

    private val dayNames = arrayOf("一", "二", "三", "四", "五", "六", "日")
    private var currentWeek = 0

    /** 请求序号：只接受最新一次加载的回调，防止乱序响应覆盖界面 */
    private var requestSeq = 0
    private var maxWeek = 20
    private var allCourses: List<Course> = emptyList()


    private lateinit var gridHolder: LinearLayout
    private lateinit var headerText: TextView
    private lateinit var statusText: TextView

    /**
     * 纵向滚动容器与滚动位置。
     *
     * 从签到页返回时，`XiqueerActivity.display()` 会先 `removeAllViews()`
     * 再把同一个 View 重新 add 回去 —— detach 之后 ScrollView 的滚动偏移会丢，
     * 用户翻到第 8 节课再回来会跳回顶部。所以自己记住并还原。
     */
    private lateinit var gridScroll: ScrollView
    private var savedScrollY = 0

    fun build(): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 顶栏
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 12), Ui.dp(ctx, 8))
        }
        bar.addView(TextView(ctx).apply {
            text = "‹"
            textSize = 24f
            setTextColor(Ui.PRIMARY)
            setPadding(0, 0, Ui.dp(ctx, 12), 0)
            setOnClickListener { onBack() }
        })
        headerText = Ui.title(ctx, "课表", 18f).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        bar.addView(headerText)
        bar.addView(TextView(ctx).apply {
            text = "本周"
            textSize = 14f
            setTextColor(Ui.PRIMARY)
            setPadding(Ui.dp(ctx, 12), 0, Ui.dp(ctx, 12), 0)
            setOnClickListener { jumpToCurrentWeek() }
        })
        bar.addView(TextView(ctx).apply {
            text = "刷新"
            textSize = 14f
            setTextColor(Ui.PRIMARY)
            setOnClickListener { load() }
        })
        root.addView(bar)

        // 页头（对应设计稿的 ORBIT / TIMETABLE 结构）
        root.addView(
            Ui.pageHeading(
                ctx,
                "ORBIT / TIMETABLE",
                "我的课表",
                "按教学周与星期展开，让时间更加清晰。",
            ).apply {
                setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 4), Ui.dp(ctx, 12), Ui.dp(ctx, 6))
            }
        )
        // 周次切换
        val weekBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 12), 0, Ui.dp(ctx, 12), Ui.dp(ctx, 6))
        }
        weekBar.addView(TextView(ctx).apply {
            text = "‹ 上周"
            textSize = 13f
            setTextColor(Ui.PRIMARY)
            setPadding(0, Ui.dp(ctx, 6), Ui.dp(ctx, 16), Ui.dp(ctx, 6))
            setOnClickListener { shiftWeek(-1) }
        })
        statusText = Ui.mutedText(ctx, "", 12f).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            gravity = Gravity.CENTER
        }
        weekBar.addView(statusText)
        weekBar.addView(TextView(ctx).apply {
            text = "下周 ›"
            textSize = 13f
            setTextColor(Ui.PRIMARY)
            setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 6), 0, Ui.dp(ctx, 6))
            setOnClickListener { shiftWeek(1) }
        })
        root.addView(weekBar)

        gridHolder = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8), Ui.dp(ctx, 8))
        }
        gridScroll = ScrollView(ctx).apply {
            addView(gridHolder)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            // 用户一滚就记住位置，attach 回来时还原
            setOnScrollChangeListener { _, _, scrollY, _, _ -> savedScrollY = scrollY }
            // 页面被宿主重新 attach 时（从签到页返回），子 View 还没测量完，
            // 必须等布局结束后再滚，否则 scrollTo 会被随后的 layout 覆盖成 0。
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    if (savedScrollY <= 0) return
                    v.post { (v as ScrollView).scrollTo(0, savedScrollY) }
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            })
        }
        root.addView(gridScroll)

        load()
        return root
    }

    /**
     * 切换周次。
     *
     * **必须重新请求** —— 课表接口是「给我第 N 周」，每周返回的数据不同
     * （服务端按实际排课下发，含调课/停课）。之前只重渲染不重请求，
     * 翻到哪周看到的都是同一份数据。
     */
    private fun shiftWeek(delta: Int) {
        val next = currentWeek + delta
        if (next < 1 || next > maxWeek) return
        load(week = next)
    }

    /**
     * 回到当前周。
     *
     * 传 0 让实现层去算：它会拉 `week=1` 的 `qssj`（第 1 周周一），
     * 用 `(今天 - qssj) / 7 + 1` 得到周次。
     *
     * 不能用响应里的 `zc` —— 实测那是「本次请求的周次」补零，
     * 传 week=0 时返回 "00"，当当前周用会跳到第 0 周。
     */
    private fun jumpToCurrentWeek() {
        load(week = 0)
    }

    /**
     * 加载指定周；[week] 传 0 表示自动探测当前周。
     *
     * 两个必须处理的时序问题（都由乱序响应引起）：
     *
     * 1. **旧响应覆盖新结果**：快速点「下周」两次，第 10 周的响应
     *    可能晚于第 11 周返回，把界面刷回第 10 周。
     *    用 `requestSeq` 递增序号，只接受最新一次的回调。
     *
     * 2. **元数据与课程错配**：`lastTimetableMeta` 是 API 上的可变字段，
     *    后台卡片刷新会覆盖它。若课程用第 10 周的、meta 用了后台那次的，
     *    就会把第 10 周的课标成别的周次。
     *    所以这里**只从本次结果对应的 meta 取周次**，并核对请求周次一致。
     */
    private fun load(week: Int = currentWeek) {
        val seq = ++requestSeq
        statusText.text = "加载中…"
        scope.launch {
            val requested = week
            val r = withContext(Dispatchers.IO) { repo.timetable(semesterId, requested) }
            // 过期请求直接丢弃：不碰任何 View 或字段
            if (seq != requestSeq) return@launch
            when (r) {
                is ApiResult.Success -> {
                    allCourses = r.data
                    val meta = repo.timetableMeta()
                    // meta 必须是本次请求产出的那份：
                    // 请求周次一致才采信，否则说明被别的请求覆盖了
                    val metaWeek = meta?.currentWeek
                    currentWeek = if (metaWeek != null && (requested == 0 || metaWeek == requested)) {
                        metaWeek
                    } else {
                        if (requested > 0) requested else currentWeek.coerceAtLeast(1)
                    }
                    maxWeek = meta?.maxWeek?.coerceIn(1, 60)
                        ?: r.data.flatMap { it.weeks }.maxOrNull()?.coerceAtLeast(1)
                        ?: 20
                    if (currentWeek < 1) currentWeek = 1
                    renderGrid()
                }
                is ApiResult.Error -> {
                    statusText.text = r.message
                    gridHolder.removeAllViews()
                    gridHolder.addView(
                        Ui.mutedText(ctx, "课表加载失败：${r.message}\n点「刷新」重试", 13f)
                    )
                }
            }
        }
    }

    private fun renderGrid() {
        headerText.text = "课表"
        statusText.text = "第 $currentWeek 周"

        gridHolder.removeAllViews()

        val maxSection = allCourses.maxOfOrNull { it.endSection }?.coerceIn(1, 14) ?: 12

        // 表头：节次 + 周一..周日
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(cell(width = Ui.dp(ctx, if (repo.sectionTimes().isEmpty()) 30 else 44), text = "", bold = false))
        for (d in 0..6) {
            header.addView(
                cell(
                    width = Ui.dp(ctx, 46),
                    text = dayNames[d],
                    bold = true,
                    gravity = Gravity.CENTER
                )
            )
        }
        gridHolder.addView(header)

        // 网格主体
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }

        // 左侧节次列：有作息数据时显示真实时刻
        val times = repo.sectionTimes()
        val colWidth = if (times.isEmpty()) Ui.dp(ctx, 30) else Ui.dp(ctx, 44)
        val sectionCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        for (s in 1..maxSection) {
            val range = times[s]
            sectionCol.addView(
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        colWidth, Ui.dp(ctx, SECTION_HEIGHT)
                    )
                    // 节次号
                    addView(TextView(ctx).apply {
                        text = s.toString()
                        textSize = 11f
                        setTextColor(Ui.muted(ctx))
                        gravity = Gravity.CENTER
                    })
                    // 起止时刻（只有拿到作息数据才显示）
                    if (range != null) {
                        addView(TextView(ctx).apply {
                            text = range.first
                            textSize = 8f
                            setTextColor(Ui.muted(ctx))
                            alpha = 0.85f
                            gravity = Gravity.CENTER
                        })
                        addView(TextView(ctx).apply {
                            text = range.second
                            textSize = 8f
                            setTextColor(Ui.muted(ctx))
                            alpha = 0.6f
                            gravity = Gravity.CENTER
                        })
                    }
                }
            )
        }
        body.addView(sectionCol)

        // 7 天
        val scroll = HorizontalScrollView(ctx)
        val days = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (d in 1..7) {
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            for (s in 1..maxSection) {
                val items = coursesAt(d, s)
                col.addView(sectionCell(items, s))
            }
            days.addView(col)
        }
        scroll.addView(days)
        body.addView(scroll)
        gridHolder.addView(body)

        if (allCourses.isEmpty()) {
            gridHolder.addView(
                Ui.mutedText(ctx, "本学期暂无课程数据", 13f).apply {
                    setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 24), 0, 0)
                }
            )
        } else {
            gridHolder.addView(
                Ui.mutedText(
                    ctx,
                    "共 ${allCourses.size} 节课 · 灰阶为周次未知的课程",
                    11f
                ).apply { setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 12), 0, 0) }
            )
        }
    }

    /**
     * 该星期、该节次上有哪些课。
     *
     * **不做周次过滤** —— 这一点是实测校正过的。
     *
     * 之前这里写的是：
     *
     *     (c.weeks.isEmpty() || currentWeek in c.weeks)
     *
     * 用 `skzs`（排课计划串）判断「这门课本周上不上」，看起来合理，
     * 实际可能漏课。
     *
     * 例如，排课计划的周次可能与当周实际课表不同。
     *
     * 服务端按**实际排课**下发
     * （含调课、停课、教师请假），计划串只是计划，已经和实际脱钩。
     *
     * 所以：请求的是第几周，返回的就是那一周真实要上的课，照单全收。
     */
    private fun coursesAt(weekday: Int, section: Int): List<Course> =
        allCourses.filter { c ->
            c.weekday == weekday &&
                section >= c.startSection && section <= c.endSection
        }

    private fun sectionCell(items: List<Course>, section: Int): View {
        val cellHeight = Ui.dp(ctx, SECTION_HEIGHT)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 46), cellHeight)
            setPadding(Ui.dp(ctx, 1), Ui.dp(ctx, 1), Ui.dp(ctx, 1), Ui.dp(ctx, 1))
        }

        if (items.isEmpty()) {
            box.setBackgroundColor(Color.TRANSPARENT)
            return box
        }

        // 只有「起始节」显示完整课程，后续节次用同色块延续，避免重复文字
        val primary = items.firstOrNull { it.startSection == section } ?: items.first()
        val isStart = primary.startSection == section
        val color = Ui.courseColor(primary.name)

        box.background = Ui.rounded(ctx, color, Ui.dp(ctx, 4).toFloat())

        if (isStart) {
            val tv = TextView(ctx).apply {
                text = primary.name.take(12)
                textSize = 9f
                setTextColor(Color.WHITE)
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 3), Ui.dp(ctx, 2), 0)
                maxLines = 3
            }
            box.addView(tv)

            val room = primary.classroom
            if (!room.isNullOrBlank()) {
                box.addView(TextView(ctx).apply {
                    text = room.take(8)
                    textSize = 8f
                    setTextColor(0xCCFFFFFF.toInt())
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    setPadding(Ui.dp(ctx, 2), 0, Ui.dp(ctx, 2), Ui.dp(ctx, 3))
                })
            }
        }

        // 点击看详情
        box.isClickable = true
        box.setOnClickListener { showCourseDetail(primary) }
        return box
    }

    /**
     * 课程详情弹窗。
     *
     * 加了「查看签到状态」入口 —— 这是签到的唯一入口，
     * 对应原 App 里课程详情页右上角菜单的「上课签到」。
     */
    private fun showCourseDetail(c: Course) {
        val msg = buildString {
            append("课程：${c.name}\n")
            c.teacher?.let { append("教师：$it\n") }
            c.classroom?.let { append("地点：$it\n") }
            append("节次：${c.startSection}-${c.endSection} 节\n")
            // 有作息数据时补上真实时刻
            val times = repo.sectionTimes()
            val st = times[c.startSection]?.first
            val en = times[c.endSection]?.second
            if (st != null && en != null) append("时间：$st - $en\n")
            append("星期：周${dayNames[c.weekday - 1]}\n")
            append("周次：${c.rawWeeks ?: "未提供"}\n")
            if (c.weeks.isEmpty()) append("（周次未知，按每周显示）\n")
        }
        Ui.confirm(ctx, "课程详情", msg, "查看签到") { openCheckin(c) }
    }

    /** 打开签到页；缺班级/节次信息时明确告知，不让用户进一个必然失败的页面 */
    private fun openCheckin(c: Course) {
        if (c.classId.isNullOrBlank() || c.sectionText.isNullOrBlank()) {
            Ui.message(ctx, "无法查看签到", "课程缺少班级或节次信息，请刷新课表后重试。")
            return
        }
        onOpenCheckin(c)
    }

    private fun cell(
        width: Int,
        text: String,
        bold: Boolean,
        gravity: Int = Gravity.CENTER_VERTICAL
    ): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 11f
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(Ui.muted(ctx))
        this.gravity = gravity
        layoutParams = LinearLayout.LayoutParams(width, Ui.dp(ctx, 26))
    }

    private companion object {
        const val SECTION_HEIGHT = 54
    }
}
