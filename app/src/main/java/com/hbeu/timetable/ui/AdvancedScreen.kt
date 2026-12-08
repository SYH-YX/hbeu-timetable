/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：高级选项页（上课自动静音、上课前提醒、今天暂停、天气开关、权限状态、权限说明）。
 */
package com.hbeu.timetable.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hbeu.timetable.data.Prefs
import com.hbeu.timetable.data.Sessions
import com.hbeu.timetable.data.Settings
import com.hbeu.timetable.remind.Guard
import kotlinx.coroutines.delay

/** 三个系统权限的当前状态 */
private data class PermState(val notify: Boolean, val dnd: Boolean, val battery: Boolean) {
    val allOk: Boolean get() = notify && dnd && battery
}

/** 行首的小图标，全部用 Canvas 画，跟着正文的笔画粗细走 */
private enum class Glyph { MUTE, BELL, CLOCK, LIST, PAUSE, THERMO, SUN, SHIELD }

@Composable
fun AdvancedScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current

    // 系统返回键回课表，而不是把 Activity 关掉（弹窗自己会先吃掉返回）
    BackHandler { onBack() }

    var prefs by remember { mutableStateOf(Settings.load(ctx)) }
    var perms by remember { mutableStateOf(readPerms(ctx)) }
    var leadPicker by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    var needPerms by remember { mutableStateOf(false) }

    // 缺权限时先引导，权限一开齐就自动把开关打开，不用再点第二次
    var pendingSilent by remember { mutableStateOf(false) }
    var pendingRemind by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            perms = readPerms(ctx)
            delay(800)
        }
    }

    LaunchedEffect(pendingSilent, perms.allOk) {
        if (pendingSilent && perms.allOk) {
            Settings.setSilent(ctx, true)
            prefs = Settings.load(ctx)
            Guard.start(ctx)
            pendingSilent = false
            needPerms = false
        }
    }

    LaunchedEffect(pendingRemind, perms.notify) {
        if (pendingRemind && perms.notify) {
            Settings.setRemind(ctx, true)
            prefs = Settings.load(ctx)
            Guard.start(ctx)
            pendingRemind = false
            needPerms = false
        }
    }

    val notifyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { perms = readPerms(ctx) }

    fun save(p: Prefs) {
        prefs = p
    }

    Column(Modifier.fillMaxSize().background(Bg)) {
        // 顶部工具栏：返回 · 标题 · 说明
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BackButton("返回", onBack)
            Spacer(Modifier.width(2.dp))
            Text("高级选项", style = THeadline, modifier = Modifier.weight(1f))
            AboutButton { about = true }
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))

            // —— 说明入口：点开讲清楚每个权限干什么 ——
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardBg)
                    .clickable { about = true }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlyphTile(Glyph.SHIELD, true)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("这些权限用在哪", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
                    Spacer(Modifier.height(2.dp))
                    Text("三件事都在本机完成，点开看说明", style = TCap)
                }
                Chevron()
            }

            // —— 上课 ——
            SectionLabel("上课")
            GroupCard {
                ListRow(
                    title = "上课自动静音",
                    subtitle = "上课切振动，整场课结束再响",
                    enabled = true,
                    leading = { GlyphTile(Glyph.MUTE, prefs.silent) },
                    trailing = {
                        IOSToggle(checked = prefs.silent) { on ->
                            if (on && !perms.allOk) {
                                pendingSilent = true
                                needPerms = true
                            } else {
                                Settings.setSilent(ctx, on)
                                save(Settings.load(ctx))
                                if (on) Guard.start(ctx) else Guard.stop(ctx)
                            }
                        }
                    },
                    onClick = {
                        if (!prefs.silent && !perms.allOk) {
                            pendingSilent = true
                            needPerms = true
                        } else {
                            val on = !prefs.silent
                            Settings.setSilent(ctx, on)
                            save(Settings.load(ctx))
                            if (on) Guard.start(ctx) else Guard.stop(ctx)
                        }
                    }
                )
                GroupDivider(indent = 58.dp)
                ListRow(
                    title = "上课前提醒",
                    subtitle = "到点通知你去哪个教室",
                    leading = { GlyphTile(Glyph.BELL, prefs.remind) },
                    trailing = {
                        IOSToggle(checked = prefs.remind) { on ->
                            if (on && !perms.notify) {
                                pendingRemind = true
                                notifyLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                Settings.setRemind(ctx, on)
                                save(Settings.load(ctx))
                                if (on) Guard.start(ctx) else Guard.stop(ctx)
                            }
                        }
                    },
                    onClick = {
                        if (!prefs.remind && !perms.notify) {
                            pendingRemind = true
                            notifyLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val on = !prefs.remind
                            Settings.setRemind(ctx, on)
                            save(Settings.load(ctx))
                            if (on) Guard.start(ctx) else Guard.stop(ctx)
                        }
                    }
                )
                GroupDivider(indent = 58.dp)
                ListRow(
                    title = "提前多少分钟",
                    subtitle = "通知在课前多久发出来",
                    enabled = prefs.remind,
                    leading = { GlyphTile(Glyph.CLOCK, prefs.remind) },
                    trailing = {
                        Text(
                            "${prefs.leadMinutes} 分钟",
                            fontSize = 15.sp,
                            color = if (prefs.remind) Tint else Ink3
                        )
                        Spacer(Modifier.width(6.dp))
                        Chevron(color = if (prefs.remind) Ink3 else Ink3.copy(alpha = 0.35f))
                    },
                    onClick = { if (prefs.remind) leadPicker = true }
                )
                GroupDivider(indent = 58.dp)
                ListRow(
                    title = "提醒哪几节",
                    subtitle = "连堂只算一节课",
                    enabled = prefs.remind,
                    leading = { GlyphTile(Glyph.LIST, prefs.remind) },
                    trailing = {
                        SegmentPair(
                            left = "每节",
                            right = "半天",
                            rightSelected = prefs.firstOnly,
                            enabled = prefs.remind
                        ) { half ->
                            Settings.setFirstOnly(ctx, half)
                            save(Settings.load(ctx))
                        }
                    },
                    onClick = {
                        if (prefs.remind) {
                            Settings.setFirstOnly(ctx, !prefs.firstOnly)
                            save(Settings.load(ctx))
                        }
                    }
                )
                GroupDivider(indent = 58.dp)
                ListRow(
                    title = "今天暂停",
                    subtitle = if (prefs.pausedDay == Sessions.todayKey()) "今天已暂停，明天自动恢复" else "调课、放假时用，第二天自动恢复",
                    leading = { GlyphTile(Glyph.PAUSE, prefs.pausedDay == Sessions.todayKey()) },
                    trailing = {
                        IOSToggle(checked = prefs.pausedDay == Sessions.todayKey()) { on ->
                            Settings.setPausedDay(ctx, if (on) Sessions.todayKey() else "")
                            save(Settings.load(ctx))
                            if (prefs.silent || prefs.remind) Guard.start(ctx)
                        }
                    }
                )
            }

            Spacer(Modifier.height(4.dp))

            // —— 天气 ——
            SectionLabel("天气")
            GroupCard {
                ListRow(
                    title = "显示气温",
                    subtitle = "周条里显示学校当前温度",
                    leading = { GlyphTile(Glyph.THERMO, prefs.showTemp) },
                    trailing = {
                        IOSToggle(checked = prefs.showTemp) {
                            Settings.setShowTemp(ctx, it)
                            save(Settings.load(ctx))
                        }
                    }
                )
                GroupDivider(indent = 58.dp)
                ListRow(
                    title = "显示天气",
                    subtitle = "晴 / 多云 / 小雨这类天气状态",
                    leading = { GlyphTile(Glyph.SUN, prefs.showWeather) },
                    trailing = {
                        IOSToggle(checked = prefs.showWeather) {
                            Settings.setShowWeather(ctx, it)
                            save(Settings.load(ctx))
                        }
                    }
                )
            }

            Spacer(Modifier.height(4.dp))

            // —— 权限 ——
            SectionLabel("权限")
            GroupCard {
                PermRow(
                    title = "通知",
                    ok = perms.notify,
                    hint = if (perms.notify) "已开启" else "没开就收不到上课提醒",
                    onClick = { notifyLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
                )
                GroupDivider(indent = 16.dp)
                PermRow(
                    title = "免打扰访问",
                    ok = perms.dnd,
                    hint = if (perms.dnd) "已开启" else "没开就没法自动切振动",
                    onClick = { openDnd(ctx) }
                )
                GroupDivider(indent = 16.dp)
                PermRow(
                    title = "电池优化白名单",
                    ok = perms.battery,
                    hint = if (perms.battery) "已允许后台运行" else "没开可能被系统清掉",
                    onClick = { openBattery(ctx) }
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "静音只改铃声模式，不碰媒体音量和闹钟音量；来电会变成振动，闹钟照响。",
                style = TFoot,
                color = Ink3,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(28.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { UpdateBus.manual = true }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "湖工课表 · ${appVersion(ctx)}",
                    style = TCap,
                    color = Ink3.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "点这里检查更新",
                    style = TCap,
                    color = Tint.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (leadPicker) {
        LeadDialog(current = prefs.leadMinutes, onDismiss = { leadPicker = false }, onPick = { m ->
            Settings.setLead(ctx, m)
            save(Settings.load(ctx))
            leadPicker = false
        })
    }

    if (about) {
        AboutDialog(perms = perms, onClose = { about = false })
    }

    if (needPerms) {
        NeedPermsDialog(
            perms = perms,
            onNotify = { notifyLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) },
            onDnd = { openDnd(ctx) },
            onBattery = { openBattery(ctx) },
            onClose = { needPerms = false; pendingSilent = false; pendingRemind = false }
        )
    }
}

/** 页脚显示的版本名，直接读安装包里的 versionName，改 build.gradle.kts 就够了 */
private fun appVersion(ctx: Context): String = runCatching {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
}.getOrDefault("")

private fun openDnd(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
    }
}

private fun openBattery(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData(Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
    }
}

private fun readPerms(ctx: Context): PermState = PermState(
    notify = Guard.hasNotifyPermission(ctx),
    dnd = Guard.dndGranted(ctx),
    battery = Guard.batteryExempt(ctx)
)

// —————————————————————— 控件 ——————————————————————

/** 顶栏右侧的「说明」：信息图标 + 文字，44dp 触控 */
@Composable
private fun AboutButton(onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(15.dp)) {
            val s = size.width
            drawCircle(Tint, radius = s * 0.46f, style = Stroke(1.4.dp.toPx()))
            drawLine(Tint, Offset(s * 0.5f, s * 0.44f), Offset(s * 0.5f, s * 0.72f), 1.5.dp.toPx(), StrokeCap.Round)
            drawCircle(Tint, radius = 0.9.dp.toPx(), center = Offset(s * 0.5f, s * 0.29f))
        }
        Spacer(Modifier.width(5.dp))
        Text("说明", fontSize = 15.sp, color = Tint)
    }
}

