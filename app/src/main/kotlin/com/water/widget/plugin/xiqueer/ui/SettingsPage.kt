package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.water.widget.plugin.xiqueer.BuildConfig
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository

/**
 * 设置页。
 *
 * 包含：
 *   - 自动续期开关（关闭即销毁已保存凭据）
 *   - 账号信息与退出
 *   - 接口完成度（如实展示，不假装全都支持）
 */
internal class SettingsPage(
    private val ctx: Context,
    private val repo: XiqueerRepository,
    private val onBack: () -> Unit,
    private val onLogout: () -> Unit
) {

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
        bar.addView(Ui.title(ctx, "设置", 18f))
        root.addView(bar)

        val page = Ui.page(ctx)

        // 账号
        page.addView(sectionTitle("账号"))
        val accountCard = Ui.card(ctx)
        accountCard.addView(Ui.mutedText(ctx, "当前账号", 12f))
        accountCard.addView(Ui.body(ctx, repo.currentUserId().ifBlank { "未知" }, 15f))
        page.addView(accountCard)

        // 自动续期
        page.addView(sectionTitle("登录"))
        val renewCard = Ui.card(ctx)
        val renewRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        renewRow.addView(
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(Ui.body(this@SettingsPage.ctx, "自动续期", 15f))
                addView(
                    Ui.mutedText(
                        this@SettingsPage.ctx,
                        "会话过期时用本机加密保存的凭据静默重登",
                        11f
                    )
                )
            }
        )
        val renewStatus = Ui.body(ctx, "", 13f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        val sw = Switch(ctx).apply {
            isChecked = repo.autoRenewEnabled()
            setOnCheckedChangeListener { _, checked ->
                repo.setAutoRenewEnabled(checked)
                renewStatus.text = if (checked) "已开启自动续期" else "已关闭自动续期，已清除保存的凭据"
                renewStatus.visibility = View.VISIBLE
            }
        }
        renewRow.addView(sw)
        renewCard.addView(renewRow)
        renewCard.addView(
            Ui.mutedText(
                ctx,
                "凭据使用 Android Keystore 的不可导出密钥加密，卸载应用即销毁。\n" +
                    "关闭后：会话过期需要手动重新登录。",
                11f
            ).apply { setPadding(0, Ui.dp(ctx, 8), 0, 0) }
        )
        renewCard.addView(renewStatus)
        page.addView(renewCard)

        // 接口状态
        page.addView(sectionTitle("功能支持"))
        val apiCard = Ui.card(ctx)
        for ((name, status) in repo.apiStatus()) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(ctx, 4), 0, Ui.dp(ctx, 4))
            }
            row.addView(Ui.body(ctx, name, 13f).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(Ui.mutedText(ctx, statusText(status.name), 12f))
            apiCard.addView(row)
        }
        page.addView(apiCard)

        // 数据
        page.addView(sectionTitle("数据"))
        val dataCard = Ui.card(ctx)
        val synced = repo.lastSyncedAt()
        dataCard.addView(
            Ui.body(
                ctx,
                if (synced > 0) "上次同步：" + formatTime(synced) else "尚未同步",
                13f
            )
        )
        page.addView(dataCard)

        // 退出
        page.addView(Ui.spacer(ctx, 20))
        val quit = Ui.primaryButton(ctx, "退出登录").apply {
            background = Ui.rounded(ctx, Ui.DANGER, Ui.dp(ctx, 10).toFloat())
        }
        quit.setOnClickListener {
            Ui.confirm(ctx, "退出登录", "退出后需要重新输入账号密码。", "退出", onLogout)
        }
        page.addView(quit)

        page.addView(Ui.spacer(ctx, 20))
        page.addView(
            Ui.mutedText(
                ctx,
                "喜鹊儿插件 ${BuildConfig.VERSION_NAME}\n" +
                    "非官方客户端，数据来自学校正在使用的教务服务。\n" +
                    "仅在你主动确认签到后提交签到结果。",
                11f
            )
        )

        root.addView(ScrollView(ctx).apply { addView(page) })
        return root
    }

    private fun sectionTitle(text: String): View = TextView(ctx).apply {
        this.text = text
        textSize = 12f
        setTextColor(Ui.muted(ctx))
        setPadding(Ui.dp(ctx, 4), Ui.dp(ctx, 12), 0, Ui.dp(ctx, 6))
    }

    private fun statusText(status: String): String = when (status) {
        "VERIFIED" -> "已支持"
        "IMPLEMENTED" -> "已实现"
        "TODO" -> "待验证"
        else -> status
    }

    private fun formatTime(millis: Long): String =
        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
            .format(java.util.Date(millis))
}
