/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * 周课表主界面：网格、周切换、学期切换、课程详情。
 */
package com.hbeu.timetable.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.hbeu.timetable.data.Course
import com.hbeu.timetable.data.Profile
import com.hbeu.timetable.data.ProfileStore
import com.hbeu.timetable.data.Semester
import com.hbeu.timetable.data.Sessions
import com.hbeu.timetable.data.Prefs
import com.hbeu.timetable.data.Settings
import com.hbeu.timetable.data.Timetable
import com.hbeu.timetable.data.TimetableStore
import com.hbeu.timetable.data.WeekUtil
import com.hbeu.timetable.sync.Weather
import com.hbeu.timetable.sync.WeatherNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

// —— 设计色板：纸张 + 墨色，课程用低饱和的“标签色” ——
private val Paper = Color(0xFFFAFAF6)   // 纸底
private val Rule = Color(0xFFE9E9E3)    // 网格线
private val Navy = Color(0xFF173A5E)    // 结构色：校名 / 周次 / 胶囊
private val Verm = Color(0xFFC8443C)    // 唯一的强调色：今天、现在这条线

private val PALETTE = listOf(
    Color(0xFF5C97D2), Color(0xFF3FA47A), Color(0xFFD69A38), Color(0xFF9675CD),
    Color(0xFFD3704F), Color(0xFF3E9BAE), Color(0xFFCE7396), Color(0xFF828DA6)
)

fun colorFor(name: String): Color {
    val h = name.hashCode()
    val idx = ((h % PALETTE.size) + PALETTE.size) % PALETTE.size
    return PALETTE[idx]
}

/** 课程色混一点墨，做格内标题色：纸底上够深，又保留课程的颜色身份 */
private fun deep(hue: Color): Color {
    val t = 0.42f
    return Color(
        red = hue.red * (1 - t) + Ink.red * t,
        green = hue.green * (1 - t) + Ink.green * t,
        blue = hue.blue * (1 - t) + Ink.blue * t
    )
}

/** 锁定字号：不跟系统字体放大缩小走，否则表头两行文字会被挤掉一半 */
@Composable
private fun fixedSp(dp: Dp): TextUnit = with(LocalDensity.current) { dp.toSp() }

/** 今天是 App 里的第几天：1=周一 … 7=周日 */
private fun todayAppDay(): Int {
    val d = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK)
    return if (d == java.util.Calendar.SUNDAY) 7 else d - 1
}

/** 现在落在第几节（0 基）、节内进度 0..1；课间/夜里返回 null */
private fun currentSlot(): Pair<Int, Float>? {
    val c = java.util.Calendar.getInstance()
    val now = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
    PERIOD_TIMES.forEachIndexed { i, t ->
        val p = t.split(":")
        val start = (p[0].toIntOrNull() ?: 0) * 60 + (p[1].toIntOrNull() ?: 0)
        if (now >= start && now < start + LESSON_MINUTES) {
            return i to (now - start).toFloat() / LESSON_MINUTES
        }
    }
    return null
}

val DAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val COLUMN_DAYS = listOf(7, 1, 2, 3, 4, 5, 6)   // 周日打头，和学校一致
private const val PERIODS = 11

/** 每小节的开始时间：一小节 45 分钟，中间歇 10 分钟；上午 8:00、下午 14:00、晚上 19:00 开始 */
private val PERIOD_TIMES = listOf(
    "08:00", "08:55", "10:10", "11:05", "14:00", "14:55",
    "16:10", "17:05", "19:00", "19:55", "20:50"
)
private const val LESSON_MINUTES = 45