/** 30dp 的浅色方块里放一枚 15dp 的图标；关掉时整块变淡 */
@Composable
private fun GlyphTile(glyph: Glyph, on: Boolean, tone: Color = Tint) {
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(tone.copy(alpha = if (on) 0.10f else 0.05f)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(15.dp)) {
            drawGlyph(glyph, if (on) tone else Ink3.copy(alpha = 0.65f))
        }
    }
}

/**
 * iOS 那种开关：51×31，白拇指 27dp，位置用弹簧带一点点回弹。
 * 整个 56×44 的区域都能点，避免「点不到」。
 */
@Composable
private fun IOSToggle(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow * 2.4f)
    )
    val track by animateColorAsState(
        targetValue = if (checked) Tint else Ink.copy(alpha = if (enabled) 0.13f else 0.06f),
        animationSpec = tween(Motion.Quick)
    )
    Box(
        Modifier
            .size(width = 56.dp, height = 44.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            Modifier
                .size(width = 51.dp, height = 31.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(track),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .padding(start = 2.dp)
                    .offset(x = x)
                    .size(27.dp)
                    .shadow(2.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/** 「每节 / 半天」两格的小滑块，白块滑过去 */
@Composable
private fun SegmentPair(
    left: String,
    right: String,
    rightSelected: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit
) {
    val w = 104.dp
    val h = 30.dp
    Box(
        Modifier
            .width(w)
            .height(h)
            .clip(RoundedCornerShape(8.dp))
            .background(Ink.copy(alpha = if (enabled) 0.05f else 0.025f))
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val segW = (maxWidth - 4.dp) / 2
            val slide by animateDpAsState(
                targetValue = if (rightSelected) segW else 0.dp,
                animationSpec = tween(Motion.Fast, easing = Motion.smoothOut)
            )
            Box(
                Modifier
                    .padding(2.dp)
                    .offset(x = slide)
                    .width(segW)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White)
            )
            Row(Modifier.fillMaxSize()) {
                SegCell(left, selected = !rightSelected, enabled = enabled) { onChange(false) }
                SegCell(right, selected = rightSelected, enabled = enabled) { onChange(true) }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.SegCell(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val color by animateColorAsState(
        targetValue = if (selected) Ink else Ink2.copy(alpha = if (enabled) 0.85f else 0.35f),
        animationSpec = tween(Motion.Quick)
    )
    Box(
        Modifier
            .weight(1f)
            .fillMaxSize()
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = color
        )
    }
}

/** 权限行：左边状态点，右边「去开启」或对勾 */
@Composable
private fun PermRow(title: String, ok: Boolean, hint: String, onClick: () -> Unit) {
    val green = Color(0xFF2E9E6B)
    val amber = Color(0xFFC98A2E)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (ok) green.copy(alpha = 0.12f) else amber.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            if (ok) {
                Tick(color = green, modifier = Modifier.size(11.dp))
            } else {
                Box(Modifier.size(7.dp).clip(CircleShape).background(amber))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = Ink)
            Spacer(Modifier.height(2.dp))
            Text(hint, style = TFoot, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (ok) {
            Text("已允许", fontSize = 13.sp, color = Ink3)
        } else {
            Text("去开启", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Tint)
            Spacer(Modifier.width(6.dp))
            Chevron()
        }
    }
}

// —————————————————————— 弹窗 ——————————————————————

/** 说明弹窗：每个权限干什么、不干什么，最后是免责的那一段 */
@Composable
private fun AboutDialog(perms: PermState, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val sc by animateFloatAsState(
            targetValue = if (shown) 1f else Motion.ScaleModal,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium)
        )
        val al by animateFloatAsState(
            targetValue = if (shown) 1f else 0f,
            animationSpec = tween(Motion.Quick)
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    scaleX = sc
                    scaleY = sc
                    alpha = al
                }
                .clip(RoundedCornerShape(20.dp))
                .background(CardBg)
                .padding(20.dp)
        ) {
            Text("这些权限用在哪", style = TTitle)
            Spacer(Modifier.height(6.dp))
            Text("三件事都只在这台手机上做：不登录、不上传、不看你课表的内容。", style = TSub)
            Spacer(Modifier.height(16.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Bg)
            ) {
                InfoLine(
                    0,
                    Glyph.BELL,
                    "通知",
                    "课前发一条，告诉你去哪个教室。只发这一种，不做别人的推送。"
                )
                Box(Modifier.fillMaxWidth().padding(start = 14.dp).height(1.dp).background(Sep))
                InfoLine(
                    1,
                    Glyph.MUTE,
                    "免打扰访问",
                    "上课时把铃声切成振动，整场课结束再切回来。只改铃声模式，媒体音量、闹钟、来电都不会被拦。"
                )
                Box(Modifier.fillMaxWidth().padding(start = 14.dp).height(1.dp).background(Sep))
                InfoLine(
                    2,
                    Glyph.SHIELD,
                    "电池优化白名单",
                    "安卓会限制后台应用的计时，允许之后才能准点触发。只是允许它跑，不给它别的权限。"
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                "课表、姓名、院系都只存在本机，没有账号也没有服务器；卸载应用或清除数据就一起没了。这些权限随时能在系统设置里收回，收回后对应功能会停，课表本身不受影响。",
                style = TCap,
                color = Ink3
            )
            Spacer(Modifier.height(16.dp))
            PrimaryButton("我知道了", onClick = onClose)
            Spacer(Modifier.height(6.dp))
            Text(
                "当前状态：通知${if (perms.notify) "已开" else "未开"} · 免打扰${if (perms.dnd) "已开" else "未开"} · 白名单${if (perms.battery) "已开" else "未开"}",
                style = TCap,
                color = Ink3,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
private fun InfoLine(index: Int, glyph: Glyph, title: String, body: String) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val al by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(Motion.Fast, delayMillis = 60 + index * Motion.Stagger)
    )
    val dy by animateFloatAsState(
        targetValue = if (shown) 0f else 10f,
        animationSpec = tween(Motion.Medium, easing = Motion.smoothOut, delayMillis = 60 + index * Motion.Stagger)
    )
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = al
                translationY = dy.dp.toPx()
            }
            .padding(14.dp)
    ) {
        GlyphTile(glyph, true)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
            Spacer(Modifier.height(3.dp))
            Text(body, fontSize = 12.sp, lineHeight = 17.sp, color = Ink2)
        }
    }
}

/** 缺权限时的引导：三行状态实时变，开齐了就自动把开关打开 */
@Composable
private fun NeedPermsDialog(
    perms: PermState,
    onNotify: () -> Unit,
    onDnd: () -> Unit,
    onBattery: () -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val sc by animateFloatAsState(
            targetValue = if (shown) 1f else Motion.ScaleModal,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium)
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    scaleX = sc
                    scaleY = sc
                }
                .clip(RoundedCornerShape(20.dp))
                .background(CardBg)
                .padding(20.dp)
        ) {
            Text("还差三个权限", style = TTitle)
            Spacer(Modifier.height(6.dp))
            Text("开齐之后开关会自动打开，不用再点一次。", style = TSub)
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Bg)
            ) {
                PermStep("通知", perms.notify, onNotify)
                PermStep("免打扰访问", perms.dnd, onDnd)
                PermStep("电池优化白名单", perms.battery, onBattery)
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(if (perms.allOk) "权限齐了，打开开关" else "知道了", onClick = onClose)
        }
    }
}

