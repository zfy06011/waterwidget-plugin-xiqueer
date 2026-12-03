package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.CalendarMonth
import com.water.widget.plugin.xiqueer.model.SchoolCalendar
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 校历页。
 *
 * 数据来源：`jwApi.jsp` `type=xlcx&step=detail&xnxq=<学期>`
 *
 * 展示方式：按月份分组，每月一个 7 列表格，
 * 每行是一周（左侧标教学周次）。
 */
internal class CalendarPage(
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
        bar.addView(Ui.kicker(ctx, "ORBIT / CALENDAR").apply {
            setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 4), 0, 0)
        })
        bar.addView(android.view.View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 4), 0)
        })
bar.addView(Ui.title(ctx, "校历", 18f).apply {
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
            val r = withContext(Dispatchers.IO) { repo.calendar(semesterId) }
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

    private fun render(cal: SchoolCalendar) {
        if (cal.months.isEmpty()) {
            holder.addView(
                Ui.mutedText(ctx, "暂无校历数据", 13f).apply {
                    setPadding(0, Ui.dp(ctx, 20), 0, 0)
                }
            )
            return
        }

        // 星期表头（服务端给的是「一…日」，可能不含周日）
        val labels = if (cal.weekdayLabels.isNotEmpty()) cal.weekdayLabels
        else listOf("一", "二", "三", "四", "五", "六", "日")

        for (m in cal.months) {
            holder.addView(monthCard(m, labels))
        }

        holder.addView(
            Ui.mutedText(ctx, "数据来源：学校教务系统校历", 11f).apply {
                setPadding(0, Ui.dp(ctx, 12), 0, 0)
            }
        )
    }

    private fun monthCard(m: CalendarMonth, labels: List<String>): View {
        val card = Ui.card(ctx)

        card.addView(Ui.body(ctx, m.label, 15f).apply {
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, Ui.dp(ctx, 8))
        })

        // 表头
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(TextView(ctx).apply {
            text = "周"
            textSize = 10f
            setTextColor(Ui.muted(ctx))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 26), Ui.dp(ctx, 20))
        })
        for (lb in labels) {
            header.addView(TextView(ctx).apply {
                text = lb
                textSize = 10f
                setTextColor(Ui.muted(ctx))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(ctx, 20), 1f)
            })
        }
        card.addView(header)

        // 每周一行
        for (w in m.weeks) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(ctx, 2), 0, Ui.dp(ctx, 2))
            }
            row.addView(TextView(ctx).apply {
                text = if (w.weekNo > 0) w.weekNo.toString() else ""
                textSize = 10f
                setTextColor(Ui.muted(ctx))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 26), Ui.dp(ctx, 26))
            })
            for (i in labels.indices) {
                val day = w.days.getOrNull(i).orEmpty()
                row.addView(TextView(ctx).apply {
                    text = day
                    textSize = 12f
                    // 空日号说明这一天不属于本月，用极淡色区分
                    setTextColor(if (day.isBlank()) Ui.muted(ctx) else Ui.txt(ctx))
                    alpha = if (day.isBlank()) 0.3f else 1f
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, Ui.dp(ctx, 26), 1f)
                })
            }
            card.addView(row)
        }
        return card
    }
}
