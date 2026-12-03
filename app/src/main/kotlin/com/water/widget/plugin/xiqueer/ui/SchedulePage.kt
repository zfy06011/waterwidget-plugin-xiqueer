package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.SectionSchedule
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 作息时间页。
 *
 * 数据来源：`jwApi.jsp` `type=zxsj&step=detail`
 *
 * 这是课表本来缺的那块 —— 之前只能显示「第 1-2 节」，
 * 现在能显示「08:30--09:15」。
 */
internal class SchedulePage(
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
        bar.addView(Ui.kicker(ctx, "ORBIT / SCHEDULE").apply {
            setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 4), 0, 0)
        })
        bar.addView(android.view.View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 4), 0)
        })
bar.addView(Ui.title(ctx, "作息时间", 18f).apply {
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
            val r = withContext(Dispatchers.IO) { repo.sectionSchedule() }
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

    private fun render(list: List<SectionSchedule>) {
        if (list.isEmpty()) {
            holder.addView(
                Ui.mutedText(ctx, "暂无作息时间数据", 13f).apply {
                    setPadding(0, Ui.dp(ctx, 20), 0, 0)
                }
            )
            return
        }

        val card = Ui.card(ctx)
        for (s in list) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(ctx, 7), 0, Ui.dp(ctx, 7))
            }
            // 节次
            row.addView(TextView(ctx).apply {
                text = s.label
                textSize = 14f
                setTextColor(Ui.txt(ctx))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            // 时段
            row.addView(TextView(ctx).apply {
                text = s.raw.replace("--", " – ")
                textSize = 14f
                setTextColor(Ui.PRIMARY)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            card.addView(row)

            if (s.note != null) {
                card.addView(
                    Ui.mutedText(ctx, "备注：${s.note}", 11f).apply {
                        setPadding(Ui.dp(ctx, 4), 0, 0, Ui.dp(ctx, 4))
                    }
                )
            }

            // 分隔线
            card.addView(View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1
                )
                setBackgroundColor(Ui.line(ctx))
            })
        }
        holder.addView(card)

        holder.addView(
            Ui.mutedText(ctx, "课表按此作息显示真实时刻", 11f).apply {
                setPadding(0, Ui.dp(ctx, 10), 0, 0)
            }
        )
    }
}
