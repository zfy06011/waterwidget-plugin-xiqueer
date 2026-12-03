package com.water.widget.plugin.xiqueer.repository

import android.content.Context
import com.water.widget.plugin.xiqueer.api.ApiStatus
import com.water.widget.plugin.xiqueer.api.GatewayClient
import com.water.widget.plugin.xiqueer.api.XiqueerApiImpl
import com.water.widget.plugin.xiqueer.auth.CredentialVault
import com.water.widget.plugin.xiqueer.auth.SchoolRepository
import com.water.widget.plugin.xiqueer.auth.SessionHolderImpl
import com.water.widget.plugin.xiqueer.model.ApiError
import com.water.widget.plugin.xiqueer.model.ApiResult
import com.water.widget.plugin.xiqueer.model.Course
import com.water.widget.plugin.xiqueer.model.Exam
import com.water.widget.plugin.xiqueer.model.Grade
import com.water.widget.plugin.xiqueer.model.School
import com.water.widget.plugin.xiqueer.model.Semester
import com.water.widget.plugin.xiqueer.model.StudentProfile
import com.water.widget.plugin.xiqueer.model.CheckinState
import com.water.widget.plugin.xiqueer.model.CheckinSubmitResult
import com.water.widget.plugin.xiqueer.model.CheckinVerify
import com.water.widget.plugin.xiqueer.model.SectionMatch
import com.water.widget.plugin.xiqueer.storage.CacheStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 业务数据统一入口。
 *
 * 会话过期自动续期
 * ----------------
 * 服务端在会话失效时返回 `{"errcode":"-1","message":"口令失败"}`。
 * 这里统一拦截：
 *
 *   1. 收到 AUTH_EXPIRED
 *   2. 从 [CredentialVault] 取出加密保存的凭据
 *   3. 静默重新登录
 *   4. 用新 token **重放本次请求一次**
 *   5. 重登失败才把错误抛给 UI
 *
 * 关键是「只重放一次」——避免在密码已失效时无限循环打服务端。
 * 多个请求同时过期时用 [renewMutex] 串行化，只重登一次。
 */
internal class XiqueerRepository(context: Context) {

    private val appContext = context.applicationContext
    private val schoolRepo = SchoolRepository(appContext)
    private val session = SessionHolderImpl(appContext)
    private val api = XiqueerApiImpl(GatewayClient(), session)
    private val cache = CacheStore(appContext)
    private val vault = CredentialVault(appContext)

    /** 防止并发重登 */
    private val renewMutex = Mutex()

    /** 最近一次续期失败原因，供 UI 提示 */
    @Volatile
    var lastRenewError: String? = null
        private set

    // ---------- 账号 ----------

    fun isLoggedIn(): Boolean = session.isLoggedIn()

    fun currentUserId(): String = session.userId()

    fun logout() {
        session.logout()
        // 主动退出时清掉自动续期凭据，否则下次打开会被"自动登回去"
        vault.clear()
    }

    fun autoRenewEnabled(): Boolean = vault.autoRenewEnabled()

    fun setAutoRenewEnabled(enabled: Boolean) = vault.setAutoRenewEnabled(enabled)

    fun canAutoRenew(): Boolean = vault.hasCredential()

    // ---------- 学校 ----------

    fun bundledSchools(): List<School> = schoolRepo.bundled()

    fun searchSchools(keyword: String): List<School> = schoolRepo.search(keyword)

    // ---------- 登录 ----------

    suspend fun login(
        school: School,
        loginId: String,
        password: CharArray
    ): ApiResult<String> {
        val plainPwd = String(password)
        val r = api.login(
            schoolId = school.id,
            loginId = loginId,
            password = password,
            deviceModel = android.os.Build.MODEL ?: "Android",
            osVersion = android.os.Build.VERSION.RELEASE ?: "11"
        )
        // 用完立刻清零
        password.fill('\u0000')
        return when (r) {
            is ApiResult.Error -> r
            is ApiResult.Success -> {
                // 登录成功才保存凭据，供后续自动续期
                vault.save(
                    schoolId = school.id,
                    loginId = loginId,
                    password = plainPwd,
                    serviceUrl = r.data.serviceUrl
                )
                lastRenewError = null
                ApiResult.Success(r.data.userId)
            }
        }
    }

