/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * 内嵌 WebView 登录教务，并自动抓取课表。
 */
package com.hbeu.timetable.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.hbeu.timetable.data.Course
import com.hbeu.timetable.data.ProfileStore
import com.hbeu.timetable.sync.Jwglxt
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private enum class Phase { LOGIN, DISCLAIMER, SYNCING, FAILED }

/** 正方登录成功后一定会跳到工作台（index_initMenu）；据此判断"已经登录成功" */
private fun looksLoggedIn(url: String): Boolean =
    !url.contains("login_slogin") && (url.contains("index_initMenu") || url.contains("/xtgl/index"))

/** 只要已经进到 /jwglxt/ 内部（工作台或课表页都算），就说明会话有效 */
private fun isInsidePortal(url: String): Boolean =
    url.contains("/jwglxt/") && !url.contains("login_slogin")

private suspend fun WebView.evalJs(js: String): String =
    suspendCancellableCoroutine { cont ->
        post {
            evaluateJavascript(js) { result -> if (cont.isActive) cont.resume(result ?: "") }
        }
    }

/** 登录页上的钩子：用户一点"登录"，立刻通知 App 切到读取页，别让教务页面露出来 */
private class LoginBridge(private val onSubmitted: () -> Unit) {
    @JavascriptInterface
    fun onSubmit() = onSubmitted()
}

private val WATCH_JS = """
(function(){
  if (window.__hbeuWatch) return 'ok';
  window.__hbeuWatch = true;
  function fire(){ try { window.HBEU && window.HBEU.onSubmit(); } catch(e){} }
  function attach(){
    var f = document.querySelector('form');
    if (f && !f.__hbeu) { f.__hbeu = 1; f.addEventListener('submit', fire, true); }
    if (!document.__hbeuClick) {
      document.__hbeuClick = 1;
      document.addEventListener('click', function(ev){
        var el = ev.target, d = 0;
        while (el && d < 5) {
          if (el.tagName === 'BUTTON' || el.tagName === 'A' || el.tagName === 'INPUT') break;
          el = el.parentElement; d++;
        }
        if (!el) return;
        var t = ((el.innerText || el.value || '') + '').replace(/\s+/g, '');
        if (t.indexOf('登录') < 0) return;
        if (t.indexOf('微信') >= 0 || t.indexOf('扫码') >= 0 || t.indexOf('二维码') >= 0) return;
        fire();
      }, true);
    }
  }
  attach();
  setTimeout(attach, 600);
  setTimeout(attach, 1500);
  return 'ok';
})()
""".trimIndent()

/**
 * 登录页。用户只在这里输账号密码：一点登录，整屏立刻换成「正在读取课表」，
 * 后续的正方工作台、课表页全在同一块 WebView 里后台跑，用户一个都看不到。
 */
