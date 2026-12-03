package com.water.widget.plugin.xiqueer

import android.app.Activity
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import com.water.widget.plugin.xiqueer.repository.XiqueerRepository
import com.water.widget.plugin.xiqueer.model.CardRoute
import com.water.widget.plugin.xiqueer.model.CardRoutes
import com.water.widget.plugin.xiqueer.ui.ExamPage
import com.water.widget.plugin.xiqueer.ui.CheckinPage
import com.water.widget.plugin.xiqueer.ui.GradePage
import com.water.widget.plugin.xiqueer.ui.CalendarPage
import com.water.widget.plugin.xiqueer.ui.ClassroomPage
import com.water.widget.plugin.xiqueer.ui.LevelExamPage
import com.water.widget.plugin.xiqueer.ui.LoginPage
import com.water.widget.plugin.xiqueer.ui.MessagePage
import com.water.widget.plugin.xiqueer.ui.SchedulePage
import com.water.widget.plugin.xiqueer.ui.SettingsPage
import com.water.widget.plugin.xiqueer.ui.TimetablePage
import com.water.widget.plugin.xiqueer.ui.TrainingPlanPage
import com.water.widget.plugin.xiqueer.ui.Ui
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 插件主界面。
 *
 * 页面栈用简单的「替换 content」实现，返回键逐层出栈，
 * 不做 Fragment/ Navigation 组件 —— 层数浅，自己管更省事也更好调试。
 */
class XiqueerActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repo: XiqueerRepository
    private lateinit var container: FrameLayout
    private lateinit var decor: FrameLayout
    private var cardToOpen: String? = null
    private var transition: ValueAnimator? = null
    private val backCallback = android.window.OnBackInvokedCallback { goBack() }
    private var backRegistered = false
    internal var hostDark: Boolean? = null
        private set

    /**
     * 宿主要求减少动效。
     *
     * 从宿主打开时读 Intent extra；从桌面独立启动时没有宿主，退回系统级开关
     * （`ValueAnimator.areAnimatorsEnabled()`），不假装知道用户偏好。
     */
    private var reduceMotion: Boolean = false

    private var semesterId: String = ""
    private val pageStack = ArrayList<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        hostDark = intent.hostDark()
        reduceMotion = intent.reducedMotion()
        updateTheme()
        super.onCreate(savedInstanceState)
        repo = XiqueerRepository.get(this)
        cardToOpen = intent.cardId()
        window.setDecorFitsSystemWindows(false)

        container = FrameLayout(this)
        decor = FrameLayout(this).apply {
            addView(Ui.starField(this@XiqueerActivity))
            addView(container)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val keyboard = insets.getInsets(WindowInsets.Type.ime())
                view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
                insets
            }
        }
        setContentView(decor)
        applyChrome()

        if (repo.isLoggedIn()) {
            showHome()
            // 打开插件时后台刷新一次，让宿主首页卡片拿到较新的数据。
            // 卡片本身跑在 Binder 线程只能读缓存，所以必须在这里刷新。
            refreshCardsInBackground()
        } else {
            showLogin()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (hostDark != intent.hostDark()) {
            recreate()
            return
        }
        // 用户可能刚在宿主里改了动效偏好，再次从卡片进入时要跟上
        reduceMotion = intent.reducedMotion()
        cardToOpen = intent.cardId()
        transition?.cancel()
        pageStack.clear()
        if (repo.isLoggedIn()) {
            showHome()
        } else {
            showLogin()
        }
    }

    private fun Intent.cardId(): String? = takeIf { action == OPEN_UI }?.getStringExtra(CARD)

    private fun Intent.hostDark(): Boolean? =
        when (takeIf { action == OPEN_UI }?.getStringExtra(THEME)) {
            "light" -> false
            "dark" -> true
            else -> null
        }

    /**
     * 宿主要求减少动效。
     *
     * 没有宿主（桌面直接启动）时取不到 extra，此时返回 false，
     * 由 [display] 再叠加系统级 `areAnimatorsEnabled()` 判断。
     */
    private fun Intent.reducedMotion(): Boolean =
        takeIf { action == OPEN_UI }?.getBooleanExtra(REDUCED_MOTION, false) ?: false

    private fun updateTheme() {
        setTheme(if (Ui.isDark(this)) android.R.style.Theme_Material_NoActionBar
            else android.R.style.Theme_Material_Light_NoActionBar)
    }

    private fun applyChrome() {
        decor.background = Ui.pageBackground(this)
        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (Ui.isDark(this)) 0 else lightBars, lightBars)
    }

    /**
     * 打开宿主卡片点进来的目标页。
     *
     * 路由解析交给 `CardRoutes.routeFor`（纯函数，可单测），这里只做分发。
     * 对 [CardRoute] 用**穷举 when**：新增一个路由忘记加分支会编译失败，
     * 而不是变成「点了卡片没反应」的死卡片 —— `xiqueer.sync` 曾经就是这样。
     */
    private fun openRequestedCard() {
        val route = CardRoutes.routeFor(cardToOpen) ?: return
        cardToOpen = null
        when (route) {
            CardRoute.TIMETABLE -> showTimetable()
            CardRoute.EXAM -> showExam()
            CardRoute.GRADES -> showGrade()
            CardRoute.SETTINGS -> showSettings()
            CardRoute.SYNC -> syncNow()
        }
    }

    /**
     * 用户主动触发的同步。
     *
     * 与 [refreshCardsInBackground] 的区别：那个有 10 分钟节流、失败静默；
     * 这是用户明确要求的动作，**跳过节流**，并且要让用户看到结果。
     */
    private fun syncNow() {
        scope.launch {
            val sem = withContext(Dispatchers.IO) {
                runCatching { repo.currentSemesterId() }.getOrDefault("")
            }
            if (sem.isBlank()) {
                Ui.message(this@XiqueerActivity, "同步失败", "尚未获取到学期信息，请先刷新课表。")
                return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                val t = repo.timetable(sem)
                val e = repo.exams(sem)
                t is com.water.widget.plugin.xiqueer.model.ApiResult.Success &&
                    e is com.water.widget.plugin.xiqueer.model.ApiResult.Success
            }
            Ui.message(
                this@XiqueerActivity, "同步完成",
                if (ok) "课表与考试安排已更新，返回宿主即可看到最新卡片。"
                else "部分数据同步失败，可稍后重试。"
            )
        }
    }

    /**
     * 后台静默刷新课表与考试，仅用于更新宿主卡片缓存。
     *
     * 与页面加载分开：页面自己有加载态，这里失败不打扰用户。
     * 首次进入时若缓存为空则必刷，否则 10 分钟内不重复刷。
     */
    private fun refreshCardsInBackground() {
        val last = repo.lastSyncedAt()
        val fresh = last > 0 && System.currentTimeMillis() - last < 10 * 60 * 1000
        if (fresh) return

        scope.launch {
            withContext(Dispatchers.IO) {
                val sem = runCatching { repo.currentSemesterId() }.getOrDefault("")
                if (sem.isNotBlank()) {
                    repo.timetable(sem)
                    repo.exams(sem)
                }
            }
        }
    }

    override fun onDestroy() {
        transition?.cancel()
        if (backRegistered) onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        super.onDestroy()
        scope.cancel()
    }

    private fun goBack() {
        if (pageStack.size > 1) {
            pageStack.removeAt(pageStack.size - 1)
            display(pageStack.last(), direction = -1)
        } else {
            finishAfterTransition()
        }
    }

    // ---------- 页面切换 ----------

    private fun pushPage(view: View) {
        val animated = pageStack.isNotEmpty()
        pageStack.add(view)
        display(view, direction = if (animated) 1 else 0)
    }

    private fun display(view: View, direction: Int) {
        val hasPreviousPage = pageStack.size > 1
        if (hasPreviousPage && !backRegistered) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback
            )
        } else if (!hasPreviousPage && backRegistered) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        }
        backRegistered = hasPreviousPage
        transition?.cancel()
        container.removeAllViews()
        container.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        view.alpha = 1f
        view.translationX = 0f
        // 三层判断：首次显示不动画、宿主要求减少动效、系统动画开关被关
        if (direction == 0 || reduceMotion || !ValueAnimator.areAnimatorsEnabled()) return
        transition = Ui.enter(view, direction)
    }

    private fun showLogin() {
        pushPage(
            LoginPage(
                ctx = this,
                repo = repo,
                scope = scope,
                onLoggedIn = {
                    pageStack.clear()
                    showHome()
                    refreshCardsInBackground()
                },
                onBack = ::goBack
            ).build()
        )
    }

    private fun showHome() {
        val root = ScrollView(this).apply { isFillViewport = true }
        val page = Ui.page(this)

        // 顶部：姓名 + 退出
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val profileResult = repo.profile()
        val name = (profileResult as? com.water.widget.plugin.xiqueer.model.ApiResult.Success)
            ?.data?.name ?: "已登录"
        val schoolName = (profileResult as? com.water.widget.plugin.xiqueer.model.ApiResult.Success)
            ?.data?.schoolName ?: ""

        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(Ui.title(this@XiqueerActivity, name, 22f))
            if (schoolName.isNotBlank()) {
                addView(Ui.mutedText(this@XiqueerActivity, schoolName, 12f))
            }
        })
        header.addView(TextView(this).apply {
            text = "设置"
            textSize = 13f
            setTextColor(Ui.PRIMARY)
            setPadding(0, 0, Ui.dp(this@XiqueerActivity, 16), 0)
            setOnClickListener { showSettings() }
        })
        header.addView(TextView(this).apply {
            text = "退出"
            textSize = 13f
            setTextColor(Ui.muted(this@XiqueerActivity))
            setOnClickListener {
                Ui.confirm(this@XiqueerActivity, "退出登录", "确定退出当前账号？", "退出") {
                    logout()
                }
            }
        })
        page.addView(header)
        page.addView(Ui.spacer(this, 16))

        // 学期
        val semesterCard = Ui.card(this)
        semesterCard.addView(Ui.mutedText(this, "当前学期", 12f))
        val semesterText = Ui.body(this, "加载中…", 15f)
        semesterCard.addView(semesterText)
        page.addView(semesterCard)

        scope.launch {
            val id = withContext(Dispatchers.IO) { repo.currentSemesterId() }
            // A sign-out or a new launch may replace this home while the request is running.
            if (pageStack.firstOrNull() !== root) return@launch
            semesterId = id
            if (pageStack.lastOrNull() === root) openRequestedCard()
            val list = withContext(Dispatchers.IO) { repo.semesters() }
            val nameOf = (list as? com.water.widget.plugin.xiqueer.model.ApiResult.Success)
                ?.data?.firstOrNull { it.id == id }?.name ?: id
            semesterText.text = nameOf
        }

        page.addView(Ui.spacer(this, 4))

        // 功能入口
        page.addView(entry("我的课表", "周网格 · 可切换周次") { showTimetable() })
        page.addView(entry("考试安排", "时间 · 考场 · 座位") { showExam() })
        page.addView(entry("学业成绩", "学分 · 均分 · 绩点") { showGrade() })
        page.addView(entry("消息通知", "停课 · 调课 · 教务公告") { showMessages() })
        page.addView(entry("校历", "教学周 · 月份分布") { showCalendar() })
        page.addView(entry("作息时间", "各节次起止时刻") { showSchedule() })
        page.addView(entry("空闲教室", "按楼栋分组 · 可搜索") { showClassrooms() })
        page.addView(entry("等级考试成绩", "CET · 普通话 · NCRE") { showLevelExam() })
        page.addView(entry("培养方案", "按学期 · 理论与实践") { showTrainingPlan() })

        page.addView(Ui.spacer(this, 12))

        // 同步状态
        val synced = repo.lastSyncedAt()
        page.addView(
            Ui.mutedText(
                this,
                if (synced > 0) "上次同步：" + formatTime(synced)
                else "尚未同步业务数据",
                11f
            )
        )

        page.addView(Ui.spacer(this, 16))
        page.addView(
            Ui.mutedText(
                this,
                "数据来源：学校正在使用的喜鹊儿教务服务（非官方客户端）。\n" +
                    "仅在你主动确认签到后提交签到结果。",
                11f
            )
        )

        root.addView(page)
        pushPage(root)
        if (cardToOpen == "xiqueer.account" || semesterId.isNotEmpty()) openRequestedCard()
    }

    private fun entry(title: String, subtitle: String, onClick: () -> Unit): View {
        val card = Ui.card(this).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(Ui.body(this@XiqueerActivity, title, 16f).apply {
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            addView(Ui.mutedText(this@XiqueerActivity, subtitle, 11f))
        })
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 20f
            setTextColor(Ui.muted(this@XiqueerActivity))
        })
        card.addView(row)
        return card
    }

    private fun requireSemester(): String {
        if (semesterId.isBlank()) {
            semesterId = repo.fallbackSemester().id
        }
        return semesterId
    }

    private fun showTimetable() {
        pushPage(
            TimetablePage(
                ctx = this,
                repo = repo,
                scope = scope,
                semesterId = requireSemester(),
                onBack = ::goBack,
                onOpenCheckin = { course -> showCheckin(course) }
            ).build()
        )
    }

    /**
     * 签到页。
     *
     * 入口在课表 → 课程详情 → 「查看签到」，对应原 App 课程详情页
     * 右上角菜单里的「上课签到」。
     */
    private fun showCheckin(course: com.water.widget.plugin.xiqueer.model.Course) {
        pushPage(
            CheckinPage(
                ctx = this,
                repo = repo,
                scope = scope,
                course = course,
                onBack = ::goBack
            ).build()
        )
    }

    private fun showExam() {
        pushPage(
            ExamPage(
                ctx = this,
                repo = repo,
                scope = scope,
                semesterId = requireSemester(),
                onBack = ::goBack
            ).build()
        )
    }

    private fun showGrade() {
        pushPage(
            GradePage(
                ctx = this,
                repo = repo,
                scope = scope,
                semesterId = requireSemester(),
                onBack = ::goBack
            ).build()
        )
    }

    private fun showMessages() {
        pushPage(
            MessagePage(
                ctx = this,
                repo = repo,
                scope = scope,
                onBack = ::goBack
            ).build()
        )
    }

    private fun showCalendar() {
        pushPage(
            CalendarPage(
                ctx = this,
                repo = repo,
                scope = scope,
                semesterId = requireSemester(),
                onBack = ::goBack
            ).build()
        )
    }

    private fun showSchedule() {
        pushPage(
            SchedulePage(
                ctx = this,
                repo = repo,
                scope = scope,
                onBack = ::goBack
            ).build()
        )
    }

    private fun showSettings() {
        pushPage(
            SettingsPage(
                ctx = this,
                repo = repo,
                onBack = ::goBack,
                onLogout = ::logout
            ).build()
        )
    }

    private fun showClassrooms() {
        pushPage(
            ClassroomPage(
                ctx = this,
                repo = repo,
                scope = scope,
                onBack = ::goBack
            ).build()
        )
    }

    private fun showLevelExam() {
        pushPage(
            LevelExamPage(
                ctx = this,
                repo = repo,
                scope = scope,
                onBack = ::goBack
            ).build()
        )
    }

    private fun showTrainingPlan() {
        pushPage(
            TrainingPlanPage(
                ctx = this,
                repo = repo,
                scope = scope,
                onBack = ::goBack
            ).build()
        )
    }

    private fun formatTime(millis: Long): String =
        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
            .format(java.util.Date(millis))

    private fun logout() {
        repo.logout()
        semesterId = ""
        cardToOpen = null
        pageStack.clear()
        showLogin()
    }

    private companion object {
        const val OPEN_UI = "com.water.widget.plugin.OPEN_UI"
        const val CARD = "com.water.widget.plugin.extra.CARD_ID"
        const val THEME = "com.water.widget.plugin.extra.THEME"
        const val REDUCED_MOTION = "com.water.widget.plugin.extra.REDUCED_MOTION"
    }
}