@Composable
private fun PermStep(title: String, ok: Boolean, onClick: () -> Unit) {
    val green = Color(0xFF2E9E6B)
    val amber = Color(0xFFC98A2E)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clickable(enabled = !ok, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (ok) green.copy(alpha = 0.12f) else amber.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            if (ok) Tick(color = green, modifier = Modifier.size(10.dp))
            else Box(Modifier.size(6.dp).clip(CircleShape).background(amber))
        }
        Spacer(Modifier.width(10.dp))
        Text(title, fontSize = 14.sp, color = if (ok) Ink2 else Ink, modifier = Modifier.weight(1f))
        if (ok) {
            Text("已开", fontSize = 13.sp, color = Ink3)
        } else {
            Text("去开启", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Tint)
        }
    }
}

@Composable
private fun LeadDialog(current: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(CardBg)
                .padding(20.dp)
        ) {
            Text("提前多久提醒", style = THeadline)
            Spacer(Modifier.height(10.dp))
            Settings.LEADS.forEach { m ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onPick(m) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "$m 分钟",
                        fontSize = 16.sp,
                        color = if (m == current) Tint else Ink,
                        fontWeight = if (m == current) FontWeight.Medium else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )
                    if (m == current) Tick()
                }
            }
            Spacer(Modifier.height(6.dp))
            PlainButton("取消", onClick = onDismiss)
        }
    }
}

