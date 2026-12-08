/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * 同步过程中的全屏加载页。
 */
package com.hbeu.timetable.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

private val STEP_TITLES = listOf("正在登录教务", "正在读取课表", "正在整理课程")

private val LoadPaper = Color(0xFFFDFCF9)
private val LoadInk = Color(0xFF1B2334)
private val LoadInk2 = Color(0xFF6B7079)
private val LoadRule = Color(0xFFE7E9EE)

/**
 * 全屏“正在读取课表”页：等待的时候，中间是一张正在一格一格亮起来的课表网格。
 */
@Composable
fun ReadingScreen(step: Int) {
    val loop = rememberInfiniteTransition(label = "sync")
    val phase by loop.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val breathe by loop.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(780, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe"
    )

    Surface(Modifier.fillMaxSize(), color = LoadPaper) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(1f))

            // 课表网格：4 列 × 3 行，按对角线依次亮起
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(3) { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        repeat(4) { c ->
                            val idx = r * 4 + c
                            val wave = (phase + idx * 0.085f) % 1f
                            val alpha = 0.08f + 0.30f * sin(PI * wave).toFloat()
                            Box(
                                Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(LoadInk.copy(alpha = alpha))
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(36.dp))
            Text(
                STEP_TITLES.getOrElse(step) { STEP_TITLES.last() },
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = LoadInk,
                letterSpacing = 0.3.sp
            )
            Spacer(Modifier.height(7.dp))
            Text(
                "第 ${step + 1} / 3 步 · 一般 10–20 秒",
                fontSize = 10.5.sp,
                color = LoadInk2.copy(alpha = 0.7f),
                letterSpacing = 0.2.sp
            )
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(3) { i ->
                    Box(
                        Modifier
                            .width(if (i == step) 24.dp else 12.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                when {
                                    i < step -> LoadInk.copy(alpha = 0.5f)
                                    i == step -> LoadInk.copy(alpha = breathe)
                                    else -> LoadRule
                                }
                            )
                    )
                }
            }

            Spacer(Modifier.weight(1f))
            Text(
                "第一次使用从教务同步一次，之后打开就是课表",
                fontSize = 10.sp,
                color = LoadInk2.copy(alpha = 0.55f),
                modifier = Modifier.padding(bottom = 30.dp)
            )
        }
    }
}
