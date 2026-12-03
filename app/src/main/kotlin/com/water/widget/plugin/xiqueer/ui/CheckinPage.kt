package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.CheckinState
import com.water.widget.plugin.xiqueer.model.CheckinVerify
import com.water.widget.plugin.xiqueer.model.Course
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 上课签到页。
 *
 * 设计上的三条原则（都由协议约束推导出来）：
 *
 * 1. **先只读，再谈提交。** 进页面先查状态，只有 `state == "1"`（进行中）
 *    才显示「去签到」按钮。其余状态只展示，不给可以点的东西 ——
 *    对未发起的课提交，服务端会记账但毫无意义。
 *
 * 2. **提交结果要说实话。** 服务端说成功不等于签上了。
 *    提交后自动回查考勤，按落库码给结论；查不到显示「待确认」而不是「失败」。
 *
 * 3. **不伪造定位。** 定位签到需要坐标和距离，服务端是否复核未经验证。
 *    在拿到真实样本前，坐标与距离都发空串 —— 与「老师定位失败」时
 *    官方客户端的行为一致，而不是编一个假位置。
 */
internal class CheckinPage(
    private val ctx: Context,
    private val repo: XiqueerRepository,
    private val scope: CoroutineScope,
    private val course: Course,
    private val onBack: () -> Unit,
) {

    private lateinit var body: LinearLayout
    private lateinit var statusText: TextView
    private var state: CheckinState? = null
    private var busy = false

    fun build(): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Ui.bgTop(ctx), Ui.bg(ctx)),
            )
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
        bar.addView(
            Ui.kicker(ctx, "ORBIT / CHECK-IN").apply {
                setPadding(0, Ui.dp(ctx, 4), 0, 0)
            }
        )
        root.addView(bar)

        // 页头
        root.addView(
            Ui.pageHeading(
                ctx,
                "ORBIT / CHECK-IN",
                course.name,
                "${dayLabel()} · ${course.sectionText ?: "${course.startSection}-${course.endSection}"} 节" +
                    (course.classroom?.let { " · $it" } ?: ""),
            ).apply {
                setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 4), Ui.dp(ctx, 16), Ui.dp(ctx, 6))
            }
        )

        body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 8), Ui.dp(ctx, 16), Ui.dp(ctx, 24))
        }
        root.addView(
            ScrollView(ctx).apply {
                addView(body)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
        )

        statusText = Ui.mutedText(ctx, "", 12f)
        load()
        return root
    }

    private fun dayLabel(): String {
        val names = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        return names.getOrElse(course.weekday - 1) { "未知" }
    }

    private fun load() {
        busy = true
        body.removeAllViews()
        body.addView(Ui.mutedText(ctx, "正在查询签到状态…", 13f))
        scope.launch {
            val r = withContext(Dispatchers.IO) { repo.checkinState(course) }
            busy = false
            body.removeAllViews()
            when (r) {
                is ApiResult.Error -> renderError(r.message)
                is ApiResult.Success -> {
                    state = r.data
                    renderState(r.data)
                }
            }
        }
    }

    private fun renderError(message: String) {
        body.addView(Ui.card(ctx).apply {
            addView(Ui.body(ctx, "查询失败", 15f))
            addView(Ui.mutedText(ctx, message, 12f).apply {
                setPadding(0, Ui.dp(ctx, 6), 0, 0)
            })
        })
        body.addView(Ui.secondaryButton(ctx, "重试").apply {
            setOnClickListener { load() }
        })
    }

    private fun renderState(s: CheckinState) {
        // 状态卡：用主色淡染区分「进行中」和「不可提交」
        val highlight = s.canSubmit
        val card = if (highlight) Ui.accentCard(ctx) else Ui.card(ctx)

        card.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.section(ctx, s.label, 17f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            })
            if (s.signed) {
                addView(chip("已签到", Ui.SUCCESS))
            }
        })

        if (s.message.isNotBlank() && s.message != s.label) {
            card.addView(Ui.mutedText(ctx, s.message, 12f).apply {
                setPadding(0, Ui.dp(ctx, 6), 0, 0)
            })
        }

        // 详情行
        val rows = ArrayList<Pair<String, String>>()
        if (s.code == "1" || s.qdfs.isNotBlank()) {
            rows.add("签到方式" to methodLabel(s.qdfs))
        }
        if (s.startTime.isNotBlank()) rows.add("开始时间" to s.startTime)
        if (s.endTime.isNotBlank()) rows.add("结束时间" to s.endTime)
        if (s.duration.isNotBlank()) rows.add("签到时长" to "${s.duration} 秒")
        if (s.attendanceCode.isNotBlank()) {
            rows.add(
                "我的考勤" to
                    com.water.widget.plugin.xiqueer.model.SkqdProtocol
                        .attendanceLabel(s.attendanceCode)
            )
        }
        if (rows.isNotEmpty()) {
            card.addView(Ui.spacer(ctx, 10))
            card.addView(Ui.divider(ctx))
            for ((k, v) in rows) {
                card.addView(infoRow(k, v))
            }
        }

        body.addView(card)

        // 操作区
        when {
            s.canSubmit -> renderAction(s)
            s.closed -> body.addView(Ui.notice(ctx, "本次签到已结束，窗口已关闭。"))
            else -> body.addView(Ui.notice(ctx, "老师尚未发起签到，稍后刷新再看。"))
        }

        body.addView(Ui.secondaryButton(ctx, "刷新状态").apply {
            setOnClickListener { if (!busy) load() }
        })

        body.addView(
            Ui.notice(
                ctx,
                "签到以服务端考勤记录为准。提交成功后本页会自动回查确认，" +
                    "落库可能有几十秒延迟。",
            )
        )
    }

    private fun renderAction(s: CheckinState) {
        body.addView(Ui.spacer(ctx, 12))
        when (s.method) {
            "qrcode" -> {
                // 二维码必须扫码，本插件不做相机取码
                body.addView(Ui.card(ctx).apply {
                    addView(Ui.body(ctx, "二维码签到", 15f))
                    addView(
                        Ui.mutedText(
                            ctx,
                            "本次签到需要扫描老师屏幕上的二维码，请在原 App 内完成。",
                            12f,
                        ).apply { setPadding(0, Ui.dp(ctx, 6), 0, 0) }
                    )
                })
            }
            "gesture" -> {
                body.addView(Ui.card(ctx).apply {
                    addView(Ui.body(ctx, "手势签到", 15f))
                    addView(
                        Ui.mutedText(
                            ctx,
                            "本次签到需要画出老师指定的手势，请在原 App 内完成。",
                            12f,
                        ).apply { setPadding(0, Ui.dp(ctx, 6), 0, 0) }
                    )
                })
            }
            else -> {
                val btn = Ui.primaryButton(ctx, "签到").apply {
                    setOnClickListener { doSubmit(s) }
                }
                body.addView(btn)
            }
        }
    }

    private fun doSubmit(s: CheckinState) {
        if (busy) return
        busy = true
        body.removeAllViews()
        body.addView(Ui.mutedText(ctx, "正在提交…", 13f))

        scope.launch {
            val submit = withContext(Dispatchers.IO) {
                repo.submitCheckin(course, s, repo.todayString())
            }
            when (submit) {
                is ApiResult.Error -> {
                    busy = false
                    body.removeAllViews()
                    body.addView(Ui.card(ctx).apply {
                        addView(Ui.body(ctx, "提交失败", 15f))
                        addView(Ui.mutedText(ctx, submit.message, 12f).apply {
                            setPadding(0, Ui.dp(ctx, 6), 0, 0)
                        })
                    })
                    body.addView(Ui.secondaryButton(ctx, "返回").apply {
                        setOnClickListener {
                            body.removeAllViews()
                            state?.let { renderState(it) }
                        }
                    })
                }
                is ApiResult.Success -> {
                    val r = submit.data
                    body.removeAllViews()
                    body.addView(
                        Ui.mutedText(
                            ctx,
                            if (r.alreadySigned) "服务端提示已签到，正在核验…"
                            else "已受理，正在核验是否落库…",
                            13f,
                        )
                    )
                    // 三层判定的后两层：回查考勤
                    val verify = withContext(Dispatchers.IO) {
                        repo.verifyCheckin(course)
                    }
                    busy = false
                    renderResult(r.message, verify)
                }
            }
        }
    }

    private fun renderResult(submitMsg: String, verify: CheckinVerify) {
        body.removeAllViews()
        val ok = verify.verified
        val card = Ui.card(ctx)
        card.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.section(ctx, if (ok) "签到成功" else "待确认", 17f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            })
            addView(
                chip(
                    if (ok) "已落库" else "未核实",
                    if (ok) Ui.SUCCESS else Ui.WARN,
                )
            )
        })

        val detail = buildString {
            if (submitMsg.isNotBlank()) append("服务端：$submitMsg\n")
            append(verify.detail.ifBlank {
                if (ok) "考勤记录已确认" else "尚未查到考勤记录"
            })
            if (verify.tried > 1) append("（第 ${verify.tried} 次回查命中）")
        }
        card.addView(Ui.mutedText(ctx, detail.trim(), 12f).apply {
            setPadding(0, Ui.dp(ctx, 8), 0, 0)
        })
        body.addView(card)

        if (!ok) {
            body.addView(
                Ui.notice(
                    ctx,
                    "「待确认」不等于失败。落库可能有延迟，可稍后再点刷新查看。" +
                        "若确认没记上，请用原 App 重新签到。",
                )
            )
        }

        body.addView(Ui.secondaryButton(ctx, "刷新状态").apply {
            setOnClickListener { if (!busy) load() }
        })
    }

    private fun infoRow(key: String, value: String): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(ctx, 7), 0, Ui.dp(ctx, 7))
            addView(Ui.mutedText(ctx, key, 12f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(ctx, 84), ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
            addView(Ui.body(ctx, value, 13f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            })
        }

    private fun chip(text: String, color: Int): TextView =
        TextView(ctx).apply {
            this.text = text
            textSize = 10.5f
            setTextColor(color)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = Ui.dp(ctx, 20).toFloat()
                setColor(Ui.withAlpha(color, 0.12f))
                setStroke(Ui.dp(ctx, 1), Ui.withAlpha(color, 0.45f))
            }
            setPadding(Ui.dp(ctx, 9), Ui.dp(ctx, 3), Ui.dp(ctx, 9), Ui.dp(ctx, 3))
        }

    private fun methodLabel(qdfs: String): String = when (qdfs) {
        "1" -> "定位签到"
        "2" -> "手势签到"
        "3" -> "二维码签到"
        else -> "未发起"
    }

}
