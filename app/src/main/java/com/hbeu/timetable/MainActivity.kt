/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * App 入口与页面路由：登录 → 确认学期/周次 → 课表。
 */
package com.hbeu.timetable

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.window.Dialog
import com.hbeu.timetable.ui.Bg
import com.hbeu.timetable.ui.Chevron
import com.hbeu.timetable.ui.GroupCard
import com.hbeu.timetable.ui.GroupDivider
import com.hbeu.timetable.ui.Ink
import com.hbeu.timetable.ui.Ink2
import com.hbeu.timetable.ui.Ink3
import com.hbeu.timetable.ui.Motion
import com.hbeu.timetable.ui.PlainButton
import com.hbeu.timetable.ui.PrimaryButton
import com.hbeu.timetable.ui.TCap
import com.hbeu.timetable.ui.TFoot
import com.hbeu.timetable.ui.TTitle
import com.hbeu.timetable.ui.Tint
import com.hbeu.timetable.ui.TintSoft
import com.hbeu.timetable.data.Course
import com.hbeu.timetable.data.Semester
import com.hbeu.timetable.data.Settings
import com.hbeu.timetable.data.Timetable
import com.hbeu.timetable.data.TimetableStore
import com.hbeu.timetable.data.WeekUtil
import com.hbeu.timetable.remind.Guard
import com.hbeu.timetable.remind.Scheduler
import com.hbeu.timetable.ui.LoginScreen
import com.hbeu.timetable.ui.TimetableScreen
import com.hbeu.timetable.ui.AdvancedScreen
import com.hbeu.timetable.ui.UpdateHost
import java.util.Calendar

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ctx = this

        // 老版本只有一个 timetable.json，先搬进「一学期一文件」的结构
        TimetableStore.migrateLegacy(ctx)

        // 每次打开 App 都把守护服务和每日闹钟补齐（第一次开机、被系统清掉之后都靠这里自愈）
        val boot = Settings.load(ctx)
        if (boot.silent || boot.remind) {
            Scheduler.scheduleDaily(ctx)
            try {
                Guard.start(ctx)
            } catch (e: Exception) {
            }
        }

        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Tint)) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var current by remember { mutableStateOf(TimetableStore.loadCurrent(ctx)) }
                    var semesters by remember { mutableStateOf(TimetableStore.list(ctx)) }
                    var screen by remember {
                        mutableStateOf(if (current == null) "login" else "home")
                    }
                    var captured by remember { mutableStateOf<List<Course>?>(null) }
                    var capYear by remember { mutableStateOf("") }
                    var capTerm by remember { mutableIntStateOf(0) }
                    var target by remember { mutableStateOf<Pair<String, Int>?>(null) }
                    var missYear by remember { mutableStateOf("") }
                    var missTerm by remember { mutableIntStateOf(0) }
                    var openSheet by remember { mutableStateOf(false) }

                    fun refresh() {
                        semesters = TimetableStore.list(ctx)
                        current = TimetableStore.loadCurrent(ctx)
                    }

                    when (screen) {
                        "login" -> LoginScreen(
                            target = target,
                            onCaptured = { list, y, q ->
                                target = null
                                captured = list
                                capYear = y.ifEmpty { current?.year ?: "" }
                                capTerm = if (q in 1..2) q else (current?.term ?: 0)
                                screen = "confirm"
                            },
                            onNoCourse = { y, q ->
                                missYear = y
                                missTerm = q
                                screen = "nocourse"
                            }
                        )

                        "nocourse" -> NoCourseScreen(
                            year = missYear,
                            term = missTerm,
                            onRetry = {
                                target = missYear to missTerm
                                screen = "login"
                            },
                            onBack = {
                                target = null
                                if (current == null) {
                                    screen = "login"
                                } else {
                                    openSheet = true
                                    screen = "home"
                                }
                            }
                        )

                        "confirm" -> {
                            val list = captured ?: emptyList()
                            val guess = Semester.guessNow()
                            ConfirmImportDialog(
                                courses = list,
                                initialYear = capYear.ifEmpty { guess.first },
                                initialTerm = if (capTerm in 1..2) capTerm else guess.second,
                                initialWeek = guessWeek(),
                                onConfirm = { year, term, week, total ->
                                    if (capYear.isNotEmpty() && (year != capYear || term != capTerm)) {
                                        // 用户在确认框里改成了别的学期：
                                        // 手里这份是「教务默认学期」的课，不能挂到别的学期名下，
                                        // 再去教务按选择重抓一次；抓不到就显示「未检测到课程」。
                                        captured = null
                                        target = year to term
                                        screen = "login"
                                    } else {
                                        val t = Timetable(
                                            termStart = WeekUtil.termStartFromWeek(week),
                                            totalWeeks = total,
                                            courses = list,
                                            year = year,
                                            term = term
                                        )
                                        TimetableStore.save(ctx, t)
                                        captured = null
                                        refresh()
                                        screen = "home"
                                    }
                                },
                                onCancel = {
                                    captured = null
                                    screen = if (current == null) "login" else "home"
                                }
                            )
                        }

                        else -> Box(Modifier.fillMaxSize()) {
                            key(current!!.year, current!!.term) {
                                TimetableScreen(
                                    data = current!!,
                                    semesters = semesters,
                                    onSwitch = { y, q ->
                                        val t = TimetableStore.load(ctx, y, q)
                                        if (t != null) {
                                            TimetableStore.setCurrent(ctx, y, q)
                                            current = t
                                        }
                                    },
                                    onImportNew = { target = null; screen = "login" },
                                    onReimport = { target = null; screen = "login" },
                                    onAdvanced = { screen = "advanced" },
                                    openSheetOnStart = openSheet,
                                    onSheetShown = { openSheet = false }
                                )
                            }
                            // 高级选项盖在课表上面，返回时课表不用重建，周次还停在原来那一周
                            if (screen == "advanced") {
                                AdvancedScreen(onBack = { screen = "home" })
                            }
                        }
                    }

                    // 检查更新：打开 App 时静默查一次（一天一次），高级选项页也能手动查
                    UpdateHost()
                }
            }
        }
    }

    private fun guessWeek(): Int {
        val start = WeekUtil.guessTermStart(Calendar.getInstance())
        return WeekUtil.currentWeek(start, 30).coerceIn(1, 30)
    }
}