    /**
     * 静默续期。
     *
     * @return true 表示续期成功，后续请求可以重放
     */
    private suspend fun renewSession(): Boolean = renewMutex.withLock {
        val cred = vault.load()
        if (cred == null) {
            lastRenewError = "会话已过期，且未保存自动续期凭据，请重新登录"
            return@withLock false
        }
        // 已经有人续期过了：token 变了就直接算成功，不必重复登录
        val currentToken = session.token()
        if (currentToken.isNotBlank() && currentToken != lastFailedToken) {
            return@withLock true
        }

        val pwd = cred.password.toCharArray()
        val r = api.login(
            schoolId = cred.schoolId,
            loginId = cred.loginId,
            password = pwd,
            deviceModel = android.os.Build.MODEL ?: "Android",
            osVersion = android.os.Build.VERSION.RELEASE ?: "11"
        )
        pwd.fill('\u0000')

        when (r) {
            is ApiResult.Success -> {
                lastRenewError = null
                lastFailedToken = ""
                true
            }
            is ApiResult.Error -> {
                lastRenewError = "自动续期失败：${r.message}"
                lastFailedToken = currentToken
                false
            }
        }
    }

    @Volatile
    private var lastFailedToken: String = ""

    /**
     * 带自动续期的调用包装。
     *
     * 只在收到 AUTH_EXPIRED 时尝试续期，且只重放一次。
     */
    private suspend fun <T> withAutoRenew(block: suspend () -> ApiResult<T>): ApiResult<T> {
        val first = block()
        if (first !is ApiResult.Error || first.code != ApiError.AUTH_EXPIRED) {
            return first
        }
        if (!renewSession()) {
            return ApiResult.Error(
                ApiError.AUTH_EXPIRED,
                lastRenewError ?: "登录已过期，请重新登录"
            )
        }
        // 续期成功，重放一次
        val second = block()
        if (second is ApiResult.Error && second.code == ApiError.AUTH_EXPIRED) {
            // 重登后仍被拒，说明不是会话问题（可能是账号被锁/服务端异常）
            return ApiResult.Error(
                ApiError.AUTH_EXPIRED,
                "会话异常，请重新登录"
            )
        }
        return second
    }

    // ---------- 个人信息 ----------

    fun profile(): ApiResult<StudentProfile> = api.getProfile()

    // ---------- 学期 ----------

    suspend fun semesters(): ApiResult<List<Semester>> {
        val r = api.getSemesters()
        return when (r) {
            is ApiResult.Success -> {
                if (r.data.isEmpty()) ApiResult.Success(listOf(fallbackSemester()))
                else ApiResult.Success(r.data)
            }
            is ApiResult.Error -> ApiResult.Success(listOf(fallbackSemester()))
        }
    }

    /**
     * 当前学期 id。
     *
     * 优先用服务端标记的 `dqxq=1`；服务端未标记时取列表第一项；
     * 完全拿不到时按日期推断。
     *
     * 注意：青果系的 `dqxq` 在部分学校恒为空，不能只依赖它。
     */
    suspend fun currentSemesterId(): String {
        val r = withAutoRenew { api.getSemesters() }
        if (r is ApiResult.Success) {
            val list = r.data
            list.firstOrNull { it.isCurrent }?.let { return it.id }
            list.firstOrNull()?.let { return it.id }
        }
        return fallbackSemester().id
    }

    /** 按日期推断学年学期：9月-次年1月为第 1 学期，2-8月为第 2 学期 */
    fun fallbackSemester(): Semester {
        val cal = java.util.Calendar.getInstance()
        val year = cal.get(java.util.Calendar.YEAR)
        val month = cal.get(java.util.Calendar.MONTH) + 1
        val id = if (month >= 9) "${year}0"
        else if (month == 1) "${year - 1}0"
        else "${year - 1}1"
        val academic = id.substring(0, 4).toIntOrNull() ?: year
        val term = if (id.endsWith("0")) 1 else 2
        return Semester(
            id = id,
            name = "$academic-${academic + 1}学年第${if (term == 1) "一" else "二"}学期",
            academicYear = "$academic",
            termIndex = term,
            isCurrent = true
        )
    }

    // ---------- 课表 ----------

