/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：更新提示的界面（自动检查 / 手动检查 / 下载进度 / 去设置允许安装）。
 */
package com.hbeu.timetable.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hbeu.timetable.sync.NewVersion
import com.hbeu.timetable.sync.Update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * 高级选项页点「检查更新」时把计数 +1，由 UpdateHost 消费。
 *
 * 这里刻意用「计数器」而不是布尔开关：UpdateHost 里 `LaunchedEffect` 的 key 就是它，
 * 如果在 effect 内部把布尔改回 false，key 一变会立刻取消正在跑的那个协程，
 * 于是 `Update.fetch()` 还没回来就被打断，界面永远停在「正在检查」。
 */
object UpdateBus {
    var request by mutableIntStateOf(0)
}

private sealed interface UpdatePhase {
    data object Idle : UpdatePhase
    data object Checking : UpdatePhase
    data class Latest(val name: String) : UpdatePhase
    data class Found(val v: NewVersion) : UpdatePhase
    data class Downloading(val v: NewVersion) : UpdatePhase
    data class NeedPermission(val file: File) : UpdatePhase
    data class Failed(val msg: String) : UpdatePhase
}

@Composable
fun UpdateHost() {
    val ctx = LocalContext.current
    var phase by remember { mutableStateOf<UpdatePhase>(UpdatePhase.Idle) }
    // 用户点「取消」时 +1，用来丢弃还在路上的检查结果，免得取消了又弹出来
    var cancelTick by remember { mutableIntStateOf(0) }
    val closeDialog: () -> Unit = { cancelTick += 1; phase = UpdatePhase.Idle }
    val pct = remember { MutableStateFlow(0) }
    val pctValue by pct.collectAsState()
    val scope = rememberCoroutineScope()

    // 打开 App 时静默查一次（一天最多一次），失败了什么都不说
    LaunchedEffect(Unit) {
        if (!Update.shouldAutoCheck(ctx)) return@LaunchedEffect
        Update.touch(ctx)
        val v = Update.fetch() ?: return@LaunchedEffect
        if (v.code > Update.currentCode(ctx) && v.code > Update.skippedCode(ctx)) {
            phase = UpdatePhase.Found(v)
        }
    }

    // 高级选项 → 检查更新（key 只在用户点的时候变，effect 内部绝不改它）
    LaunchedEffect(UpdateBus.request) {
        if (UpdateBus.request == 0) return@LaunchedEffect
        if (!Update.configured) {
            phase = UpdatePhase.Failed("更新地址还没配置。把 Update.kt 里的 MANIFEST_URL 换成自己的仓库地址，再重新打包。")
            return@LaunchedEffect
        }
        phase = UpdatePhase.Checking
        Update.touch(ctx)
        // 兜底：网络再不顺，24 秒后也要给结论（内部已经试过直连 + 3 个镜像）
        val tick = cancelTick
        val v = withTimeoutOrNull(24_000) { Update.fetch() }
        if (tick != cancelTick) return@LaunchedEffect
        phase = when {
            v == null -> UpdatePhase.Failed("没能连上更新服务器：直连和镜像都试过了。校园网或运营商有时候会拦 GitHub，换个网络（比如用手机流量）再试一次。")
            v.code > Update.currentCode(ctx) -> UpdatePhase.Found(v)
            else -> UpdatePhase.Latest(Update.currentName(ctx))
        }
    }

    fun startDownload(v: NewVersion) {
        phase = UpdatePhase.Downloading(v)
        pct.value = 0
        scope.launch {
            val file = Update.download(ctx, v) { pct.value = it }
            phase = when {
                file == null -> UpdatePhase.Failed("下载没成功：直连和镜像都试过了，可能中途断网了。换个网络再点一次「立即更新」。")
                !Update.canInstall(ctx) -> UpdatePhase.NeedPermission(file)
                !Update.install(ctx, file) -> UpdatePhase.Failed("系统没接受这次安装请求，去设置里允许一次再试。")
                else -> UpdatePhase.Idle
            }
        }
    }

    when (val p = phase) {
        UpdatePhase.Idle -> Unit
        UpdatePhase.Checking -> UpdateCard(onDismiss = closeDialog) {
            Text("正在检查更新", style = THeadline, color = Ink)
            Spacer(Modifier.height(8.dp))
            Text("马上就好", style = TSub, color = Ink3)
            Spacer(Modifier.height(18.dp))
            PlainButton("取消") { closeDialog() }
        }

        is UpdatePhase.Found -> UpdateCard(onDismiss = closeDialog) {
            Text("发现新版本 ${p.v.name}", style = TTitle, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "现在用的是 ${Update.currentName(ctx)}" +
                    if (p.v.size > 0) " · 新版本 ${p.v.size / 1024 / 1024} MB" else "",
                style = TSub,
                color = Ink3
            )
            if (p.v.notes.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 190.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Bg)
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(p.v.notes, style = TFoot, color = Ink2)
                }
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton("立即更新") { startDownload(p.v) }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlainButton("以后再说") { phase = UpdatePhase.Idle }
                Spacer(Modifier.width(18.dp))
                Text(
                    "跳过这个版本",
                    style = TCap,
                    color = Ink3,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            Update.skip(ctx, p.v.code)
                            phase = UpdatePhase.Idle
                        }
                        .padding(6.dp)
                )
            }
        }

        is UpdatePhase.Downloading -> UpdateCard {
            Text("正在下载 ${p.v.name}", style = THeadline, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text("下完会弹出系统的安装确认，点「安装」就行，课表不会丢。", style = TSub, color = Ink3)
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Ink.copy(alpha = 0.08f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(pctValue / 100f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Tint)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text("$pctValue%", style = TCap, color = Ink3)
        }

        is UpdatePhase.NeedPermission -> UpdateCard(onDismiss = closeDialog) {
            Text("还差一次授权", style = THeadline, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "安卓要求手动允许一次「安装未知应用」。开好以后回到这里，再点一次安装就完成了。",
                style = TSub,
                color = Ink3
            )
            Spacer(Modifier.height(18.dp))
            PrimaryButton("去设置里允许") {
                Update.openInstallSettings(ctx)
                phase = UpdatePhase.Idle
            }
            Spacer(Modifier.height(10.dp))
            PlainButton("取消了") { phase = UpdatePhase.Idle }
        }

        is UpdatePhase.Latest -> UpdateCard(onDismiss = closeDialog) {
            Text("已经是最新版本", style = THeadline, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text("当前版本 ${p.name}", style = TSub, color = Ink3)
            Spacer(Modifier.height(18.dp))
            PrimaryButton("好") { phase = UpdatePhase.Idle }
        }

        is UpdatePhase.Failed -> UpdateCard(onDismiss = closeDialog) {
            Text("检查更新失败", style = THeadline, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text(p.msg, style = TSub, color = Ink3)
            Spacer(Modifier.height(18.dp))
            PrimaryButton("知道了") { phase = UpdatePhase.Idle }
        }
    }
}

/**
 * 统一的弹窗外壳：白卡 + 20dp 圆角，和设置页的弹窗一个长相。
 * onDismiss 为 null 表示这期间不让点外面/返回键关掉（下载中）。
 */
@Composable
private fun UpdateCard(onDismiss: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = { onDismiss?.invoke() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(CardBg)
                .padding(22.dp)
        ) {
            content()
        }
    }
}