/** 每小节的开始分钟数，和 PERIOD_TIMES 一一对应 */
private val PERIOD_STARTS: IntArray = PERIOD_TIMES.map { t ->
    val p = t.split(":")
    (p.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
}.toIntArray()

/**
 * 现在那条红线在网格里的位置，单位是「第几节」：0 贴顶，PERIODS 贴底。
 * 上课时按节内进度走；课间停在上下两节的分界线上；早于第一节贴顶、晚于最后一节贴底。
 * 这样全天任何时刻都有位置，不会一会儿有一会儿没有。
 */
private fun lineFraction(minute: Int): Float {
    if (PERIOD_STARTS.isEmpty()) return 0f
    if (minute < PERIOD_STARTS[0]) return 0f
    for (i in PERIOD_STARTS.indices) {
        val s = PERIOD_STARTS[i]
        if (minute < s + LESSON_MINUTES) {
            return i + (minute - s).toFloat() / LESSON_MINUTES
        }
        val next = PERIOD_STARTS.getOrNull(i + 1) ?: return PERIODS.toFloat()
        if (minute < next) return (i + 1).toFloat()
    }
    return PERIODS.toFloat()
}

/**
 * 第 start..end 节的真实起止时间：从第一节的开始时间，到最后一节结束（每节 45 分钟）。
 * 所以 1-2 节是 08:00–09:40，而不是 08:00–08:55；跨中午的 4-5 节也不会算错。
 */
fun lessonRange(start: Int, end: Int): Pair<String, String> {
    val from = PERIOD_TIMES.getOrNull(start - 1) ?: return "" to ""
    val last = PERIOD_TIMES.getOrNull(end - 1) ?: return from to ""
    return from to addMinutes(last, LESSON_MINUTES)
}

private fun addMinutes(hhmm: String, minutes: Int): String {
    val p = hhmm.split(":")
    if (p.size != 2) return hhmm
    val total = (p[0].toIntOrNull() ?: 0) * 60 + (p[1].toIntOrNull() ?: 0) + minutes
    return "%02d:%02d".format(total / 60 % 24, total % 60)
}

private val GridLine = Rule
private val BgGray = Paper

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimetableScreen(
    data: Timetable,
    semesters: List<TimetableStore.Entry>,
    onSwitch: (year: String, term: Int) -> Unit,
    onImportNew: () -> Unit,
    onReimport: () -> Unit,
    onAdvanced: () -> Unit = {},
    openSheetOnStart: Boolean = false,
    onSheetShown: () -> Unit = {}
) {
    val totalWeeks = maxOf(
        data.totalWeeks,
        data.courses.flatMap { it.weeks }.maxOrNull() ?: 1
    )
    val homeWeek = remember {
        WeekUtil.currentWeek(data.termStart, data.totalWeeks).coerceIn(1, totalWeeks)
    }
    var week by remember { mutableIntStateOf(homeWeek) }
    var selected by remember { mutableStateOf<Course?>(null) }
    val pagerState = rememberPagerState(initialPage = week - 1) { totalWeeks }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var profile by remember { mutableStateOf(ProfileStore.load(ctx)) }
    var editingProfile by remember { mutableStateOf(false) }
    var showSemesterSheet by remember { mutableStateOf(openSheetOnStart) }

    // 天气：进页面时拉一次（缓存 30 分钟内不重复请求），点天气那行可以手动刷新
    var weather by remember { mutableStateOf(Weather.display(ctx)) }
    var weatherBusy by remember { mutableStateOf(false) }
    suspend fun pullWeather(force: Boolean) {
        if (!force && Weather.fresh(ctx)) {
            weather = Weather.display(ctx)
            return
        }
        weatherBusy = true
        withContext(Dispatchers.IO) { Weather.refresh(ctx) }
        weather = Weather.display(ctx)
        weatherBusy = false
    }
    LaunchedEffect(Unit) { pullWeather(force = false) }

    // 高级选项改完回来时重新读一遍开关（不用 remember，免得读到旧的）
    val prefs = Settings.load(ctx)

    // 每分钟心跳一次，周条里的「静音到 / N 分钟后上课」才会自己走
    var clockTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            clockTick++
        }
    }
    val statusText = statusLine(prefs, data, homeWeek, clockTick)

    // 下课后有雨雪就提醒一句，小字跟在天气后面
    val weatherHint = run {
        val w = weather ?: return@run ""
        val day = Sessions.ofDay(data, Sessions.todayDay(), homeWeek)
        val nowHour = Sessions.nowMinute() / 60
        val afterClass = (day.maxOfOrNull { it.endMinute } ?: 0) / 60
        Weather.hint(w, maxOf(nowHour, if (afterClass > 0) afterClass else nowHour))
    }

    // 天气后面那行滚动小字：风险 → 天气 → 今天有没有课
    val todayCourses = runCatching {
        Sessions.ofDay(data, Sessions.todayDay(), homeWeek)
    }.getOrDefault(emptyList())
    val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
    val weekendNow = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
    val slotNow = Phrases.slotOf(Sessions.nowMinute())
    val majorPhrases = remember(profile.dept, profile.major) {
        MajorPhrases.ofMajor(profile.major) + MajorPhrases.ofCollege(profile.dept)
    }
    val phasePhrases = remember(homeWeek, totalWeeks) {
        MajorPhrases.ofPhase(homeWeek, totalWeeks)
    }
    val phrases = remember(
        weather?.code, weather?.temp, weatherHint, weekendNow,
        todayCourses.isNotEmpty(), slotNow, majorPhrases, phasePhrases, profile.name
    ) {
        Phrases.pool(
            kind = weather?.let { Weather.kind(it.code) } ?: Weather.Kind.NONE,
            temp = weather?.temp,
            hasClass = todayCourses.isNotEmpty(),
            weekend = weekendNow,
            hint = weatherHint,
            slot = slotNow,
            seed = Calendar.getInstance().get(Calendar.DAY_OF_YEAR),
            name = profile.name,
            majorLines = MajorPhrases.ofMajor(profile.major),
            collegeLines = MajorPhrases.ofCollege(profile.dept),
            phaseLines = phasePhrases
        )
    }

    LaunchedEffect(Unit) {
        if (openSheetOnStart) onSheetShown()
    }

    // 跟手滑动 → currentPage 变化 → 顶部周次条同步
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { p ->
            val w = p + 1
            if (w != week) week = w
        }
    }

    fun go(target: Int) {
        val t = target.coerceIn(1, totalWeeks)
        if (t == week) return
        week = t
        scope.launch { pagerState.animateScrollToPage(t - 1) }
    }

    Column(Modifier.fillMaxSize().background(BgGray)) {
        // 导航栏：左边校名，右边学期胶囊
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 10.dp)
                .heightIn(min = 46.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "湖北工程学院",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                letterSpacing = 0.2.sp,
                maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showSemesterSheet = true }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    Semester.shortLabel(data.year, data.term),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Tint,
                    maxLines = 1
                )
                Spacer(Modifier.width(5.dp))
                Caret(color = Tint.copy(alpha = 0.7f))
            }
        }

        // 身份行：姓名 · 院系 · 专业，点一下就能改
        val idLine = listOf(profile.name, profile.dept, profile.major)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("  ·  ")
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { editingProfile = true }
                .padding(start = 20.dp, end = 18.dp, top = 1.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                idLine.ifBlank { "点这里填姓名 · 院系 · 专业" },
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = if (idLine.isBlank()) Ink3 else Ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(6.dp))
            Chevron(color = Ink3.copy(alpha = 0.7f))
        }

        // 高级选项：静音、提醒、天气，放在名字下面
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onAdvanced)
                .heightIn(min = 28.dp)
                .padding(start = 20.dp, end = 18.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "高级选项",
                fontSize = 11.5.sp,
                color = Ink3,
                letterSpacing = 0.2.sp,
                maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            Chevron(color = Ink3.copy(alpha = 0.55f))
        }

        WeekBar(
            week = week,
            range = WeekUtil.weekRange(data.termStart, week),
            onPrev = { go(week - 1) },
            onNext = { go(week + 1) },
            totalWeeks = totalWeeks,
            weather = weather,
            busy = weatherBusy,
            showTemp = prefs.showTemp,
            showWeather = prefs.showWeather,
            onWeatherClick = { scope.launch { pullWeather(force = true) } },
            status = statusText,
            phrases = phrases
        )

        HorizontalDivider(thickness = 1.dp, color = Rule)

        WeekPager(
            data = data,
            pagerState = pagerState,
            nowWeek = homeWeek,
            modifier = Modifier.fillMaxWidth().weight(1f),
            onSelect = { selected = it }
        )
    }

    selected?.let { c ->
        CourseDialog(c) { selected = null }
    }

    if (editingProfile) {
        ProfileDialog(
            initial = profile,
            studentId = remember { ProfileStore.studentId(ctx) },
            onDismiss = { editingProfile = false },
            onSave = { p ->
                ProfileStore.saveManual(ctx, p)
                profile = p
                editingProfile = false
            }
        )
    }

    if (showSemesterSheet) {
        SemesterSheet(
            semesters = semesters,
            currentYear = data.year,
            currentTerm = data.term,
            onSwitch = { y, q ->
                showSemesterSheet = false
                onSwitch(y, q)
            },
            onImportNew = {
                showSemesterSheet = false
                onImportNew()
            },
            onReimport = {
                showSemesterSheet = false
                onReimport()
            },
            onDismiss = { showSemesterSheet = false }
        )
    }
}

