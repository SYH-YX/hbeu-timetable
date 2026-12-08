/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * 设计系统：一套「纸 + 墨 + 系统蓝」的克制配色，排版走 iOS 的层级
 * （LargeTitle / Headline / Body / Footnote / Caption），控件最小 44dp 触控区。
 * 课表网格有自己的纸色与课程色，这里只服务它之外的界面。
 */
package com.hbeu.timetable.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas

// —— 色板 ——
val Bg = Color(0xFFF3F2ED)          // 分组背景（暖纸灰）
val CardBg = Color(0xFFFFFFFF)      // 卡片
val Ink = Color(0xFF14161A)         // 主文字
val Ink2 = Color(0xFF6C7178)        // 次文字
val Ink3 = Color(0xFFA0A4AA)        // 三级/占位
val Sep = Color(0xFFE6E5DE)         // 分隔线
val Tint = Color(0xFF0A7AFF)        // 唯一的交互色（系统蓝）
val TintSoft = Color(0xFFE8F1FF)    // 选中态底
val Danger = Color(0xFFC8443C)

// —— 字号 ——
val TTitle = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, color = Ink, letterSpacing = (-0.2).sp)
val THeadline = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = Ink)
val TBody = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = Ink)
val TSub = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, color = Ink2)
val TFoot = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, color = Ink2)
val TCap = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, color = Ink3)

/** 44dp 触控区里的一枚小箭头 */
@Composable
fun Chevron(color: Color = Ink3, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 7.dp, height = 12.dp)) {
        val w = size.width
        val h = size.height
        drawLine(color, Offset(w * 0.18f, h * 0.14f), Offset(w * 0.78f, h * 0.5f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.78f, h * 0.5f), Offset(w * 0.18f, h * 0.86f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** 选中态的对勾 */
@Composable
fun Tick(color: Color = Tint, modifier: Modifier = Modifier) {
    Canvas(modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        drawLine(color, Offset(w * 0.12f, h * 0.52f), Offset(w * 0.40f, h * 0.80f), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.40f, h * 0.80f), Offset(w * 0.90f, h * 0.20f), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** 下拉小箭头（比 Chevron 更钝，用于「学期 ▾」这类筛选） */
@Composable
fun Caret(color: Color = Tint, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 9.dp, height = 5.dp)) {
        val w = size.width
        val h = size.height
        drawLine(color, Offset(0f, 0f), Offset(w / 2, h), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, Offset(w / 2, h), Offset(w, 0f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** 分组卡片：白底、14dp 圆角、一条极淡的描边 */
@Composable
fun GroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardBg),
        content = content
    )
}

/** 卡片里从 16dp 处起的分隔线（左侧留出文字缩进） */
@Composable
fun GroupDivider(indent: Dp = 16.dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = indent)
            .height(1.dp)
            .background(Sep)
    )
}

/** 一行表单/列表：标题 + 可选副标题 + 右侧内容，最小 52dp 高 */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    titleColor: Color = Ink,
    titleWeight: FontWeight = FontWeight.Normal,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    leading: (@Composable () -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    onClick: (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = titleWeight,
                color = if (enabled) titleColor else titleColor.copy(alpha = 0.35f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = TFoot, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

/** 主按钮：50dp 高、14dp 圆角、系统蓝底白字 */
@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) Tint else Tint.copy(alpha = 0.35f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

/** 次要操作：只有字的按钮，44dp 触控区 */
@Composable
fun PlainButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Ink2,
    onClick: () -> Unit
) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = color)
    }
}

/** 顶栏右侧的动作文字按钮（如「完成」） */
@Composable
fun ToolbarTextButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Tint)
    }
}

/** 面板顶部的小横条 */
@Composable
fun SheetGrabber() {
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(width = 36.dp, height = 5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Ink.copy(alpha = 0.16f))
        )
    }
}

/** 面板头：标题 + 说明 + 右侧可选动作 */
@Composable
fun SheetHeader(
    title: String,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TTitle)
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, style = TFoot)
            }
        }
        action?.invoke()
    }
}

/** 顶栏的一块留白，避免标题贴边 */
@Composable
fun HSpacer(w: Dp) = Spacer(Modifier.width(w))

/** 分组小标题：「基本信息」「院系与专业」 */
@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = Ink3,
        letterSpacing = 0.6.sp,
        modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp)
    )
}

/** 顶栏左侧的返回：箭头 + 文字 */
@Composable
fun BackButton(text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(width = 8.dp, height = 14.dp)) {
            val w = size.width
            val h = size.height
            drawLine(Tint, Offset(w * 0.85f, h * 0.10f), Offset(w * 0.15f, h * 0.5f), 1.9.dp.toPx(), StrokeCap.Round)
            drawLine(Tint, Offset(w * 0.15f, h * 0.5f), Offset(w * 0.85f, h * 0.90f), 1.9.dp.toPx(), StrokeCap.Round)
        }
        Spacer(Modifier.width(4.dp))
        Text(text, fontSize = 16.sp, color = Tint)
    }
}

/**
 * 动效刻度：取值和 transitions.dev 的 motion token 一一对应（单位毫秒）。
 * 全 App 只用这一套时长和曲线，改起来一处生效。
 */
object Motion {
    /** 逐个错开 40ms */
    const val Stagger = 40

    /** 路径延迟、抖动分段 80ms */
    const val Micro = 80

    /** 关闭、文字替换 150ms */
    const val Quick = 150

    /** 打开、页面切换、图标替换 250ms */
    const val Fast = 250

    /** 面板收起 350ms */
    const val Medium = 350

    /** 面板展开、内容浮现 400ms */
    const val Slow = 400

    /** modal / dropdown / 面板开合，位置变化 */
    val smoothOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** 图标替换、文字替换 */
    val easeInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

    /** 徽标弹出这类要回弹的 */
    val bounce = CubicBezierEasing(0.34f, 1.36f, 0.64f, 1f)

    /** modal 打开时的起始缩放 */
    const val ScaleModal = 0.96f
}
