package com.water.widget.plugin.xiqueer.ui

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.XiqueerActivity

/**
 * 视觉体系。
 *
 * 对齐 WaterWidget 的「星轨」设计稿：
 *   棕金主色 + 衬线标题 + 纸感底色 + 细描边卡片。
 *
 * 与上一版的差别（不是微调，是换了一套）：
 *   - 主色从 Google 蓝 `0xFF1A73E8` 换成棕金 `0xFFA47A52`
 *   - 底色从纯白换成带暖调的纸色，深色则接近墨蓝
 *   - 标题用衬线，正文用无衬线，形成层次
 *   - 卡片从「填充 + 圆角」改成「细描边 + 极淡填充」
 *   - 强调不用高饱和填充，用 12% 左右的主色淡染
 *
 * 不引入 Compose：插件要独立升级、体积可控，基础 View 足够表达
 * 课表网格 / 列表这类形态，而且冷启动更快。
 */
internal object Ui {

    // ---------------- 配色 ----------------

    /** 主色：棕金。整个界面的视觉锚点。 */
    const val ACCENT = 0xFFA47A52.toInt()

    // 浅色（纸感暖白）
    private const val BG_LIGHT = 0xFFF7F5F1.toInt()
    private const val BG_TOP_LIGHT = 0xFFF0EBE3.toInt()
    private const val SURFACE_LIGHT = 0xFFFFFCF8.toInt()
    private const val INK_LIGHT = 0xFF342D26.toInt()
    private const val MUTED_LIGHT = 0xFF6D6257.toInt()
    private const val HAIRLINE_LIGHT = 0xFFDCD3C7.toInt()

    // 深色（墨蓝）
    private const val BG_DARK = 0xFF0A1015.toInt()
    private const val BG_TOP_DARK = 0xFF142129.toInt()
    private const val SURFACE_DARK = 0xFF111C23.toInt()
    private const val INK_DARK = 0xFFEDF1ED.toInt()
    private const val MUTED_DARK = 0xFF9BAEB5.toInt()
    private const val HAIRLINE_DARK = 0xFF34444E.toInt()

    // 语义色（低饱和，与棕金不打架）
    const val DANGER = 0xFFB3564B.toInt()
    const val SUCCESS = 0xFF5B7A5A.toInt()
    const val WARN = 0xFFB08A4A.toInt()

    // ---------------- 排版 ----------------

    /**
     * 标题用衬线。Android 上可用的衬线只有 `serif` 家族，
     * 对应设备上的 Noto Serif / Droid Serif，中文会回退到宋体类字形。
     * 拿不到就退回默认，不影响布局。
     */
    private val SERIF: Typeface? = runCatching {
        Typeface.create("serif", Typeface.NORMAL)
    }.getOrNull()

    private val SERIF_BOLD: Typeface? = runCatching {
        Typeface.create("serif", Typeface.BOLD)
    }.getOrNull()

    // ---------------- 基础工具 ----------------