    /**
     * 取某一周课表。
     *
     * ⚠️ 只有本次请求的周**正好是当前周**时，才更新宿主的「今日课程数」。
     *
     * 之前无条件更新，导致用户在课表页翻到无课的历史周（例如已结束的周次
     * 周二的课数为 0）时，宿主卡片会显示「今天没有课」—— 那是错的。
     *
     * 判断方式：`week` 传 0（自动探测）时一定是当前周；
     * 传具体周次时，与 API 返回的实际周次比对。
     */
    suspend fun timetable(semesterId: String, week: Int = 0): ApiResult<List<Course>> {
        val r = withAutoRenew { api.getTimetable(semesterId, week) }
        if (r is ApiResult.Success) {
            // 是否为当前周：week=0 说明是自动探测出来的，一定对得上
            val actualWeek = api.lastTimetableMeta?.currentWeek
            val isCurrentWeek = week == 0 || actualWeek == null || actualWeek == week

            if (isCurrentWeek) {
                val today = java.util.Calendar.getInstance()
                    .get(java.util.Calendar.DAY_OF_WEEK)
                val weekday = if (today == java.util.Calendar.SUNDAY) 7 else today - 1
                cache.setTodayCourseCount(r.data.count { it.weekday == weekday })
                cache.markSynced()
            }
            // 顺带刷新作息时间，供课表显示真实时刻。
            // 失败不影响课表本身，所以不阻塞、不报错。
            refreshSectionTimes()
        }
        return r
    }

    /**
     * 拉取作息时间并缓存。
     *
     * 只在缓存为空或无网络时才真正请求，避免每次开课表都多打一次接口。
     */
    private suspend fun refreshSectionTimes() {
        if (cache.sectionTimes().isNotEmpty()) return
        val r = sectionSchedule()
        if (r is ApiResult.Success) {
            val map = HashMap<Int, Pair<String, String>>()
            for (s in r.data) {
                val n = s.code.toIntOrNull() ?: continue
                val st = s.start?.takeIf { it.isNotBlank() } ?: continue
                val en = s.end?.takeIf { it.isNotBlank() } ?: continue
                map[n] = st to en
            }
            cache.setSectionTimes(map)
        }
    }

    /** 课表用的节次时刻表（可能为空，此时课表只显示节次） */
    fun sectionTimes(): Map<Int, Pair<String, String>> = cache.sectionTimes()

    /** 最近一次课表的周次信息（当前周 / 总周数），服务端未给则为 null */
    fun timetableMeta(): XiqueerApiImpl.TimetableMeta? = api.lastTimetableMeta

    // ---------- 签到 ----------

    /**
     * 查某门课的签到状态（只读）。
     *
     * `course.sectionText` 必须是区间串（`"3-4"`）。为空说明课表解析时
     * 没拿到 `jcxx`，此时直接返回错误而不是发一个必然落空的请求 ——
     * 传单节数字会让服务端一直回「老师未发起」，排查起来像功能坏了。
     */
    suspend fun checkinState(course: Course): ApiResult<CheckinState> {
        val classId = course.classId
        val section = course.sectionText
        if (classId.isNullOrBlank() || section.isNullOrBlank()) {
            return ApiResult.Error(
                ApiError.PARSE_ERROR,
                "这门课缺少签到所需的班级或节次信息",
            )
        }
        val courseId = course.courseId
        if (courseId.isNullOrBlank()) {
            return ApiResult.Error(ApiError.PARSE_ERROR, "这门课缺少课程代码")
        }
        return withAutoRenew {
            api.getCheckinState(course.semesterId, courseId, classId, section)
        }
    }

    /**
     * 提交签到。
     *
     * ⚠️ 返回的 [CheckinSubmitResult] **只代表服务端受理**，不代表落库。
     * 调用方必须再调 [verifyCheckin] 确认。
     *
     * 这里额外拦一道：`state.canSubmit` 为假时直接拒绝，
     * 避免对「未发起 / 已结束」的课发出无意义请求（服务端会记账）。
     */
    suspend fun submitCheckin(
        course: Course,
        state: CheckinState,
        today: String,
    ): ApiResult<CheckinSubmitResult> {
        if (!state.canSubmit) {
            return ApiResult.Error(
                ApiError.PARSE_ERROR,
                "当前不可签到：${state.label}",
            )
        }
        val classId = course.classId
        val section = course.sectionText
        val courseId = course.courseId
        if (classId.isNullOrBlank() || section.isNullOrBlank() ||
            courseId.isNullOrBlank()
        ) {
            return ApiResult.Error(ApiError.PARSE_ERROR, "缺少签到所需参数")
        }
        return withAutoRenew {
            api.submitCheckin(
                semesterId = course.semesterId,
                courseId = courseId,
                classId = classId,
                section = section,
                date = today,
                method = state.qdfs.ifBlank { "1" },
                gesture = state.gesture,
                // 定位签到的坐标与距离。
                // 目前不发坐标：服务端是否复核距离未经验证（见交付说明），
                // 在拿到真实样本前不构造假的定位数据。
                point = "",
                meters = "",
            )
        }
    }