@Composable
fun LoginScreen(
    target: Pair<String, Int>? = null,
    onCaptured: (courses: List<Course>, year: String, term: Int) -> Unit,
    onNoCourse: (year: String, term: Int) -> Unit = { _, _ -> }
) {
    val ctx = LocalContext.current
    val main = remember { Handler(Looper.getMainLooper()) }
    var phase by remember { mutableStateOf(Phase.LOGIN) }
    var step by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var submitted by remember { mutableIntStateOf(0) }

    val webView = remember {
        WebView(ctx).apply {
            val self = this
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                useWideViewPort = true
                loadWithOverviewMode = true
                userAgentString = Jwglxt.DESKTOP_UA
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
            }
            addJavascriptInterface(
                LoginBridge {
                    main.post {
                        // 不等重组，先把 WebView 本身藏掉：登录那一刻绝不闪教务页面
                        self.alpha = 0f
                        if (phase == Phase.LOGIN) {
                            phase = Phase.DISCLAIMER
                        }
                    }
                },
                "HBEU"
            )
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    loading = true
                    if (view == null) return
                    if (phase != Phase.LOGIN) {
                        view.alpha = 0f
                        return
                    }
                    // 点过登录、并且已经离开登录页 → 在新页面画出第一帧之前就盖住
                    val leaving = submitted > 0 && url != null && !url.contains("login_slogin")
                    if (leaving) {
                        view.alpha = 0f
                        phase = Phase.DISCLAIMER
                    } else {
                        view.alpha = 1f
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    loading = false
                    if (url == null) return
                    if (url.contains("login_slogin")) {
                        view?.evaluateJavascript(WATCH_JS, null)
                    } else if (looksLoggedIn(url) && phase == Phase.LOGIN) {
                        view?.alpha = 0f
                        phase = Phase.SYNCING
                        submitted++
                    }
                }
            }
            loadUrl(Jwglxt.LOGIN_URL)
        }
    }

    LaunchedEffect(submitted) {
        if (submitted == 0) return@LaunchedEffect
        step = 0
        message = ""

        // 1) 等教务跳走（账号密码不对时会一直停在登录页）
        var waited = 0
        while (waited < 15000) {
            delay(500)
            waited += 500
            if (isInsidePortal(webView.url ?: "")) break
        }
        if (!isInsidePortal(webView.url ?: "")) {
            phase = Phase.FAILED
            message = "登录没成功。可能是账号或密码不对，也可能是网络断了。"
            return@LaunchedEffect
        }

        // 2) 后台打开课表页，轮询直到表格渲染出来；表头自带「XXX的课表」和「学号：xxx」
        step = 1
        webView.loadUrl(Jwglxt.KB_URL)
        var tries = 0
        var switched = 0
        while (tries < 34) {
            delay(if (tries == 0) 1800L else 900L)
            val raw = webView.evalJs(Jwglxt.CAPTURE_JS)
            val body = Jwglxt.unwrap(raw)
            // 表头里有「XXX的课表」就先读名字，和表格出没出来无关
            runCatching {
                val head = Jwglxt.titleOf(body)
                if (head.contains("的课表")) {
                    Jwglxt.nameOf(head)?.let { ProfileStore.saveScrapedName(ctx, it, Jwglxt.xhOf(head)) }
                }
            }
            val parsed = runCatching { Jwglxt.parseCaptured(body) }.getOrNull()
            val title = Jwglxt.titleOf(body)
            val yq = Jwglxt.yearTermOf(title)

            // 指定了学期：教务默认学期不是它，就把学年/学期下拉掰过去再等一会儿
            if (target != null && yq != target) {
                if (switched < 3) {
                    webView.evalJs(Jwglxt.switchTermJs(target.first, target.second))
                    switched++
                    tries++
                    delay(1200)
                    continue
                }
                // 掰了三次还是没到这一学期：宁可不显示，也不能把那学期的课安到这学期头上
                onNoCourse(target.first, target.second)
                return@LaunchedEffect
            }

            if (!parsed.isNullOrEmpty()) {
                step = 2
                runCatching {
                    val nm = Jwglxt.nameOf(title)
                    if (nm != null) ProfileStore.saveScrapedName(ctx, nm, Jwglxt.xhOf(title))
                }
                delay(300)
                onCaptured(parsed, yq?.first ?: "", yq?.second ?: 0)
                return@LaunchedEffect
            }
            webView.evalJs(Jwglxt.PREPARE_JS)
            tries++
        }
        if (target != null) {
            onNoCourse(target.first, target.second)
            return@LaunchedEffect
        }
        phase = Phase.FAILED
        message = "登录成功了，但没能读到课表。可能是这学期还没排课，或者教务系统太慢。"
    }

    BackHandler(enabled = phase == Phase.LOGIN && webView.canGoBack()) { webView.goBack() }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        Column(Modifier.fillMaxSize()) {
            if (phase == Phase.LOGIN) {
                Column(
                    Modifier.fillMaxWidth().background(Color.White)
                        .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 12.dp)
                ) {
                    Text(
                        "湖工课表",
                        color = Color(0xFF14161A),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "登录湖北工程学院教务系统，自动读取这学期的课表",
                        color = Color(0xFF6B7079),
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                Box(Modifier.fillMaxWidth().height(2.dp).background(Color(0xFFEDEFF3))) {
                    if (loading) {
                        LinearProgressIndicator(
                            Modifier.fillMaxWidth().height(2.dp),
                            color = Color(0xFF3A4A6B),
                            trackColor = Color.Transparent
                        )
                    }
                }
            }

            Box(Modifier.weight(1f)) {
                AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
            }

            if (phase == Phase.LOGIN) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFFF7F8FA))
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFF3FA47A)))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "登录后自动同步课表，全程不用你操作",
                        fontSize = 11.sp,
                        color = Color(0xFF6B7079)
                    )
                }
            }
        }

        when (phase) {
            Phase.DISCLAIMER -> DisclaimerScreen(
                onAgree = {
                    phase = Phase.SYNCING
                    submitted++
                },
                onBack = {
                    // 回登录页前把会话清干净，保证是一张空白登录表单
                    runCatching {
                        android.webkit.CookieManager.getInstance().removeAllCookies(null)
                        android.webkit.CookieManager.getInstance().flush()
                    }
                    phase = Phase.LOGIN
                    loading = true
                    webView.loadUrl(Jwglxt.LOGIN_URL)
                }
            )
            Phase.SYNCING -> ReadingScreen(step)
            Phase.FAILED -> Surface(Modifier.fillMaxSize(), color = Bg) {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("同步没成功", style = TTitle)
                    Spacer(Modifier.height(8.dp))
                    Text(message, style = TFoot, textAlign = TextAlign.Center, lineHeight = 20.sp)
                    Spacer(Modifier.height(26.dp))
                    PrimaryButton("重新同步") { submitted++ }
                    Spacer(Modifier.height(4.dp))
                    PlainButton("重新登录") {
                        phase = Phase.LOGIN
                        loading = true
                        webView.loadUrl(Jwglxt.LOGIN_URL)
                    }
                }
            }
            Phase.LOGIN -> Unit
        }
    }
}
