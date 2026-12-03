package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.Notice
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 消息列表页。
 *
 * 数据来源：`getPushMessageListNew`
 * 服务端返回的是全校通知（停课、调课、教务公告等），不分页时一次给全。
 */
internal class MessagePage(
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
        bar.addView(Ui.kicker(ctx, "ORBIT / NOTICES").apply {
            setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 4), 0, 0)
        })
        bar.addView(android.view.View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 4), 0)
        })
bar.addView(Ui.title(ctx, "消息通知", 18f).apply {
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
            val r = withContext(Dispatchers.IO) { repo.messages() }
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

    private fun render(list: List<Notice>) {
        if (list.isEmpty()) {
            holder.addView(
                Ui.mutedText(ctx, "暂无消息", 13f).apply {
                    setPadding(0, Ui.dp(ctx, 20), 0, 0)
                }
            )
            return
        }

        holder.addView(
            Ui.mutedText(ctx, "共 ${list.size} 条", 11f).apply {
                setPadding(0, 0, 0, Ui.dp(ctx, 8))
            }
        )

        for (n in list) {
            holder.addView(noticeCard(n))
        }
    }

    private fun noticeCard(n: Notice): View {
        val card = Ui.card(ctx).apply {
            isClickable = true
            isFocusable = true
        }

        card.addView(Ui.body(ctx, n.title, 14f))

        val meta = ArrayList<String>()
        n.time?.let { meta.add(it) }
        n.category?.let {
            meta.add(
                when (it) {
                    "third" -> "第三方"
                    else -> it
                }
            )
        }
        if (meta.isNotEmpty()) {
            card.addView(
                Ui.mutedText(ctx, meta.joinToString(" · "), 11f).apply {
                    setPadding(0, Ui.dp(ctx, 6), 0, 0)
                }
            )
        }

        card.setOnClickListener {
            val msg = buildString {
                append(n.title)
                n.time?.let { append("\n\n时间：$it") }
                n.content?.takeIf { it.isNotBlank() }?.let { append("\n\n$it") }
            }
            Ui.message(ctx, "消息详情", msg)
        }
        return card
    }
}
