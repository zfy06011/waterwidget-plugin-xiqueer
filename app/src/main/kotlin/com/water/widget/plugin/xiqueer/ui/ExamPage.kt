package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.Exam
import com.water.widget.plugin.xiqueer.model.ExamStatus
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 考试安排页。
 *
 * 需求文档明确要求：考场/座位「暂未公布」不能当作考试取消，
 * 必须显式显示「暂未公布」而不是隐藏该行。
 */
internal class ExamPage(
    private val ctx: Context,
    private val repo: XiqueerRepository,
    private val scope: CoroutineScope,
    private val semesterId: String,
    private val onBack: () -> Unit
) {

    private lateinit var holder: LinearLayout
    private lateinit var status: TextView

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
        bar.addView(Ui.kicker(ctx, "ORBIT / EXAMS").apply {
            setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 4), 0, 0)
        })
        bar.addView(android.view.View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 4), 0)
        })
bar.addView(Ui.title(ctx, "考试安排", 18f).apply {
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

        status = Ui.mutedText(ctx, "", 12f)
        holder.addView(status)

        load()
        return root
    }

    private fun load() {
        status.text = "加载中…"
        holder.removeAllViews()
        holder.addView(status)

        scope.launch {
            val r = withContext(Dispatchers.IO) { repo.exams(semesterId) }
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

    private fun render(exams: List<Exam>) {
        if (exams.isEmpty()) {
            holder.addView(
                Ui.mutedText(ctx, "本学期暂无考试安排", 13f).apply {
                    setPadding(0, Ui.dp(ctx, 20), 0, 0)
                }
            )
            return
        }

        val sorted = exams.sortedBy { it.examDate ?: "9999" }
        for (e in sorted) {
            holder.addView(examCard(e))
        }
    }

    private fun examCard(e: Exam): View {
        val card = Ui.card(ctx)

        // 顶行：状态徽标 + 课程名
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val (badgeText, badgeColor) = when (e.status) {
            ExamStatus.UPCOMING -> "待考" to Ui.PRIMARY
            ExamStatus.ONGOING -> "进行中" to Ui.SUCCESS
            ExamStatus.FINISHED -> "已结束" to Ui.muted(ctx)
            ExamStatus.PENDING_INFO -> "待公布" to Ui.WARN
            ExamStatus.UNKNOWN -> "未知" to Ui.muted(ctx)
        }
        top.addView(TextView(ctx).apply {
            text = badgeText
            textSize = 10f
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 6), Ui.dp(ctx, 2), Ui.dp(ctx, 6), Ui.dp(ctx, 2))
            background = Ui.rounded(ctx, badgeColor, Ui.dp(ctx, 4).toFloat())
        })
        top.addView(TextView(ctx).apply {
            text = "  ${e.courseName}"
            textSize = 15f
            setTextColor(Ui.txt(ctx))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        card.addView(top)
        card.addView(Ui.spacer(ctx, 6))

        // 时间
        val timeText = buildString {
            append(e.examDate ?: "时间待公布")
            if (e.startTime != null) {
                append("  ")
                append(e.startTime)
                if (e.endTime != null) append("-${e.endTime}")
            }
        }
        card.addView(Ui.body(ctx, "时间  $timeText", 13f))

        // 地点 —— 未公布时必须显式说明
        card.addView(
            Ui.body(
                ctx,
                "考场  ${e.classroom?.takeIf { it.isNotBlank() } ?: "暂未公布"}",
                13f
            )
        )

        // 座位 —— 同上
        if (e.seatNumber != null) {
            card.addView(Ui.body(ctx, "座位  ${e.seatNumber}", 13f))
        } else {
            card.addView(Ui.mutedText(ctx, "座位  暂未公布", 12f))
        }

        return card
    }
}
