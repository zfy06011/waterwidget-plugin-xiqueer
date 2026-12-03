package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.LevelExamScore
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 等级考试成绩页（CET / 普通话 / NCRE 等）。
 *
 * 数据来源：`jwApi.jsp` `type=djkscj&step=detail`
 *
 * 注意：成绩可能是数值（400.00）也可能是等级（二级甲等），
 * 统一按字符串原样展示，不做数值解析。
 */
internal class LevelExamPage(
    private val ctx: Context,
    private val repo: XiqueerRepository,
    private val scope: CoroutineScope,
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
        bar.addView(Ui.kicker(ctx, "ORBIT / LEVEL EXAMS").apply {
            setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 4), 0, 0)
        })
        bar.addView(android.view.View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 4), 0)
        })
bar.addView(Ui.title(ctx, "等级考试成绩", 18f).apply {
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
            val r = withContext(Dispatchers.IO) { repo.levelExamScores() }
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

    private fun render(list: List<LevelExamScore>) {
        if (list.isEmpty()) {
            holder.addView(
                Ui.mutedText(ctx, "暂无等级考试成绩记录", 13f).apply {
                    setPadding(0, Ui.dp(ctx, 20), 0, 0)
                }
            )
            holder.addView(
                Ui.mutedText(
                    ctx,
                    "该数据来自学校教务系统登记的等级考试记录。\n" +
                        "若你参加过 CET / 普通话等考试但此处为空，" +
                        "说明学校尚未录入。",
                    11f
                ).apply { setPadding(0, Ui.dp(ctx, 10), 0, 0) }
            )
            return
        }

        holder.addView(
            Ui.mutedText(ctx, "共 ${list.size} 条记录", 11f).apply {
                setPadding(0, 0, 0, Ui.dp(ctx, 8))
            }
        )

        // 按考试大类分组
        val groups = list.groupBy { it.category ?: "其他" }
        for ((cat, items) in groups.entries.sortedBy { it.key }) {
            holder.addView(categoryCard(cat, items))
        }
    }

    private fun categoryCard(category: String, items: List<LevelExamScore>): View {
        val card = Ui.card(ctx)

        card.addView(Ui.body(ctx, category, 14f).apply {
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, Ui.dp(ctx, 6))
        })

        for (s in items.sortedByDescending { it.examMonth.orEmpty() }) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(ctx, 6), 0, Ui.dp(ctx, 6))
            }

            val left = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(Ui.body(ctx, s.examName, 13f))
            val meta = ArrayList<String>()
            s.examMonth?.let { meta.add(it) }
            // 笔试与操作成绩分开显示（普通话等有口试）
            s.writtenScore?.let { meta.add("笔试 $it") }
            s.practicalScore?.let { meta.add("口试 $it") }
            if (meta.isNotEmpty()) {
                left.addView(Ui.mutedText(ctx, meta.joinToString(" · "), 11f))
            }
            row.addView(left)

            // 综合成绩：可能是分数也可能是等级，原样展示
            row.addView(TextView(ctx).apply {
                text = s.totalScore ?: "—"
                textSize = 16f
                setTextColor(Ui.PRIMARY)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })

            card.addView(row)
        }
        return card
    }
}
