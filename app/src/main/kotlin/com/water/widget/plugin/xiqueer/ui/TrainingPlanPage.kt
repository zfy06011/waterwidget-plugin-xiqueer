package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.PlanCourse
import com.water.widget.plugin.xiqueer.model.PlanSemester
import com.water.widget.plugin.xiqueer.model.TrainingPlan
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 培养方案页。
 *
 * 数据来源：`jwApi.jsp` `action=jw_apply&type=pyfa&step=list`
 *
 *
 * 设计取舍：
 *   - **理论课程与实践环节分开**，服务端本来就是两个数组，混在一起会让人
 *     以为实践环节也是按学期排的理论课。
 *   - **按学期折叠**。课程全铺开要滚很久，默认只展开当前学期。
 *   - **学分小计放在学期标题行**，学生真正关心的是「这学期多少学分、
 *     毕业还差多少」，而不是逐条学时。
 */
internal class TrainingPlanPage(
    private val ctx: Context,
    private val repo: XiqueerRepository,
    private val scope: CoroutineScope,
    private val onBack: () -> Unit
) {

    private lateinit var holder: LinearLayout
    private var plan: TrainingPlan? = null

    /** 已展开的学期名。默认展开第一个。 */
    private val expanded = HashSet<String>()

    fun build(): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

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
        bar.addView(Ui.title(ctx, "培养方案", 18f).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        bar.addView(TextView(ctx).apply {
            text = "刷新"
            textSize = 14f
            setTextColor(Ui.PRIMARY)
            setOnClickListener { load() }
        })
        root.addView(bar)

        root.addView(
            Ui.pageHeading(
                ctx,
                "ORBIT / CURRICULUM",
                "培养方案",
                "按学期展开的理论课程与实践环节。",
            ).apply {
                setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 4), Ui.dp(ctx, 14), Ui.dp(ctx, 6))
            }
        )

        holder = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 4), Ui.dp(ctx, 14), Ui.dp(ctx, 20))
        }
        root.addView(ScrollView(ctx).apply {
            addView(holder)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        })

        load()
        return root
    }

    private fun load() {
        holder.removeAllViews()
        holder.addView(Ui.mutedText(ctx, "正在获取培养方案…", 12f))

        scope.launch {
            val r = withContext(Dispatchers.IO) { repo.trainingPlan() }
            holder.removeAllViews()
            when (r) {
                is ApiResult.Success -> {
                    plan = r.data
                    if (r.data.semesters.isNotEmpty()) {
                        expanded.add(r.data.semesters.first().name)
                    }
                    render(r.data)
                }
                is ApiResult.Error -> renderError(r.message)
            }
        }
    }

    private fun renderError(message: String) {
        holder.addView(Ui.card(ctx).apply {
            addView(Ui.body(ctx, "获取失败", 15f))
            addView(Ui.mutedText(ctx, message, 12f).apply {
                setPadding(0, Ui.dp(ctx, 6), 0, 0)
            })
        })
        holder.addView(Ui.secondaryButton(ctx, "重试").apply {
            setOnClickListener { load() }
        })
    }

    private fun render(p: TrainingPlan) {
        if (p.isEmpty) {
            holder.addView(Ui.card(ctx).apply {
                addView(Ui.mutedText(ctx, "该校未下发培养方案数据。", 13f))
                addView(
                    Ui.mutedText(
                        ctx,
                        "培养方案由学校教务维护。若你应该有培养方案却看不到，" +
                            "说明学校尚未在系统里录入。",
                        11f,
                    ).apply { setPadding(0, Ui.dp(ctx, 8), 0, 0) }
                )
            })
            return
        }

        holder.addView(summaryCard(p))

        if (p.semesters.isNotEmpty()) {
            holder.addView(Ui.sectionHeader(ctx, "理论课程", "${p.semesters.size} 个学期"))
            for (s in p.semesters) holder.addView(semesterCard(s, "theory"))
        }

        if (p.practices.isNotEmpty()) {
            holder.addView(Ui.sectionHeader(ctx, "实践环节", "${p.practiceCount} 项"))
            for (s in p.practices) holder.addView(semesterCard(s, "practice"))
        }
    }

    /** 顶部总览：门数 / 总学分 / 实践项数 */
    private fun summaryCard(p: TrainingPlan): View {
        val card = Ui.card(ctx)
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val blocks = listOf(
            formatCredits(p.totalCredits + p.totalPracticeCredits) to "总学分",
            p.courseCount.toString() to "理论课",
            p.practiceCount.toString() to "实践环节",
        )
        for ((i, block) in blocks.withIndex()) {
            row.addView(
                metricBlock(block.first, block.second).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    )
                    // 中间插细分隔线，读起来比三坨数字挤在一起清楚
                    if (i > 0) setPadding(0, 0, 0, 0)
                }
            )
        }
        card.addView(row)
        return card
    }

    private fun metricBlock(value: String, label: String): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(TextView(ctx).apply {
                text = value
                textSize = 20f
                setTextColor(Ui.PRIMARY)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
            })
            addView(Ui.mutedText(ctx, label, 11f).apply { gravity = Gravity.CENTER })
        }

    private fun semesterCard(s: PlanSemester, kind: String): View {
        val card = Ui.card(ctx)
        val isOpen = s.name in expanded

        // 标题行：点一下展开/收起
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
        }
        val left = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        left.addView(Ui.body(ctx, s.name, 14f).apply {
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        val meta = ArrayList<String>()
        meta.add("${s.courses.size} 门")
        if (s.credits > 0) meta.add("${formatCredits(s.credits)} 学分")
        left.addView(Ui.mutedText(ctx, meta.joinToString(" · "), 11f))
        head.addView(left)
        head.addView(TextView(ctx).apply {
            text = if (isOpen) "▾" else "▸"
            textSize = 15f
            setTextColor(Ui.muted(ctx))
            setPadding(Ui.dp(ctx, 8), 0, 0, 0)
        })
        head.setOnClickListener {
            if (isOpen) expanded.remove(s.name) else expanded.add(s.name)
            render(plan ?: return@setOnClickListener)
        }
        card.addView(head)

        if (!isOpen) return card

        card.addView(Ui.spacer(ctx, 8))
        card.addView(Ui.divider(ctx))
        for (c in s.courses) {
            card.addView(courseRow(c, kind))
        }
        return card
    }

    private fun courseRow(c: PlanCourse, kind: String): View =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(ctx, 7), 0, Ui.dp(ctx, 7))

            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(Ui.body(ctx, c.displayName, 13f))
            val sub = ArrayList<String>()
            c.category?.let { sub.add(it) }
            c.assessMethod?.let { sub.add(it) }
            c.totalHours?.let { sub.add("$it 学时") }
            if (sub.isNotEmpty()) col.addView(Ui.mutedText(ctx, sub.joinToString(" · "), 10.5f))
            addView(col)

            // 右边：学分。实践环节的「学分」字段可能是空，显示 — 而不是 0
            addView(TextView(ctx).apply {
                text = c.credits?.let { formatCredits(it) } ?: "—"
                textSize = 13f
                setTextColor(if (c.isRequired) Ui.PRIMARY else Ui.muted(ctx))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(Ui.dp(ctx, 8), 0, 0, 0)
                if (kind == "practice" || c.credits == null) alpha = 0.75f
            })
        }

    /** 12.0 → "12"，0.25 → "0.25" */
    private fun formatCredits(v: Double): String =
        if (v % 1.0 == 0.0) v.toInt().toString()
        else String.format(java.util.Locale.CHINA, "%.2f", v).trimEnd('0').trimEnd('.')
}