    /**
     * 回查考勤，确认是否真的落库。
     *
     * 三层判定的第 ②③ 层：按「日期 + 节次交集」命中记录，
     * 且 `qdztdm == "00"` 才算签上。
     *
     * 落库有延迟（观察到几十秒量级），所以带重试；
     * 查不到记「未核实」而不是失败。
     */
    suspend fun verifyCheckin(
        course: Course,
        tries: Int = 3,
        gapMillis: Long = 3000,
    ): CheckinVerify {
        val classId = course.classId ?: return CheckinVerify.unsure("缺少班级信息")
        val section = course.sectionText ?: return CheckinVerify.unsure("缺少节次信息")
        val today = todayString()

        var lastDetail = ""
        repeat(tries) { i ->
            val r = withAutoRenew { api.getAttendance(course.semesterId, classId) }
            if (r is ApiResult.Success) {
                val hit = r.data.firstOrNull { row ->
                    row.date == today && sectionsOverlap(row.section, section)
                }
                if (hit != null) {
                    return CheckinVerify(
                        verified = hit.isNormal,
                        code = hit.code,
                        label = hit.label,
                        detail = if (hit.isNormal) "考勤已落库" else "考勤记录为「${hit.label}」",
                        tried = i + 1,
                    )
                }
                lastDetail = "该节次仍无考勤记录（落库可能有延迟）"
            } else {
                lastDetail = "回查失败：${(r as ApiResult.Error).message}"
            }
            if (i < tries - 1) {
                kotlinx.coroutines.delay(gapMillis * (i + 1))
            }
        }
        return CheckinVerify.unsure(lastDetail, tried = tries)
    }

    /** 今天的日期，`yyyy-MM-dd` */
    fun todayString(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date())

    /**
     * 两个节次串是否有交集。
     *
     * 委托给 [SectionMatch]，这样测试能直接验证真实实现，
     * 而不是在测试里复制一份逻辑。
     */
    private fun sectionsOverlap(a: String, b: String): Boolean =
        SectionMatch.overlap(a, b)

    // ---------- 考试 ----------

    suspend fun exams(semesterId: String): ApiResult<List<Exam>> {
        val r = withAutoRenew { api.getExams(semesterId) }
        if (r is ApiResult.Success) {
            cache.setUpcomingExamCount(
                r.data.count {
                    it.status == com.water.widget.plugin.xiqueer.model.ExamStatus.UPCOMING
                }
            )
            cache.markSynced()
        }
        return r
    }

    // ---------- 成绩 ----------

    suspend fun grades(semesterId: String): ApiResult<List<Grade>> {
        val r = withAutoRenew { api.getGrades(semesterId) }
        if (r is ApiResult.Success && r.data.isNotEmpty()) {
            val summary = com.water.widget.plugin.xiqueer.model.GradeSummary
                .of(semesterId, r.data)
            val text = buildString {
                append("${r.data.size} 门")
                summary.weightedAverage?.let { append(" · 均分 %.1f".format(it)) }
                summary.weightedGradePoint?.let { append(" · 绩点 %.2f".format(it)) }
            }
            cache.setGradeSummaryText(text)
            cache.markSynced()
        }
        return r
    }

    // ---------- 消息 ----------

    suspend fun messages(): ApiResult<List<com.water.widget.plugin.xiqueer.model.Notice>> =
        withAutoRenew { api.getMessages() }

    // ---------- H5 功能（jwApi.jsp）----------
    //
    // 这些端点用另一套签名：明文 user=<userid>&usertype=<type>，
    // key 是学校代码而非固定常量。见 EnvelopeEncoder.buildJwSign。

    private val jwApi = com.water.widget.plugin.xiqueer.api.JwApiClient(GatewayClient())

    private fun jwSign(): String {
        val uid = session.userId()
        val xxdm = uid.substringBefore('_', "")
        if (uid.isBlank() || xxdm.isBlank()) return ""
        return com.water.widget.plugin.xiqueer.api.EnvelopeEncoder
            .buildJwSign(uid, session.userType(), xxdm)
    }