// —————————————————————— 图标 ——————————————————————

private fun DrawScope.drawGlyph(g: Glyph, c: Color) {
    val s = size.width
    val sw = 1.35.dp.toPx()
    fun o(x: Float, y: Float) = Offset(x * s, y * s)
    when (g) {
        Glyph.MUTE -> {
            val body = Path().apply {
                moveTo(0.06f * s, 0.36f * s)
                lineTo(0.24f * s, 0.36f * s)
                lineTo(0.44f * s, 0.18f * s)
                lineTo(0.44f * s, 0.82f * s)
                lineTo(0.24f * s, 0.64f * s)
                lineTo(0.06f * s, 0.64f * s)
                close()
            }
            drawPath(body, c, style = Stroke(sw))
            drawLine(c, o(0.60f, 0.32f), o(0.92f, 0.68f), sw, StrokeCap.Round)
            drawLine(c, o(0.92f, 0.32f), o(0.60f, 0.68f), sw, StrokeCap.Round)
        }
        Glyph.BELL -> {
            val bell = Path().apply {
                moveTo(0.18f * s, 0.66f * s)
                lineTo(0.18f * s, 0.46f * s)
                cubicTo(0.18f * s, 0.16f * s, 0.82f * s, 0.16f * s, 0.82f * s, 0.46f * s)
                lineTo(0.82f * s, 0.66f * s)
                lineTo(0.90f * s, 0.76f * s)
                lineTo(0.10f * s, 0.76f * s)
                close()
            }
            drawPath(bell, c, style = Stroke(sw, cap = StrokeCap.Round))
            drawLine(c, o(0.42f, 0.86f), o(0.58f, 0.86f), sw * 1.3f, StrokeCap.Round)
        }
        Glyph.CLOCK -> {
            drawCircle(c, radius = s * 0.40f, center = o(0.5f, 0.5f), style = Stroke(sw))
            drawLine(c, o(0.5f, 0.5f), o(0.5f, 0.28f), sw, StrokeCap.Round)
            drawLine(c, o(0.5f, 0.5f), o(0.68f, 0.58f), sw, StrokeCap.Round)
        }
        Glyph.LIST -> {
            drawCircle(c, radius = 0.9.dp.toPx(), center = o(0.14f, 0.26f))
            drawCircle(c, radius = 0.9.dp.toPx(), center = o(0.14f, 0.52f))
            drawCircle(c, radius = 0.9.dp.toPx(), center = o(0.14f, 0.78f))
            drawLine(c, o(0.32f, 0.26f), o(0.90f, 0.26f), sw, StrokeCap.Round)
            drawLine(c, o(0.32f, 0.52f), o(0.90f, 0.52f), sw, StrokeCap.Round)
            drawLine(c, o(0.32f, 0.78f), o(0.90f, 0.78f), sw, StrokeCap.Round)
        }
        Glyph.PAUSE -> {
            drawLine(c, o(0.36f, 0.22f), o(0.36f, 0.78f), sw * 2.2f, StrokeCap.Round)
            drawLine(c, o(0.64f, 0.22f), o(0.64f, 0.78f), sw * 2.2f, StrokeCap.Round)
        }
        Glyph.THERMO -> {
            drawLine(c, o(0.5f, 0.20f), o(0.5f, 0.62f), sw * 2.4f, StrokeCap.Round)
            drawCircle(c, radius = s * 0.15f, center = o(0.5f, 0.78f), style = Stroke(sw))
            drawLine(c, o(0.84f, 0.34f), o(0.94f, 0.34f), sw, StrokeCap.Round)
            drawLine(c, o(0.84f, 0.50f), o(0.94f, 0.50f), sw, StrokeCap.Round)
        }
        Glyph.SUN -> {
            drawCircle(c, radius = s * 0.24f, center = o(0.5f, 0.5f), style = Stroke(sw))
            val rs = 0.34f
            val re = 0.46f
            val dirs = listOf(
                0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f,
                -0.7f to -0.7f, 0.7f to -0.7f, -0.7f to 0.7f, 0.7f to 0.7f
            )
            dirs.forEach { (dx, dy) ->
                drawLine(
                    c,
                    o(0.5f + dx * rs, 0.5f + dy * rs),
                    o(0.5f + dx * re, 0.5f + dy * re),
                    sw,
                    StrokeCap.Round
                )
            }
        }
        Glyph.SHIELD -> {
            val shield = Path().apply {
                moveTo(0.50f * s, 0.08f * s)
                lineTo(0.86f * s, 0.24f * s)
                lineTo(0.86f * s, 0.48f * s)
                cubicTo(0.86f * s, 0.72f * s, 0.68f * s, 0.86f * s, 0.50f * s, 0.92f * s)
                cubicTo(0.32f * s, 0.86f * s, 0.14f * s, 0.72f * s, 0.14f * s, 0.48f * s)
                lineTo(0.14f * s, 0.24f * s)
                close()
            }
            drawPath(shield, c, style = Stroke(sw, cap = StrokeCap.Round))
        }
    }
}
