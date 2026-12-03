package com.water.widget.plugin.xiqueer.ui

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.water.widget.plugin.xiqueer.model.School
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 登录页：学校搜索 → 账号密码 → 登录。
 *
 * 学校数据来自内置快照（519 所），离线可用；
 * 搜索同时匹配名称与拼音。
 */
internal class LoginPage(
    private val ctx: Context,
    private val repo: XiqueerRepository,
    private val scope: CoroutineScope,
    private val onLoggedIn: () -> Unit,
    private val onBack: (() -> Unit)? = null
) {

    private var selected: School? = null
    private var busy = false

    fun build(): View {
        val root = Ui.page(ctx)

        if (onBack != null) {
            root.addView(TextView(ctx).apply {
                text = "‹ 返回"
                textSize = 15f
                setTextColor(Ui.PRIMARY)
                setPadding(0, 0, 0, Ui.dp(ctx, 8))
                setOnClickListener { onBack.invoke() }
            })
        }

        root.addView(
            Ui.pageHeading(
                ctx,
                "ORBIT / SIGN IN",
                "登录喜鹊儿",
                "请选择学校并使用本人校园账号登录。",
            )
        )
        root.addView(Ui.spacer(ctx, 18))

        // 学校选择
        val schoolBox = Ui.card(ctx)
        schoolBox.addView(Ui.mutedText(ctx, "学校", 12f))
        val schoolName = Ui.body(ctx, selected?.label ?: "点击选择学校", 16f).apply {
            setPadding(0, Ui.dp(ctx, 4), 0, Ui.dp(ctx, 4))
        }
        schoolBox.addView(schoolName)
        schoolBox.setOnClickListener { pickSchool { s ->
            selected = s
            schoolName.text = s.label
            schoolName.setTextColor(Ui.txt(ctx))
        } }
        root.addView(schoolBox)

        // 账号
        val idBox = Ui.card(ctx)
        idBox.addView(Ui.mutedText(ctx, "学号 / 账号", 12f))
        val idInput = EditText(ctx).apply {
            hint = "请输入学号"
            textSize = 16f
            setSingleLine()
            setTextColor(Ui.txt(ctx))
            setHintTextColor(Ui.muted(ctx))
            background = null
            inputType = InputType.TYPE_CLASS_TEXT
        }
        idBox.addView(idInput)
        root.addView(idBox)

        // 密码
        val pwdBox = Ui.card(ctx)
        pwdBox.addView(Ui.mutedText(ctx, "密码", 12f))
        val pwdInput = EditText(ctx).apply {
            hint = "请输入密码"
            textSize = 16f
            setSingleLine()
            setTextColor(Ui.txt(ctx))
            setHintTextColor(Ui.muted(ctx))
            background = null
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        pwdBox.addView(pwdInput)
        root.addView(pwdBox)

        // 错误提示
        val errorView = Ui.body(ctx, "", 13f).apply {
            setTextColor(Ui.DANGER)
            visibility = View.GONE
            setPadding(0, Ui.dp(ctx, 4), 0, Ui.dp(ctx, 4))
        }
        root.addView(errorView)

        root.addView(Ui.spacer(ctx, 8))

        val button = Ui.primaryButton(ctx, "登录")
        button.setOnClickListener {
            val school = selected
            val id = idInput.text.toString().trim()
            val pwd = pwdInput.text.toString()

            if (school == null) {
                errorView.text = "请先选择学校"
                errorView.visibility = View.VISIBLE
                return@setOnClickListener
            }
            if (id.isEmpty()) {
                errorView.text = "请输入学号"
                errorView.visibility = View.VISIBLE
                return@setOnClickListener
            }
            if (pwd.isEmpty()) {
                errorView.text = "请输入密码"
                errorView.visibility = View.VISIBLE
                return@setOnClickListener
            }
            if (busy) return@setOnClickListener

            busy = true
            button.text = "登录中…"
            button.alpha = 0.6f
            errorView.visibility = View.GONE

            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    repo.login(school, id, pwd.toCharArray())
                }
                busy = false
                button.text = "登录"
                button.alpha = 1f
                when (result) {
                    is com.water.widget.plugin.xiqueer.model.ApiResult.Success -> {
                        pwdInput.setText("")
                        onLoggedIn()
                    }
                    is com.water.widget.plugin.xiqueer.model.ApiResult.Error -> {
                        errorView.text = result.message
                        errorView.visibility = View.VISIBLE
                    }
                }
            }
        }
        root.addView(button)

        root.addView(Ui.spacer(ctx, 20))
        root.addView(
            Ui.mutedText(
                ctx,
                "仅访问本人有权查看的教务数据。\n" +
                    "启用自动续期时，登录凭据会加密保存在本机。",
                12f
            )
        )

        return ScrollView(ctx).apply {
            isFillViewport = true
            addView(root)
        }
    }

    /** 学校选择对话框：搜索 + 列表 */
    private fun pickSchool(onPick: (School) -> Unit) {
        val dialogRoot = Ui.card(ctx)

        dialogRoot.addView(Ui.title(ctx, "选择学校", 18f))

        val search = EditText(ctx).apply {
            hint = "搜索学校名称或拼音"
            textSize = 15f
            setSingleLine()
            setTextColor(Ui.txt(ctx))
            setHintTextColor(Ui.muted(ctx))
        }
        dialogRoot.addView(search)

        val listBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(ctx, 8), 0, 0)
        }
        val scroll = Ui.boundedScroll(ctx, 0.36f).apply {
            addView(listBox)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        dialogRoot.addView(scroll)

        val dialog = Ui.dialog(ctx, dialogRoot)
        dialogRoot.addView(Ui.secondaryButton(ctx, "取消").apply {
            setOnClickListener { dialog.dismiss() }
        })

        fun render(keyword: String) {
            listBox.removeAllViews()
            scroll.scrollTo(0, 0)
            val results = repo.searchSchools(keyword).take(120)
            if (results.isEmpty()) {
                listBox.addView(Ui.mutedText(ctx, "没有匹配的学校", 13f))
                return
            }
            for (s in results) {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(Ui.dp(ctx, 4), Ui.dp(ctx, 10), Ui.dp(ctx, 4), Ui.dp(ctx, 10))
                    isClickable = true
                }
                row.addView(Ui.body(ctx, s.label, 15f))
                // 认证方式未知的学校给出提示，避免用户白填账号
                val rzfs = s.raw["rzfs"].orEmpty()
                if (rzfs.isNotEmpty() && rzfs != "APP_JW") {
                    row.addView(Ui.mutedText(ctx, "该校认证方式（$rzfs）尚未适配", 11f))
                }
                row.addView(View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1
                    )
                    setBackgroundColor(Ui.line(ctx))
                })
                row.setOnClickListener {
                    onPick(s)
                    dialog.dismiss()
                }
                listBox.addView(row)
            }
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) =
                render(s?.toString().orEmpty())
            override fun afterTextChanged(s: Editable?) = Unit
        })

        render("")
        dialog.show()
    }
}