    fun dp(ctx: Context, v: Int): Int =
        android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            ctx.resources.displayMetrics,
        ).toInt()

    fun isDark(ctx: Context): Boolean {
        (ctx as? XiqueerActivity)?.hostDark?.let { return it }
        val mode = ctx.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    fun bg(ctx: Context): Int = if (isDark(ctx)) BG_DARK else BG_LIGHT

    /** 背景顶部的微光渐变用的第二色（星轨的光晕感来源之一） */
    fun bgTop(ctx: Context): Int = if (isDark(ctx)) BG_TOP_DARK else BG_TOP_LIGHT

    fun bgs(ctx: Context): Int = if (isDark(ctx)) SURFACE_DARK else SURFACE_LIGHT

    fun txt(ctx: Context): Int = if (isDark(ctx)) INK_DARK else INK_LIGHT

    fun muted(ctx: Context): Int = if (isDark(ctx)) MUTED_DARK else MUTED_LIGHT

    fun line(ctx: Context): Int = if (isDark(ctx)) HAIRLINE_DARK else HAIRLINE_LIGHT

    /** 主色淡染：用作选中态、图标底、强调块 */
    fun accentSoft(ctx: Context): Int =
        withAlpha(ACCENT, if (isDark(ctx)) 0.15f else 0.105f)

    /**
     * 兼容别名。
     *
     * 旧代码里大量 `setTextColor(Ui.PRIMARY)` / `Ui.MUTED` 直接引用常量。
     * 换配色后语义仍然是「主色」和「弱化色」，所以保留这两个名字，
     * 指向新色值即可，避免 40 多处无意义改动。
     */
    const val PRIMARY = ACCENT
    const val MUTED = MUTED_LIGHT

    fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    // ---------------- 文字 ----------------

    /** 页标题（衬线，大字号） */
    fun title(ctx: Context, text: String, size: Float = 20f): TextView =
        TextView(ctx).apply {
            this.text = text
            textSize = size
            setTextColor(txt(ctx))
            gravity = Gravity.START
            SERIF_BOLD?.let { typeface = it }
        }

    /** 次级标题 / 分节标题（衬线） */
    fun section(ctx: Context, text: String, size: Float = 16f): TextView =
        TextView(ctx).apply {
            this.text = text
            textSize = size
            setTextColor(txt(ctx))
            SERIF?.let { typeface = it }
        }

    /** 正文 */
    fun body(ctx: Context, text: String, size: Float = 14f): TextView =
        TextView(ctx).apply {
            this.text = text
            textSize = size
            setTextColor(txt(ctx))
            setLineSpacing(0f, 1.35f)
        }

    /** 弱化文字 */
    fun mutedText(ctx: Context, text: String, size: Float = 12f): TextView =
        TextView(ctx).apply {
            this.text = text
            textSize = size
            setTextColor(muted(ctx))
        }

    /** 小号英文标签（对应设计稿里的 ORBIT / ACADEMIC 那种 kicker） */
    fun kicker(ctx: Context, text: String): TextView =
        TextView(ctx).apply {
            this.text = text.uppercase()
            textSize = 10f
            setTextColor(ACCENT)
            letterSpacing = 0.175f
            typeface = Typeface.MONOSPACE
        }

    /**
     * 页头组合：kicker（前置短横线）+ 衬线大标题 + 副标题。
     *
     * 这是设计稿里每页顶部的固定结构：
     *
     *     ——— ORBIT / TIMETABLE
     *     我的课表
     *     按教学周与星期展开，让时间更加清晰。
     */
    fun pageHeading(
        ctx: Context,
        kickerText: String,
        heading: String,
        subtitle: String?,
    ): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL

        // kicker 行：左侧一段 19dp 主色短线 + 文字
        addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(View(ctx).apply {
                setBackgroundColor(ACCENT)
                layoutParams = LinearLayout.LayoutParams(dp(ctx, 19), dp(ctx, 1)).apply {
                    rightMargin = dp(ctx, 9)
                }
            })
            addView(kicker(ctx, kickerText))
        })

        addView(spacer(ctx, 10))
        addView(title(ctx, heading, 30f).apply {
            setLineSpacing(0f, 1.17f)
            letterSpacing = 0.02f
        })

        if (!subtitle.isNullOrBlank()) {
            addView(spacer(ctx, 10))
            addView(mutedText(ctx, subtitle, 12.5f).apply {
                setLineSpacing(0f, 1.7f)
            })
        }
    }

    /**
     * 星轨背景。
     *
     * 设计稿的底纹是一层极淡的散点 + 右上角大光晕。
     * 这里用 Canvas 绘制，作为页面根容器的背景层，
     * 点位置用确定性的伪随机（不依赖 Random，保证每次一致）。
     */
    fun starField(ctx: Context): View =
        object : View(ctx) {
            private val paint = android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG,
            )

            override fun onDraw(canvas: android.graphics.Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0f || h <= 0f) return

                val dark = isDark(context)

                // 右上角光晕
                paint.style = android.graphics.Paint.Style.FILL
                paint.color = withAlpha(ACCENT, if (dark) 0.095f else 0.05f)
                canvas.drawCircle(w * 0.83f, h * 0.14f, w * 0.27f, paint)

                // 散点：145 个，位置用线性同余确定
                for (i in 0 until 145) {
                    val x = ((i * 131 + 13) % 997) / 997f * w
                    val y = ((i * 263 + 101) % 991) / 991f * h
                    val r = if (i % 13 == 0) dp(context, 1).toFloat() else 0.42f * dpFactor
                    val alpha = when {
                        dark && i % 4 == 0 -> 0.27f
                        dark -> 0.10f
                        i % 4 == 0 -> 0.16f
                        else -> 0.055f
                    }
                    paint.color = withAlpha(ACCENT, alpha)
                    canvas.drawCircle(x, y, r, paint)
                }
            }

            private val dpFactor: Float
                get() = context.resources.displayMetrics.density
        }.apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

    // ---------------- 容器 ----------------

    /**
     * 页面根容器。
     *
     * 背景用垂直渐变（顶部微亮 → 底部底色），模拟设计稿里的星轨光晕。
     */
    fun pageBackground(ctx: Context): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(bgTop(ctx), bg(ctx)),
        )

    fun page(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 16))
    }

    fun enter(view: View, direction: Int): ValueAnimator {
        val ctx = view.context
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeWidth = dp(ctx, 2).toFloat()
        }
        val trail = object : android.graphics.drawable.Drawable() {
            var progress = 0f

            override fun draw(canvas: android.graphics.Canvas) {
                val x = bounds.width() * (if (direction > 0) 0.68f + progress * 0.25f
                    else 0.32f - progress * 0.25f)
                val y = dp(ctx, 7).toFloat()
                paint.color = withAlpha(ACCENT, (1f - progress) * 0.5f)
                canvas.drawLine(x - direction * dp(ctx, 30), y, x, y, paint)
            }

            override fun setAlpha(alpha: Int) = Unit
            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
            @Suppress("DEPRECATION")
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        }
        view.overlay.add(trail)
        val distance = direction * dp(ctx, 14)
        view.alpha = 0.82f
        view.translationX = distance.toFloat()
        return ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                val progress = it.animatedValue as Float
                view.alpha = 0.82f + 0.18f * progress
                view.translationX = distance * (1f - progress)
                trail.setBounds(0, 0, view.width, dp(ctx, 11))
                trail.progress = progress
                trail.invalidateSelf()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    view.overlay.remove(trail)
                    view.alpha = 1f
                    view.translationX = 0f
                }
            })
            start()
        }
    }

    fun dialog(ctx: Context, panel: LinearLayout): Dialog =
        Dialog(ctx).apply {
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            setContentView(panel)
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setOnShowListener {
                val width = ctx.resources.displayMetrics.widthPixels - dp(ctx, 40)
                window?.setLayout(minOf(width, dp(ctx, 480)), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }

    fun boundedScroll(ctx: Context, heightFraction: Float): ScrollView =
        object : ScrollView(ctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val limit = dp(ctx, (ctx.resources.configuration.screenHeightDp * heightFraction).toInt())
                val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) limit
                    else minOf(MeasureSpec.getSize(heightMeasureSpec), limit)
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST))
            }
        }

    fun message(ctx: Context, title: String, text: String, close: String = "关闭") {
        showMessage(ctx, title, text, close)
    }

    fun confirm(ctx: Context, title: String, text: String, confirm: String, action: () -> Unit) {
        showMessage(ctx, title, text, "取消", confirm, action)
    }

    private fun showMessage(
        ctx: Context, title: String, text: String, close: String,
        confirm: String? = null, action: (() -> Unit)? = null
    ) {
        val panel = card(ctx)
        val dialog = dialog(ctx, panel)
        panel.addView(this.title(ctx, title, 21f))
        panel.addView(spacer(ctx, 12))
        panel.addView(boundedScroll(ctx, 0.42f).apply { addView(body(ctx, text)) })
        panel.addView(spacer(ctx, 12))
        if (confirm != null && action != null) {
            panel.addView(primaryButton(ctx, confirm).apply {
                setOnClickListener { dialog.dismiss(); action() }
            })
            panel.addView(spacer(ctx, 8))
        }
        panel.addView(secondaryButton(ctx, close).apply {
            setOnClickListener { dialog.dismiss() }
        })
        dialog.show()
    }

    /**
     * 卡片。
     *
     * 设计稿里的卡片是「极淡填充 + 1px 描边 + 20dp 圆角」，
     * 不是实心块。这里对齐。
     */
    fun card(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(ctx, 15), dp(ctx, 13), dp(ctx, 15), dp(ctx, 13))
        background = cardDrawable(ctx, highlight = false)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(ctx, 10) }
    }

    /** 强调卡片：主色淡染 + 主色描边 */
    fun accentCard(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(ctx, 15), dp(ctx, 13), dp(ctx, 15), dp(ctx, 13))
        background = cardDrawable(ctx, highlight = true)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(ctx, 10) }
    }

    private fun cardDrawable(ctx: Context, highlight: Boolean): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(ctx, 20).toFloat()
            if (highlight) {
                setColor(blend(bgs(ctx), ACCENT, if (isDark(ctx)) 0.065f else 0.045f))
                setStroke(dp(ctx, 1), withAlpha(ACCENT, 0.42f))
            } else {
                setColor(withAlpha(bgs(ctx), 0.92f))
                setStroke(dp(ctx, 1), withAlpha(line(ctx), 0.85f))
            }
        }

    /** 主色淡染的圆角块（图标底、标签底） */
    fun softChip(ctx: Context, radius: Int = 11): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(ctx, radius).toFloat()
            setColor(accentSoft(ctx))
        }

    /** 描边圆角块（次级按钮、标签） */
    fun outlineChip(ctx: Context, radius: Int = 11, active: Boolean = false): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(ctx, radius).toFloat()
            setColor(if (active) accentSoft(ctx) else withAlpha(bgs(ctx), 0.6f))
            setStroke(
                dp(ctx, 1),
                if (active) withAlpha(ACCENT, 0.65f) else line(ctx),
            )
        }

    fun rounded(ctx: Context, color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }

    fun roundedOutline(ctx: Context, color: Int, radius: Float, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            cornerRadius = radius
            setStroke(dp(ctx, 1), stroke)
        }

    fun spacer(ctx: Context, h: Int): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, h),
        )
    }

    // ---------------- 组件 ----------------

    /** 主按钮：棕金实心 + 白字 */
    fun primaryButton(ctx: Context, text: String): TextView =
        TextView(ctx).apply {
            this.text = text
            textSize = 15f
            setTextColor(if (isDark(ctx)) BG_DARK else Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(ctx, 12), 0, dp(ctx, 12))
            background = rounded(ctx, if (isDark(ctx)) 0xFFD0B08A.toInt() else 0xFF785538.toInt(),
                dp(ctx, 12).toFloat())
            minHeight = dp(ctx, 48)
            isClickable = true
            isFocusable = true
        }

    /** 次按钮：描边 + 主色文字 */
    fun secondaryButton(ctx: Context, text: String): TextView =
        TextView(ctx).apply {
            this.text = text
            textSize = 14f
            setTextColor(if (isDark(ctx)) 0xFFD0B08A.toInt() else 0xFF785538.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10))
            background = outlineChip(ctx, radius = 12, active = true)
            minHeight = dp(ctx, 48)
            isClickable = true
            isFocusable = true
        }

    /** 区块标题行：左侧衬线标题 + 右侧可选附加信息 */
    fun sectionHeader(ctx: Context, title: String, meta: String? = null): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 2), dp(ctx, 18), dp(ctx, 2), dp(ctx, 10))
            addView(
                section(ctx, title, 17f).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
                    )
                },
            )
            if (meta != null) {
                addView(mutedText(ctx, meta, 11f))
            }
        }

    /** 一行「图标 + 标题 + 副标题 + 右箭头」 */
    fun entry(
        ctx: Context,
        icon: String,
        title: String,
        subtitle: String?,
        trailing: String? = null,
        onClick: (() -> Unit)? = null,
    ): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(ctx, 10), 0, dp(ctx, 10))

        // 图标底：主色淡染圆角块 + 单字符符号
        addView(TextView(ctx).apply {
            text = icon
            textSize = 16f
            setTextColor(ACCENT)
            gravity = Gravity.CENTER
            background = softChip(ctx, radius = 11)
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38))
        })

        addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 13), 1)
        })

        addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
            )
            addView(body(ctx, title, 13.5f).apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            })
            if (subtitle != null) {
                addView(mutedText(ctx, subtitle, 11f).apply {
                    setPadding(0, dp(ctx, 3), 0, 0)
                })
            }
        })

        if (trailing != null) {
            addView(mutedText(ctx, trailing, 11f).apply {
                setPadding(0, 0, dp(ctx, 8), 0)
            })
        }
        addView(mutedText(ctx, "›", 18f))

        if (onClick != null) {
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    /** 细分隔线 */
    fun divider(ctx: Context): View = View(ctx).apply {
        setBackgroundColor(withAlpha(line(ctx), 0.7f))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1),
        )
    }

    /** 数字指标（大号衬线数字 + 小字标签） */
    fun metric(ctx: Context, value: String, label: String): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(title(ctx, value, 25f))
            addView(mutedText(ctx, label, 10.5f).apply {
                setPadding(0, dp(ctx, 3), 0, 0)
            })
        }

    /** 底部说明（对应设计稿每页底部的 _Notice） */
    fun notice(ctx: Context, text: String): TextView =
        mutedText(ctx, "ⓘ  $text", 11f).apply {
            setPadding(dp(ctx, 2), dp(ctx, 14), dp(ctx, 2), 0)
            setLineSpacing(0f, 1.5f)
        }

    /**
     * 课程格子配色。
     *
     * 设计稿里课表格子是主色系的不同深浅，而不是彩虹色。
     * 这里改成「主色相 + 不同明度」，整体仍然协调。
     */
    private val COURSE_SHADES = intArrayOf(
        0xFFA47A52.toInt(), 0xFF8C6A48.toInt(), 0xFFB98F65.toInt(),
        0xFF7A5C3E.toInt(), 0xFFC4A078.toInt(), 0xFF6B5138.toInt(),
        0xFFD0B08A.toInt(), 0xFF5C4630.toInt(),
    )

    fun courseColor(key: String): Int {
        if (key.isEmpty()) return COURSE_SHADES[0]
        var h = 0
        for (c in key) h = h * 31 + c.code
        return COURSE_SHADES[Math.abs(h) % COURSE_SHADES.size]
    }

    /** 两个颜色按比例混合（t=0 取 a，t=1 取 b） */
    private fun blend(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        return Color.argb(
            Color.alpha(a),
            (Color.red(a) * (1 - f) + Color.red(b) * f).toInt(),
            (Color.green(a) * (1 - f) + Color.green(b) * f).toInt(),
            (Color.blue(a) * (1 - f) + Color.blue(b) * f).toInt(),
        )
    }
}
