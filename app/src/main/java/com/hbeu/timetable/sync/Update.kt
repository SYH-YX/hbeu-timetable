/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：检查新版本、下载 APK、拉起系统安装器（更新走 GitHub Release 上的 version.json + APK，连不上时自动换镜像）。
 */
package com.hbeu.timetable.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** 远端 version.json 解析出来的一份版本信息 */
data class NewVersion(
    val code: Int,
    val name: String,
    val url: String,
    val size: Long,
    val sha256: String,
    val notes: String
)

object Update {

    /**
     * 版本清单地址。用 GitHub Release 的 latest 别名，永远指向最新一版，
     * 发新版只要建一个 Release 并把 version.json 一起传上去，App 不用改。
     */
    const val MANIFEST_URL =
        "https://github.com/SYH-YX/hbeu-timetable/releases/latest/download/version.json"

    /** 下载下来的 APK 放在 cacheDir/update/ 里 */
    private const val DIR = "update"

    private const val SP = "hbeu_update"
    private const val K_LAST = "lastCheck"
    private const val K_SKIP = "skipCode"

    /** 自动检查的间隔：一天一次 */
    private const val CHECK_GAP = 24 * 60 * 60 * 1000L

    val configured: Boolean get() = !MANIFEST_URL.contains("REPLACE_ME")

    fun currentCode(ctx: Context): Int = runCatching {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
    }.getOrDefault(0)

    fun currentName(ctx: Context): String = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    /** 上次检查超过一天了才自动查 */
    fun shouldAutoCheck(ctx: Context): Boolean {
        if (!configured) return false
        val last = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).getLong(K_LAST, 0L)
        return System.currentTimeMillis() - last > CHECK_GAP
    }

    private fun markChecked(ctx: Context) {
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
            .putLong(K_LAST, System.currentTimeMillis()).apply()
    }

    /** 用户点了「跳过这个版本」就不再多嘴，直到更新的版本出现 */
    fun skippedCode(ctx: Context): Int =
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).getInt(K_SKIP, 0)

    fun skip(ctx: Context, code: Int) {
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putInt(K_SKIP, code).apply()
    }

    /**
     * 国内网络经常连不上 github.com（尤其是校园网和移动数据），
     * 所以直连排第一，后面跟几个 GitHub 加速镜像，谁能用就用谁。
     */
    private val MIRRORS = listOf(
        "https://gh-proxy.com/",
        "https://ghfast.top/",
        "https://ghproxy.net/"
    )

    /** 清单地址挨个试：直连 → 镜像 */
    private fun manifestUrls(): List<String> = listOf(MANIFEST_URL) + MIRRORS.map { it + MANIFEST_URL }

    /** 下载地址同理：清单里的直链先试，连不上再套镜像前缀 */
    private fun downloadUrls(raw: String): List<String> =
        if (raw.startsWith("https://github.com/")) listOf(raw) + MIRRORS.map { it + raw }
        else listOf(raw)

    private fun readText(url: String): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 6000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "hbeu-timetable")
        }
        conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrNull()

    /** 拉清单；直连和镜像轮着试，谁先给出一份能解析的清单就用谁，全失败返回 null */
    suspend fun fetch(): NewVersion? = withContext(Dispatchers.IO) {
        for (u in manifestUrls()) {
            val v = readText(u)?.let { parse(it) }
            if (v != null) return@withContext v
        }
        null
    }

    fun parse(json: String): NewVersion? = runCatching {
        val o = JSONObject(json)
        val code = o.getInt("versionCode")
        val url = o.getString("url")
        if (code <= 0 || url.isBlank()) return@runCatching null
        NewVersion(
            code = code,
            name = o.optString("versionName"),
            url = url,
            size = o.optLong("size"),
            sha256 = o.optString("sha256"),
            notes = o.optString("notes")
        )
    }.getOrNull()

    /**
     * 下载到 cacheDir/update/，边下边回调百分比。
     * 有 sha256 就校验，对不上直接删掉当失败。
     */
    suspend fun download(
        ctx: Context,
        v: NewVersion,
        onProgress: (Int) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, DIR).apply { mkdirs() }
        // 换版本时先清掉旧的，免得缓存越攒越大
        dir.listFiles()?.forEach { if (it.name != "app-${v.code}.apk") it.delete() }
        val out = File(dir, "app-${v.code}.apk")
        for (u in downloadUrls(v.url)) {
            out.delete()
            onProgress(0)
            if (fetchTo(u, out, v, onProgress) && checkFile(out, v)) return@withContext out
        }
        out.delete()
        null
    }

    /** 单次下载，返回有没有把流读完（读完不代表文件对，还要 checkFile） */
    private fun fetchTo(
        url: String,
        out: File,
        v: NewVersion,
        onProgress: (Int) -> Unit
    ): Boolean = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 20000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "hbeu-timetable")
        }
        val total = if (v.size > 0) v.size else conn.contentLengthLong
        conn.inputStream.use { input ->
            out.outputStream().use { os ->
                val buf = ByteArray(64 * 1024)
                var read = 0L
                var lastPct = -1
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    os.write(buf, 0, n)
                    read += n
                    if (total > 0) {
                        val pct = (read * 100 / total).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
            }
        }
        true
    }.getOrDefault(false)

    /** 字节数和 sha256 都对上才算下好了 */
    private fun checkFile(f: File, v: NewVersion): Boolean {
        if (f.length() <= 0) return false
        if (v.size > 0 && f.length() != v.size) return false
        if (v.sha256.isNotBlank() && !sha256(f).equals(v.sha256, ignoreCase = true)) return false
        return true
    }

    private fun sha256(f: File): String = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    /** 8.0 起要在系统里单独允许「安装未知应用」，没授权的话先送用户去开 */
    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallSettings(ctx: Context) {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    /** 把 APK 交给系统安装器；用户还要在系统弹窗里点一次「安装」 */
    fun install(ctx: Context, apk: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        true
    }.getOrDefault(false)

    /** 检查完记一笔，自动检查的节流用 */
    fun touch(ctx: Context) = markChecked(ctx)
}
