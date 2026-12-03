package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.Grade
import com.water.widget.plugin.xiqueer.model.GradeSummary
import com.water.widget.plugin.xiqueer.model.PassStatus
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 成绩页。
 *
 * 口径约束（需求文档 M05）：
 *   - 服务端没给绩点就不显示绩点，不按百分制自造换算
 *   - 缺失成绩不计 0 分
 *   - 补考/重修记录标注出来，但不重复计学分
 */
internal class GradePage(
    private val ctx: Context,
    private val repo: XiqueerRepository,
    private val scope: CoroutineScope,
    private val semesterId: String,
    private val onBack: () -> Unit
) {

    private lateinit var holder: LinearLayout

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
                // 设计稿的 kicker 行（顶栏上方的小号英文标签）
        bar.addView(Ui.kicker(ctx, "ORBIT / GRADES").apply {
            setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 4), 0, 0)
        })
        bar.addView(android.view.View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 4), 0)
        })
bar.addView(Ui.title(ctx, "学业成绩", 18f).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        bar.addView(TextView(ctx).apply {
            text = "刷新"
            textSize = 14f
            setTextColor(Ui.PRIMARY)
            setOnClickListener { load() }
        })
        root.addView(bar)

        holder = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 4), Ui.dp(ctx, 14), Ui.dp(ctx, 14))
        }
        root.addView(ScrollView(ctx).apply { addView(holder) })

        load()
        return root
    }

    private fun load() {
        holder.removeAllViews()
        holder.addView(Ui.mutedText(ctx, "加载中…", 12f))

        scope.launch {
            val r = withContext(Dispatchers.IO) { repo.grades(semesterId) }
            holder.removeAllViews()
            when (r) {
                is ApiResult.Success -> render(r.data)
                is ApiResult.Error -> holder.addView(
                    Ui.body(ctx, "加载失败：${r.message}", 13f).apply {
                        setTextColor(Ui.DANGER)
                    }
                )
            }
        }
    }

    private fun render(grades: List<Grade>) {
        if (grades.isEmpty()) {
            holder.addView(
                Ui.mutedText(ctx, "本学期暂无成绩记录", 13f).apply {
                    setPadding(0, Ui.dp(ctx, 20), 0, 0)
                }
            )
            return
        }

        val summary = GradeSummary.of(semesterId, grades)

        // 统计卡
        val stat = Ui.card(ctx)
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(statItem("已获学分", "%.1f".format(summary.earnedCredits)))
        row.addView(statItem("已修学分", "%.1f".format(summary.attemptedCredits)))
        row.addView(
            statItem(
                "加权均分",
                summary.weightedAverage?.let { "%.1f".format(it) } ?: "—"
            )
        )
        row.addView(
            statItem(
                "加权绩点",
                // 服务端没提供绩点就显示 —，不自行换算
                summary.weightedGradePoint?.let { "%.2f".format(it) } ?: "—"
            )
        )
        stat.addView(row)
        if (summary.skippedCount > 0) {
            stat.addView(
                Ui.mutedText(
                    ctx,
                    "有 ${summary.skippedCount} 门成绩无法解析为数值，已排除在均分之外",
                    11f
                ).apply { setPadding(0, Ui.dp(ctx, 6), 0, 0) }
            )
        }
        holder.addView(stat)

        // 明细
        for (g in grades.sortedBy { it.courseName }) {
            holder.addView(gradeRow(g))
        }
    }

    private fun statItem(label: String, value: String): View = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        addView(TextView(ctx).apply {
            text = value
            textSize = 17f
            setTextColor(Ui.PRIMARY)
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        addView(Ui.mutedText(ctx, label, 11f).apply { gravity = Gravity.CENTER })
    }

    private fun gradeRow(g: Grade): View {
        val card = Ui.card(ctx)
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        top.addView(Ui.body(ctx, g.courseName, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        // 成绩：保留原始文本（百分制 / 五级制 / 缺考等）
        val scoreText = g.score?.takeIf { it.isNotBlank() } ?: "—"
        top.addView(TextView(ctx).apply {
            text = scoreText
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(
                when (g.passStatus) {
                    PassStatus.FAILED -> Ui.DANGER
                    PassStatus.PASSED -> Ui.SUCCESS
                    else -> Ui.muted(ctx)
                }
            )
        })
        card.addView(top)

        val bits = ArrayList<String>()
        g.credit?.let { if (it > 0) bits.add("%.1f 学分".format(it)) }
        g.gradePoint?.let { bits.add("绩点 %.2f".format(it)) }
        g.courseType?.let { bits.add(it) }
        g.examType?.let { bits.add(it) }
        if (g.isMakeup) bits.add("补考")
        if (g.isRetake) bits.add("重修")

        if (bits.isNotEmpty()) {
            card.addView(Ui.mutedText(ctx, bits.joinToString(" · "), 11f).apply {
                setPadding(0, Ui.dp(ctx, 4), 0, 0)
            })
        }
        return card
    }
}