/** 顶栏那行小字点开后的设置页：姓名 / 学号 / 院系 / 专业，只存本地。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileDialog(
    initial: Profile,
    studentId: String,
    onDismiss: () -> Unit,
    onSave: (Profile) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var dept by remember { mutableStateOf(initial.dept) }
    var major by remember { mutableStateOf(initial.major) }
    var picking by remember { mutableStateOf<PickerEntry?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Bg,
        shape = RoundedCornerShape(16.dp),
        dragHandle = { SheetGrabber() }
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp)) {
            SheetHeader(
                title = "个人信息",
                subtitle = "教务能读到的会自动填，读不到的在这里补",
                action = {
                    ToolbarTextButton("完成") {
                        onSave(Profile(name.trim(), dept, major))
                    }
                }
            )

            SectionLabel("基本信息")
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                ProfileNameRow(name) { name = it }
                GroupDivider(indent = 16.dp)
                ProfileValueRow(
                    label = "学号",
                    value = studentId,
                    placeholder = "登录后自动读取"
                )
            }

            SectionLabel("院系与专业")
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                ProfilePickerRow("院系", dept, "未选择") { picking = PickerEntry.COLLEGE }
                GroupDivider(indent = 16.dp)
                ProfilePickerRow(
                    label = "专业",
                    value = major,
                    placeholder = if (dept.isBlank()) "先选院系" else "未选择",
                    enabled = dept.isNotBlank()
                ) { picking = PickerEntry.MAJOR }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                "这些信息只保存在这台手机上，不会上传；没填也不影响课表同步。",
                style = TCap,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
    }

    if (picking != null) {
        val entry = picking!!
        CollegePickerDialog(
            entry = entry,
            initialCollege = dept,
            initialMajor = major,
            onDismiss = { picking = null },
            onPick = { c, m ->
                dept = c
                major = m
                picking = null
            }
        )
    }
}

/** 可以改的一行：左边标签，右边就地输入的姓名 */
@Composable
private fun ProfileNameRow(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("姓名", fontSize = 15.sp, color = Ink, modifier = Modifier.width(72.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    "未填写",
                    fontSize = 15.sp,
                    color = Ink3,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            BasicTextField(
                value = value,
                onValueChange = { onChange(it.take(12)) },
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = Ink, textAlign = TextAlign.End),
                cursorBrush = SolidColor(Tint),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** 只能看的一行：学号 */
@Composable
private fun ProfileValueRow(label: String, value: String, placeholder: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 15.sp, color = Ink, modifier = Modifier.width(72.dp))
        Text(
            value.ifBlank { placeholder },
            fontSize = 15.sp,
            color = if (value.isBlank()) Ink3 else Ink2,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 只能挑的一行：左标签、右侧值和箭头 */
@Composable
private fun ProfilePickerRow(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 15.sp, color = Ink, modifier = Modifier.width(72.dp))
        Text(
            value.ifBlank { placeholder },
            fontSize = 15.sp,
            color = if (value.isBlank()) Ink3 else Ink2,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Chevron(color = if (enabled) Ink3 else Ink3.copy(alpha = 0.35f))
    }
}

/** 表单里只能挑的字段：左标签、右侧值和箭头 */
@Composable
private fun PickerRow(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 15.sp, color = Ink, modifier = Modifier.width(64.dp))
        Text(
            value.ifBlank { placeholder },
            fontSize = 15.sp,
            color = if (value.isBlank()) Ink3 else Ink,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Chevron(color = if (enabled) Ink3 else Ink3.copy(alpha = 0.35f))
    }
}

/** 周条下面那行状态：静音到几点 / 还有几分钟上课 / 今天已暂停 */
private fun statusLine(prefs: Prefs, data: Timetable, week: Int, tick: Int): String {
    if (!prefs.silent && !prefs.remind) return ""
    if (prefs.pausedDay == Sessions.todayKey()) return "今天已暂停"
    val list = Sessions.ofDay(data, Sessions.todayDay(), week)
    if (list.isEmpty()) return ""
    val now = Sessions.nowMinute() + (tick % 1)   // tick 只用来每小时/分钟触发重算
    val active = list.firstOrNull { now >= it.startMinute && now < it.endMinute }
    val next = list.firstOrNull { it.startMinute > now }
    return when {
        active != null && prefs.silent -> "静音到 ${Sessions.hhmm(active.endMinute)}"
        next != null && prefs.remind -> "${next.startMinute - now} 分钟后 ${next.title}"
        next != null -> "下一场 ${Sessions.hhmm(next.startMinute)}"
        else -> ""
    }
}

/** 周条天气后面那行小字：每 4.5 秒上下翻一句，旧句往上淡出、新句从下面翻进来。
 *  每一轮都重新洗牌，天气、健康、专业课的话混着出，不按固定顺序排队。 */
@Composable
private fun RollingLine(phrases: List<Phrase>, modifier: Modifier = Modifier) {
    var round by remember(phrases) { mutableIntStateOf(0) }
    var index by remember(phrases) { mutableIntStateOf(0) }
    // 警示句（雨雪提醒）永远打头，其余每轮重新洗一次
    val sessionSeed = remember(phrases) { Random.nextInt() }
    val order = remember(phrases, round) {
        val warns = phrases.filter { it.warn }
        val rest = phrases.filter { !it.warn }
            .shuffled(Random(sessionSeed + round * 31))
        warns + rest
    }
    LaunchedEffect(phrases, round) {
        if (order.size < 2) return@LaunchedEffect
        while (true) {
            delay(4_500)
            if (index + 1 >= order.size) {
                round += 1
                index = 0
            } else {
                index += 1
            }
        }
    }
    val current = order.getOrNull(index) ?: order.firstOrNull() ?: Phrase("")
    AnimatedContent(
        targetState = current,
        transitionSpec = {
            (slideInVertically(
                animationSpec = tween(Motion.Medium, easing = Motion.smoothOut),
                initialOffsetY = { it }
            ) + fadeIn(tween(Motion.Quick))) togetherWith
                (slideOutVertically(
                    animationSpec = tween(Motion.Medium, easing = Motion.smoothOut),
                    targetOffsetY = { -it }
                ) + fadeOut(tween(Motion.Quick)))
        },
        label = "rollingPhrase",
        modifier = modifier
    ) { p ->
        Text(
            p.text,
            fontSize = fixedSp(9.dp),
            color = if (p.warn) Danger else Ink3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WeekBar(
    week: Int,
    range: Pair<String, String>,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    totalWeeks: Int,
    weather: WeatherNow?,
    busy: Boolean,
    showTemp: Boolean,
    showWeather: Boolean,
    onWeatherClick: () -> Unit,
    status: String,
    phrases: List<Phrase>
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(top = 2.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NavButton(right = false, onClick = onPrev)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "第",
                    fontSize = fixedSp(12.dp),
                    color = Ink2,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                // 翻周时数字上下滚：往后翻新数字从下面进来，往前翻从上面进来
                AnimatedContent(
                    targetState = week,
                    transitionSpec = {
                        val up = targetState > initialState
                        val enterShift: (Int) -> Int = if (up) { h -> h } else { h -> -h }
                        val exitShift: (Int) -> Int = if (up) { h -> -h } else { h -> h }
                        (slideInVertically(tween(Motion.Fast, easing = Motion.smoothOut), enterShift) +
                            fadeIn(tween(Motion.Fast))) togetherWith
                            (slideOutVertically(tween(Motion.Fast, easing = Motion.smoothOut), exitShift) +
                                fadeOut(tween(Motion.Quick)))
                    },
                    label = "weekNumber"
                ) { shown ->
                    Text(
                        "$shown",
                        fontSize = fixedSp(26.dp),
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        letterSpacing = (-0.8).sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                Text(
                    "周",
                    fontSize = fixedSp(12.dp),
                    color = Ink2,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            // 学校天气：在「第 N 周」下面、日期区间的上面，点一下手动刷新
            if (showTemp || showWeather) {
                Spacer(Modifier.height(1.dp))
                Row(
                    Modifier
                        .alpha(if (busy) 0.4f else 1f)
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(onClick = onWeatherClick)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("学校", fontSize = fixedSp(10.dp), color = Ink3, letterSpacing = 0.4.sp)
                    Spacer(Modifier.width(6.dp))
                    val w = weather
                    if (w == null) {
                        Text("--", fontSize = fixedSp(10.dp), color = Ink3)
                    } else {
                        if (showWeather) {
                            val kind = Weather.kind(w.code)
                            if (kind != Weather.Kind.NONE) {
                                WeatherGlyph(kind, Ink2, 12.dp)
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    Weather.text(w.code),
                                    fontSize = fixedSp(10.dp),
                                    color = Ink2,
                                    maxLines = 1
                                )
                                if (showTemp) Spacer(Modifier.width(6.dp))
                            }
                        }
                        if (showTemp) {
                            Text(
                                "${w.temp}°",
                                fontSize = fixedSp(10.dp),
                                fontWeight = FontWeight.Medium,
                                color = Ink2
                            )
                        }
                    }
                    if (phrases.isNotEmpty()) {
                        Spacer(Modifier.width(7.dp))
                        RollingLine(phrases, Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            AnimatedContent(
                targetState = range,
                transitionSpec = {
                    fadeIn(tween(Motion.Quick, easing = Motion.easeInOut)) togetherWith
                        fadeOut(tween(Motion.Quick, easing = Motion.easeInOut))
                },
                label = "weekRange"
            ) { r ->
                Text(
                    "${r.first} – ${r.second} · 共 $totalWeeks 周",
                    fontSize = fixedSp(11.dp),
                    color = Ink3,
                    letterSpacing = 0.3.sp,
                    maxLines = 1
                )
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    status,
                    fontSize = fixedSp(10.dp),
                    color = Tint,
                    maxLines = 1
                )
            }
        }
        NavButton(right = true, onClick = onNext)
    }
}

/** 44dp 的翻周按钮：系统蓝箭头，按下区域够大 */
@Composable
private fun NavButton(right: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(width = 9.dp, height = 15.dp)) {
            val w = size.width
            val h = size.height
            val start = if (right) Offset(w * 0.22f, h * 0.12f) else Offset(w * 0.78f, h * 0.12f)
            val mid = if (right) Offset(w * 0.80f, h * 0.5f) else Offset(w * 0.20f, h * 0.5f)
            val end = if (right) Offset(w * 0.22f, h * 0.88f) else Offset(w * 0.78f, h * 0.88f)
            drawLine(Tint, start, mid, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            drawLine(Tint, mid, end, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

/**
 * 一周一页的横向滑动：左侧节次列固定不动，右边 7 天跟手滑，松手按惯性吸附到整周。
 * 今天那一列铺一层极浅的墨色、日期标朱红；本周内再按当前时刻画一条朱红细线。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeekPager(
    data: Timetable,
    pagerState: PagerState,
    nowWeek: Int,
    modifier: Modifier,
    onSelect: (Course) -> Unit
) {
    var today by remember { mutableStateOf(todayAppDay()) }
    var now by remember { mutableStateOf(currentSlot()) }
    // 红线全天都有：用「当前分钟」算位置，课间/夜里也有落点
    var nowMinute by remember { mutableStateOf(Sessions.nowMinute()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            today = todayAppDay()
            now = currentSlot()
            nowMinute = Sessions.nowMinute()
        }
    }

    BoxWithConstraints(modifier.background(Paper)) {
        val timeW = 26.dp
        val headH = 42.dp
        val rowH = ((maxHeight - headH) / PERIODS).coerceAtLeast(28.dp)
        val colW = (maxWidth - timeW) / 7
        val todayIdx = COLUMN_DAYS.indexOf(today)

        Row(Modifier.fillMaxSize()) {
            // 节次列：和右边格子共用同一套 y 坐标，横线对齐
            Box(Modifier.width(timeW).fillMaxHeight()) {
                Canvas(Modifier.fillMaxSize()) {
                    for (i in 0..PERIODS) {
                        val y = headH.toPx() + i * rowH.toPx()
                        drawLine(Rule, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                    drawLine(
                        Rule,
                        Offset(size.width - 0.5f, 0f),
                        Offset(size.width - 0.5f, size.height),
                        strokeWidth = 1f
                    )
                }
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.height(headH))
                    val cur = now
                    for (p in 1..PERIODS) {
                        val onNow = cur != null && p - 1 == cur.first
                        Column(
                            Modifier.fillMaxWidth().height(rowH).padding(top = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "$p",
                                fontSize = 8.5.sp,
                                lineHeight = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (onNow) Verm else Ink2
                            )
                            if (p <= PERIOD_TIMES.size) {
                                Text(
                                    PERIOD_TIMES[p - 1],
                                    fontSize = 7.5.sp,
                                    lineHeight = 9.sp,
                                    color = if (onNow) Verm.copy(alpha = 0.75f)
                                    else Ink2.copy(alpha = 0.55f)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
                val w = page + 1
                val isNowWeek = w == nowWeek

                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(headH)) {
                        COLUMN_DAYS.forEach { day ->
                            val isToday = isNowWeek && day == today
                            Box(Modifier.width(colW).fillMaxHeight()) {
                                Column(
                                    Modifier.align(Alignment.Center),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        DAY_NAMES[day - 1].removePrefix("周"),
                                        fontSize = fixedSp(11.dp),
                                        lineHeight = fixedSp(13.dp),
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isToday) Verm else Ink
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        dayLabel(data.termStart, w, day),
                                        fontSize = fixedSp(10.dp),
                                        lineHeight = fixedSp(12.dp),
                                        color = if (isToday) Verm.copy(alpha = 0.9f)
                                        else Ink2
                                    )
                                }
                            }
                        }
                    }

                    Box(Modifier.fillMaxWidth().height(rowH * PERIODS)) {
                        Canvas(Modifier.fillMaxSize()) {
                            val cw = colW.toPx()
                            val rh = rowH.toPx()
                            if (isNowWeek && todayIdx >= 0) {
                                drawRect(
                                    color = Navy.copy(alpha = 0.035f),
                                    topLeft = Offset(todayIdx * cw, 0f),
                                    size = Size(cw, size.height)
                                )
                            }
                            for (i in 0..PERIODS) {
                                drawLine(Rule, Offset(0f, i * rh), Offset(size.width, i * rh), strokeWidth = 1f)
                            }
                            for (i in 0..7) {
                                drawLine(Rule, Offset(i * cw, 0f), Offset(i * cw, size.height), strokeWidth = 1f)
                            }
                        }
                        Row(Modifier.fillMaxSize()) {
                            COLUMN_DAYS.forEach { day ->
                                DayColumn(
                                    courses = data.coursesOn(day, w),
                                    colW = colW,
                                    rowH = rowH,
                                    onSelect = onSelect
                                )
                            }
                        }

                        // 现在那条红线：画在课程块上面，有课也看得见；全天都有，课间停在分界线上
                        Canvas(Modifier.fillMaxSize()) {
                            if (isNowWeek && todayIdx >= 0) {
                                val cw = colW.toPx()
                                val rh = rowH.toPx()
                                val y = (lineFraction(nowMinute) * rh)
                                    .coerceIn(0.75.dp.toPx(), rh * PERIODS - 0.75.dp.toPx())
                                val x0 = todayIdx * cw
                                val x1 = x0 + cw
                                // 先垫一层浅色，红线压在彩色课程块上也看得清
                                drawLine(
                                    color = Color.White.copy(alpha = 0.55f),
                                    start = Offset(x0, y),
                                    end = Offset(x1, y),
                                    strokeWidth = 3.dp.toPx()
                                )
                                drawLine(
                                    color = Verm,
                                    start = Offset(x0, y),
                                    end = Offset(x1, y),
                                    strokeWidth = 1.5.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = 3.4.dp.toPx(),
                                    center = Offset(x0 + 1.dp.toPx(), y)
                                )
                                drawCircle(
                                    color = Verm,
                                    radius = 2.dp.toPx(),
                                    center = Offset(x0 + 1.dp.toPx(), y)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayColumn(courses: List<Course>, colW: Dp, rowH: Dp, onSelect: (Course) -> Unit) {
    Box(Modifier.width(colW).fillMaxHeight()) {
        courses.forEach { c ->
            val top = rowH * (c.start - 1)
            val h = rowH * (c.end - c.start + 1)
            val hue = colorFor(c.name)
            Column(
                Modifier
                    .padding(horizontal = 1.5.dp, vertical = 2.dp)
                    .offset(y = top)
                    .fillMaxWidth()
                    .height(h - 4.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(lerp(hue, Color.White, 0.16f), lerp(hue, Color.Black, 0.06f))
                        )
                    )
                    .clickable { onSelect(c) }
                    .padding(start = 4.dp, end = 3.dp, top = 4.dp)
            ) {
                Text(
                    text = c.name,
                    color = Color.White,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(
                        shadow = Shadow(Color.Black.copy(alpha = 0.18f), Offset(0f, 1f), 2f)
                    ),
                    maxLines = if (h >= rowH * 1.9f) 4 else 3,
                    overflow = TextOverflow.Clip
                )
                if (c.room.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = shortRoom(c.room),
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 7.5.sp,
                        lineHeight = 9.sp,
                        style = TextStyle(
                            shadow = Shadow(Color.Black.copy(alpha = 0.15f), Offset(0f, 1f), 2f)
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

/** 格子里只放短教室名：「教1楼406(多媒体)」→「教1楼406」 */
private fun shortRoom(room: String): String {
    val s = room.replace(Regex("[(（][^)）]*[)）]"), "").trim()
    return s.ifEmpty { room }
}

private fun dayLabel(termStart: String, week: Int, day: Int): String {
    val start = WeekUtil.parse(termStart) ?: return ""
    val c = start.clone() as java.util.Calendar
    // 学期起始是第 1 周的周日：周日(7) 偏移 0 天，周一(1) 偏移 1 天
    c.add(java.util.Calendar.DAY_OF_MONTH, (week - 1) * 7 + (day % 7))
    val f = java.text.SimpleDateFormat("MM-dd", java.util.Locale.US)
    return f.format(c.time)
}

@Composable
private fun CourseDialog(c: Course, onDismiss: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val appear by animateFloatAsState(
        targetValue = if (shown) 1f else Motion.ScaleModal,
        animationSpec = tween(Motion.Fast, easing = Motion.smoothOut),
        label = "courseDialog"
    )
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .graphicsLayer {
                    scaleX = appear
                    scaleY = appear
                    alpha = ((appear - Motion.ScaleModal) / (1f - Motion.ScaleModal)).coerceIn(0f, 1f)
                }
                .clip(RoundedCornerShape(16.dp))
                .background(CardBg)
                .padding(20.dp)
        ) {
            Text(c.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = deep(colorFor(c.name)))
            Spacer(Modifier.height(12.dp))
            val r = lessonRange(c.start, c.end)
            InfoRow("时间", "${DAY_NAMES[c.day - 1]}  第 ${c.start}-${c.end} 节  ${r.first}–${r.second}")
            InfoRow("周次", describeWeeks(c))
            if (c.room.isNotBlank()) InfoRow("地点", c.room)
            if (c.teacher.isNotBlank()) InfoRow("教师", c.teacher)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ToolbarTextButton("关闭", onDismiss)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text(label, fontSize = 12.sp, color = Ink3, modifier = Modifier.width(40.dp))
        Text(value, fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f))
    }
}

private fun timeOf(period: Int): String =
    PERIOD_TIMES.getOrElse(period - 1) { "" }

private fun describeWeeks(c: Course): String {
    val w = c.weeks
    if (w.isEmpty()) return c.weekText.ifBlank { "未知" }
    val consecutive = w.zipWithNext().all { (a, b) -> b - a == 1 }
    val body = if (consecutive) "${w.first()}-${w.last()} 周" else w.joinToString("、")
    val extra = when {
        w.all { it % 2 == 1 } -> "（单周）"
        w.all { it % 2 == 0 } -> "（双周）"
        else -> ""
    }
    return "$body$extra  共 ${w.size} 周"
}

/** 点顶栏的学期胶囊弹出来的面板：换学期只读本地文件，不联网。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SemesterSheet(
    semesters: List<TimetableStore.Entry>,
    currentYear: String,
    currentTerm: Int,
    onSwitch: (year: String, term: Int) -> Unit,
    onImportNew: () -> Unit,
    onReimport: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fmt = remember { SimpleDateFormat("MM-dd", Locale.US) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Bg,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
        ) {
            SheetGrabber()
            SheetHeader(
                title = "学期",
                subtitle = "换学期只读本地，不用重新登录",
                action = { ToolbarTextButton("完成", onDismiss) }
            )
            Spacer(Modifier.height(10.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                if (semesters.isEmpty()) {
                    GroupCard {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp)
                        ) {
                            Text("还没有存过课表", style = TBody)
                            Spacer(Modifier.height(3.dp))
                            Text("导入一次之后，换学期就不用再登录了。", style = TFoot)
                        }
                    }
                } else {
                    GroupCard {
                        semesters.forEachIndexed { i, e ->
                            if (i > 0) GroupDivider()
                            SemesterRow(
                                year = e.year,
                                term = e.term,
                                count = e.count,
                                savedAt = fmt.format(Date(e.savedAt)),
                                current = e.year == currentYear && e.term == currentTerm,
                                onClick = { onSwitch(e.year, e.term) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                GroupCard {
                    ListRow(
                        title = "导入新学期",
                        subtitle = "要登录教务抓一次",
                        leading = { PlusGlyph() },
                        trailing = { Chevron() },
                        onClick = onImportNew
                    )
                    GroupDivider()
                    ListRow(
                        title = "重新导入当前学期",
                        subtitle = "课表变了或者抓失败时用",
                        leading = { RefreshGlyph() },
                        trailing = { Chevron() },
                        onClick = onReimport
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    "课表只存在这台手机上，卸载或清除数据就没了。",
                    style = TCap,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

/** 学期行：学年做标题、学期和条数做副标题，当前那条打勾并上色 */
@Composable
private fun SemesterRow(
    year: String,
    term: Int,
    count: Int,
    savedAt: String,
    current: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = !current, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (year.isBlank()) "未设置学期" else "$year 学年",
                fontSize = 15.sp,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                color = if (current) Tint else Ink,
                maxLines = 1
            )
            Spacer(Modifier.height(3.dp))
            Text(
                if (year.isBlank()) {
                    "$count 门课 · $savedAt 保存"
                } else {
                    "第 $term 学期 · $count 门课 · $savedAt 保存"
                },
                style = TFoot,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        if (current) Tick() else Chevron()
    }
}

@Composable
private fun PlusGlyph() {
    Canvas(Modifier.size(18.dp)) {
        val sw = 1.8.dp.toPx()
        drawLine(
            Tint,
            Offset(size.width * 0.5f, size.height * 0.2f),
            Offset(size.width * 0.5f, size.height * 0.8f),
            sw, StrokeCap.Round
        )
        drawLine(
            Tint,
            Offset(size.width * 0.2f, size.height * 0.5f),
            Offset(size.width * 0.8f, size.height * 0.5f),
            sw, StrokeCap.Round
        )
    }
}

@Composable
private fun RefreshGlyph() {
    Canvas(Modifier.size(18.dp)) {
        val sw = 1.7.dp.toPx()
        val d = size.minDimension
        drawArc(
            color = Ink2,
            startAngle = -50f,
            sweepAngle = 300f,
            useCenter = false,
            topLeft = Offset(d * 0.14f, d * 0.14f),
            size = Size(d * 0.72f, d * 0.72f),
            style = Stroke(sw, cap = StrokeCap.Round)
        )
        val r = d * 0.36f
        val cx = d / 2f
        val a = Math.toRadians(-50.0)
        val px = cx + (r * Math.cos(a)).toFloat()
        val py = cx + (r * Math.sin(a)).toFloat()
        drawLine(Ink2, Offset(px - d * 0.11f, py - d * 0.01f), Offset(px, py), sw, StrokeCap.Round)
        drawLine(Ink2, Offset(px, py), Offset(px - d * 0.01f, py + d * 0.12f), sw, StrokeCap.Round)
    }
}
