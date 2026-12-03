package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.FreeClassroom
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 空闲教室页。
 *
 * 数据来源：`jwApi.jsp` `type=kxjs&step=detail`
 *
 * 响应是几百间教室的扁平列表，这里按「校区 → 楼栋」分组展示，
 * 并支持按教室名搜索。
 */
internal class ClassroomPage(
    private val ctx: Context,
    private val repo: XiqueerRepository,
    private val scope: CoroutineScope,
    private val onBack: () -> Unit
) {

    private lateinit var holder: LinearLayout
    private var all: List<FreeClassroom> = emptyList()
    private var keyword: String = ""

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
        bar.addView(Ui.kicker(ctx, "ORBIT / CLASSROOMS").apply {
            setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 4), 0, 0)
        })
        bar.addView(android.view.View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 4), 0)
        })
bar.addView(Ui.title(ctx, "空闲教室", 18f).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        bar.addView(TextView(ctx).apply {
            text = "刷新"
            textSize = 14f
            setTextColor(Ui.PRIMARY)
            setOnClickListener { load() }
        })
        root.addView(bar)

        // 搜索框
        val search = EditText(ctx).apply {
            hint = "搜索教室或楼栋"
            textSize = 14f
            setSingleLine()
            setTextColor(Ui.txt(ctx))
            setHintTextColor(Ui.muted(ctx))
            setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 8), Ui.dp(ctx, 14), Ui.dp(ctx, 8))
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                keyword = s?.toString()?.trim().orEmpty()
                render()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        root.addView(search)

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
            val r = withContext(Dispatchers.IO) { repo.freeClassrooms() }
            holder.removeAllViews()
            when (r) {
                is ApiResult.Success -> {
                    all = r.data
                    render()
                }
                is ApiResult.Error -> holder.addView(
                    Ui.body(ctx, "加载失败：${r.message}", 13f).apply {
                        setTextColor(Ui.DANGER)
                    }
                )
            }
        }
    }

    private fun render() {
        holder.removeAllViews()
        if (all.isEmpty()) {
            holder.addView(
                Ui.mutedText(ctx, "暂无空闲教室数据", 13f).apply {
                    setPadding(0, Ui.dp(ctx, 20), 0, 0)
                }
            )
            return
        }

        val filtered = if (keyword.isEmpty()) all else all.filter {
            it.name.contains(keyword, ignoreCase = true) ||
                it.building.orEmpty().contains(keyword, ignoreCase = true)
        }

        if (filtered.isEmpty()) {
            holder.addView(Ui.mutedText(ctx, "没有匹配的教室", 13f))
            return
        }

        holder.addView(
            Ui.mutedText(ctx, "共 ${filtered.size} 间（总计 ${all.size} 间）", 11f).apply {
                setPadding(0, 0, 0, Ui.dp(ctx, 8))
            }
        )

        // 按 校区/楼栋 分组
        val groups = filtered.groupBy { "${it.campus.orEmpty()}|${it.building.orEmpty()}" }
        for ((key, rooms) in groups.entries.sortedBy { it.key }) {
            val parts = key.split('|')
            val title = listOf(parts.getOrNull(0), parts.getOrNull(1))
                .filter { !it.isNullOrBlank() }
                .joinToString(" · ")
            holder.addView(groupCard(title.ifBlank { "未标注楼栋" }, rooms))
        }
    }

    private fun groupCard(title: String, rooms: List<FreeClassroom>): View {
        val card = Ui.card(ctx)

        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(ctx, 6))
        }
        head.addView(Ui.body(ctx, title, 14f).apply {
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        head.addView(Ui.mutedText(ctx, "${rooms.size} 间", 11f))
        card.addView(head)

        // 两列排布，节省纵向空间
        var i = 0
        while (i < rooms.size) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(ctx, 3), 0, Ui.dp(ctx, 3))
            }
            row.addView(roomCell(rooms[i]))
            row.addView(
                if (i + 1 < rooms.size) roomCell(rooms[i + 1])
                else LinearLayout(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                }
            )
            card.addView(row)
            i += 2
        }
        return card
    }

    private fun roomCell(r: FreeClassroom): View = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        setPadding(0, 0, Ui.dp(ctx, 6), 0)
        addView(Ui.body(ctx, r.name, 12f).apply { maxLines = 2 })
        r.capacity?.let {
            addView(Ui.mutedText(ctx, "容纳 $it 人", 10f))
        }
    }
}