    private val serviceUrlOr: String get() = session.serviceUrl() ?: DEFAULT_SERVICE

    private suspend fun jwCall(
        type: String,
        step: String,
        extra: Map<String, String> = emptyMap()
    ): ApiResult<String> = jwApi.call(
        serviceUrl = serviceUrlOr,
        sign = jwSign(),
        type = type,
        step = step,
        extra = extra,
        user = session.userId()
    )

    /** 校历 */
    suspend fun calendar(semesterId: String): ApiResult<com.water.widget.plugin.xiqueer.model.SchoolCalendar> =
        when (val r = jwCall("xlcx", "detail", mapOf("xnxq" to semesterId))) {
            is ApiResult.Error -> r
            is ApiResult.Success ->
                com.water.widget.plugin.xiqueer.api.JwParsers.calendar(r.data)
        }

    /** 作息时间 */
    suspend fun sectionSchedule(): ApiResult<List<com.water.widget.plugin.xiqueer.model.SectionSchedule>> =
        when (val r = jwCall("zxsj", "detail")) {
            is ApiResult.Error -> r
            is ApiResult.Success ->
                com.water.widget.plugin.xiqueer.api.JwParsers.sectionTimes(r.data)
        }

    /** 空闲教室 */
    suspend fun freeClassrooms(): ApiResult<List<com.water.widget.plugin.xiqueer.model.FreeClassroom>> =
        when (val r = jwCall("kxjs", "detail")) {
            is ApiResult.Error -> r
            is ApiResult.Success ->
                com.water.widget.plugin.xiqueer.api.JwParsers.freeClassrooms(r.data)
        }

    /** 等级考试成绩 */
    suspend fun levelExamScores(): ApiResult<List<com.water.widget.plugin.xiqueer.model.LevelExamScore>> =
        when (val r = jwCall("djkscj", "detail")) {
            is ApiResult.Error -> r
            is ApiResult.Success ->
                com.water.widget.plugin.xiqueer.api.JwParsers.levelExamScores(r.data)
        }

    /**
     * 培养方案（理论课程 + 实践环节，按学期分组）。
     *
     * 培养方案可能包含多个学期与课程，
     * 只在打开页面时拉一次，不做缓存 —— 一个学期才变一次的数据，
     * 缓存换来的复杂度不值得。
     */
    suspend fun trainingPlan(): ApiResult<com.water.widget.plugin.xiqueer.model.TrainingPlan> =
        when (val r = jwCall("pyfa", "list")) {
            is ApiResult.Error -> r
            is ApiResult.Success ->
                com.water.widget.plugin.xiqueer.api.JwParsers.trainingPlan(r.data)
        }

    // ---------- 状态 ----------

    /**
     * 各接口完成度，供设置页如实展示。
     *
     * 这份清单必须与实现同步：曾经只列了 7 项，而插件实际已实现 12 项，
     * 导致设置页里校历、作息、空闲教室、等级考试、签到**根本不显示**。
     */
    fun apiStatus(): Map<String, ApiStatus> = mapOf(
        "学校列表" to ApiStatus.VERIFIED,
        "登录" to ApiStatus.VERIFIED,
        "学期列表" to ApiStatus.VERIFIED,
        "课表" to ApiStatus.VERIFIED,
        "考试安排" to ApiStatus.VERIFIED,
        "学业成绩" to ApiStatus.VERIFIED,
        "消息列表" to ApiStatus.VERIFIED,
        "校历" to ApiStatus.VERIFIED,
        "作息时间" to ApiStatus.VERIFIED,
        "空闲教室" to ApiStatus.VERIFIED,
        "等级考试成绩" to ApiStatus.VERIFIED,
        "培养方案" to ApiStatus.VERIFIED,
        // 签到：接口结构与状态判定都已用真实账号验证，但**提交与落库
        // 没有活的端到端样本**（验证当天全部「未发起」），所以不标 VERIFIED
        "上课签到" to ApiStatus.IMPLEMENTED
    )

    fun lastSyncedAt(): Long = cache.lastSyncedAt()

    companion object {
        /** 登录响应未下发 serviceurl 时用的默认网关 */
        const val DEFAULT_SERVICE = "https://api.xiqueer.com/manager/"

        @Volatile
        private var instance: XiqueerRepository? = null

        fun get(context: Context): XiqueerRepository =
            instance ?: synchronized(this) {
                instance ?: XiqueerRepository(context).also { instance = it }
            }
    }
}