/**
 * 抓完课表后的确认框：学期（学年 + 学期分开选）+ 周次基准。
 * 学年学期默认取课表页表头上的，读不到就按今天的日期猜。
 */
@Composable
private fun ConfirmImportDialog(
    courses: List<Course>,
    initialYear: String,
    initialTerm: Int,
    initialWeek: Int,
    onConfirm: (year: String, term: Int, week: Int, totalWeeks: Int) -> Unit,
    onCancel: () -> Unit
) {
    var year by remember { mutableStateOf(initialYear) }
    var term by remember { mutableIntStateOf(initialTerm.coerceIn(1, 2)) }
    var week by remember { mutableIntStateOf(initialWeek.coerceIn(1, 25)) }
    val years = remember { Semester.years() }
    val total = remember(courses) {
        maxOf(18, courses.mapNotNull { it.weeks.maxOrNull() }.maxOrNull() ?: 18)
    }

    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val appear by animateFloatAsState(
        targetValue = if (shown) 1f else Motion.ScaleModal,
        animationSpec = tween(Motion.Fast, easing = Motion.smoothOut),
        label = "confirmDialog"
    )

    Dialog(onDismissRequest = onCancel) {
        Column(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = appear
                    scaleY = appear
                    alpha = ((appear - Motion.ScaleModal) / (1f - Motion.ScaleModal)).coerceIn(0f, 1f)
                }
                .clip(RoundedCornerShape(16.dp))
                .background(Bg)
                .padding(bottom = 16.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp)) {
                Text("确认学期", style = TTitle)
                Spacer(Modifier.height(3.dp))
                Text("抓到 ${courses.size} 门课，看一下属于哪个学期", style = TFoot)
            }
            Spacer(Modifier.height(14.dp))

            Column(
                Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                Text("学年", style = TCap, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    years.forEach { y ->
                        val on = y == year
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (on) Tint else Color.White)
                                .clickable { year = y }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                y,
                                fontSize = 14.sp,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (on) Color.White else Ink
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Text("学期", style = TCap, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                // 分段控件：白色胶囊跟着选中项滑过去，而不是各段自己闪一下
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Ink.copy(alpha = 0.05f))
                ) {
                    val segW = (maxWidth - 6.dp) / 2
                    val pillX by animateDpAsState(
                        targetValue = 3.dp + if (term == 1) 0.dp else segW,
                        animationSpec = tween(Motion.Fast, easing = Motion.smoothOut),
                        label = "termPill"
                    )
                    Box(
                        Modifier
                            .offset(x = pillX, y = 3.dp)
                            .width(segW)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                    )
                    Row(Modifier.fillMaxSize()) {
                        listOf(1 to "第 1 学期", 2 to "第 2 学期").forEach { (q, label) ->
                            val on = q == term
                            val textColor by animateColorAsState(
                                targetValue = if (on) Ink else Ink2,
                                animationSpec = tween(Motion.Quick, easing = Motion.easeInOut),
                                label = "termText"
                            )
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .weight(1f)
                                    .clickable { term = q },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    fontSize = 14.sp,
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                                    color = textColor
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Text("现在第几周", style = TCap, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                GroupCard {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StepButton("−") { if (week > 1) week-- }
                        Text(
                            "第 $week 周",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        StepButton("+") { if (week < total) week++ }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    "共 $total 周。学年和学期默认取课表页上写的；改了会去教务重新抓那一学期的课。",
                    style = TCap
                )
            }

            Spacer(Modifier.height(14.dp))
            Column(Modifier.padding(horizontal = 16.dp)) {
                PrimaryButton("存下来") { onConfirm(year, term, week, total) }
                Spacer(Modifier.height(4.dp))
                PlainButton("取消", onClick = onCancel)
            }
        }
    }
}

/** 页码步进按钮 */
@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Ink.copy(alpha = 0.05f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 20.sp, color = Ink)
    }
}

/**
 * 选了一个还没排课的学期时的兜底页。
 *
 * 之前这种情况会把这学期抓到的课直接存到那学期名下，看起来就像「串学期」。
 * 现在宁可空着：说清楚是哪一个学期没查到，再给两条路。
 */
@Composable
private fun NoCourseScreen(
    year: String,
    term: Int,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(TintSoft),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(26.dp)) {
                    val w = size.width
                    val h = size.height
                    val stroke = 1.6.dp.toPx()
                    drawRoundRect(
                        color = Tint,
                        topLeft = Offset(0f, h * 0.16f),
                        size = androidx.compose.ui.geometry.Size(w, h * 0.84f),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                        style = Stroke(stroke)
                    )
                    drawLine(
                        Tint,
                        Offset(0f, h * 0.42f),
                        Offset(w, h * 0.42f),
                        stroke
                    )
                    drawLine(Tint, Offset(w * 0.30f, 0f), Offset(w * 0.30f, h * 0.24f), stroke)
                    drawLine(Tint, Offset(w * 0.70f, 0f), Offset(w * 0.70f, h * 0.24f), stroke)
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("这学期还没有课", style = TTitle)
            Spacer(Modifier.height(8.dp))
            Text(
                if (year.isNotEmpty()) {
                    "$year 学年 · 第 $term 学期\n教务里没有查到排课，可能还没排。"
                } else {
                    "教务里没有查到这一学期的排课，可能还没排。"
                },
                style = TFoot,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )

            Spacer(Modifier.height(26.dp))
            PrimaryButton("重新抓取", onClick = onRetry)
            Spacer(Modifier.height(4.dp))
            PlainButton("换个学期", onClick = onBack)
        }
    }
}
