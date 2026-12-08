/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * 院系 / 专业两级选择：先选学院，再选该学院下的专业。
 */
package com.hbeu.timetable.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hbeu.timetable.data.Colleges

/** 从哪一行点进来的：点「院系」先看院系列表，点「专业」直接看专业列表。 */
enum class PickerEntry { COLLEGE, MAJOR }

/**
 * 两级选择：先选院系，再选该院系下的专业。
 *
 * [entry] 决定第一屏是哪一级：
 * - 从「院系」行进来：先看学院；选完学院（首次选、或者换了学院）自动进专业列表；
 *   如果选的还是原来那个学院，等于没改，直接关掉。
 * - 从「专业」行进来：直接看当前学院的专业列表，选完就结束，不再绕回院系。
 */
@Composable
fun CollegePickerDialog(
    entry: PickerEntry,
    initialCollege: String,
    initialMajor: String = "",
    onDismiss: () -> Unit,
    onPick: (college: String, major: String) -> Unit
) {
    val hasCollege = initialCollege.isNotBlank() && Colleges.majorsOf(initialCollege).isNotEmpty()
    val startStage = if (entry == PickerEntry.MAJOR && hasCollege) 1 else 0
    var stage by remember { mutableIntStateOf(startStage) }
    var college by remember { mutableStateOf(if (startStage == 1) initialCollege else "") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                // 导航栏：左边返回/取消，中间标题
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp)
                        .heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (stage == 1 && entry == PickerEntry.COLLEGE) {
                        BackButton("院系") { stage = 0 }
                        Spacer(Modifier.width(8.dp))
                    } else {
                        ToolbarTextButton("取消", onDismiss)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (stage == 0) "选择院系" else "选择专业",
                        Modifier.weight(1f),
                        style = THeadline,
                        textAlign = TextAlign.Start
                    )
                }

                Text(
                    if (stage == 0) {
                        "共 ${Colleges.names.size} 个学院 · 先选学院再选专业"
                    } else {
                        "$college · 共 ${Colleges.majorsOf(college).size} 个专业"
                    },
                    style = TFoot,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
                )

                // 两级之间左右滑动切换：往下一级推进从左进、回退从右进
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).weight(1f)) {
                    AnimatedContent(
                        targetState = stage,
                        transitionSpec = {
                            val forward = targetState > initialState
                            val enter: (Int) -> Int = if (forward) { w -> w / 3 } else { w -> -w / 3 }
                            val exit: (Int) -> Int = if (forward) { w -> -w / 3 } else { w -> w / 3 }
                            (slideInHorizontally(tween(Motion.Fast, easing = Motion.smoothOut), enter) +
                                fadeIn(tween(Motion.Fast))) togetherWith
                                (slideOutHorizontally(tween(Motion.Quick, easing = Motion.smoothOut), exit) +
                                    fadeOut(tween(Motion.Quick)))
                        },
                        label = "pickerStage"
                    ) { st ->
                        val rows: List<String> = if (st == 0) Colleges.names else Colleges.majorsOf(college)
                        GroupCard(Modifier.fillMaxSize()) {
                            LazyColumn(Modifier.fillMaxSize()) {
                                itemsIndexed(rows) { idx, item ->
                                    val isCurrent = if (st == 0) {
                                        item == initialCollege
                                    } else {
                                        item == initialMajor && college == initialCollege
                                    }
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .clickable {
                                                if (st == 0) {
                                                    // 从「院系」进来又选了原来那个学院：什么都没变，直接关
                                                    if (entry == PickerEntry.COLLEGE && item == initialCollege) {
                                                        onDismiss()
                                                    } else {
                                                        college = item
                                                        stage = 1
                                                    }
                                                } else {
                                                    onPick(college, item)
                                                }
                                            }
                                            .padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            item,
                                            fontSize = 15.sp,
                                            color = if (isCurrent) Tint else Ink,
                                            maxLines = 2,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        when {
                                            isCurrent -> Tick()
                                            st == 0 -> Chevron()
                                            else -> Spacer(Modifier.width(7.dp))
                                        }
                                    }
                                    if (idx != rows.lastIndex) GroupDivider(indent = 16.dp)
                                }
                            }
                        }
                    }
                }

                Text(
                    if (stage == 0) {
                        "列表按学院整理；选好学院后再挑专业。"
                    } else {
                        "找不到完全对口的专业，就选最接近的一个。"
                    },
                    style = TCap,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    }
}
