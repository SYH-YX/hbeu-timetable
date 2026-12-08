/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * 首次使用前的免责声明页：只讲清楚账号密码去哪儿了，用户点了才继续同步。
 */
package com.hbeu.timetable.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DisclaimerScreen(onAgree: () -> Unit, onBack: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(52.dp))

            Box(
                Modifier.size(56.dp).clip(CircleShape).background(TintSoft),
                contentAlignment = Alignment.Center
            ) {
                Text("\uD83D\uDD12", fontSize = 24.sp)
            }

            Spacer(Modifier.height(18.dp))
            Text("关于你的账号密码", style = TTitle)
            Spacer(Modifier.height(6.dp))
            Text("同步开始前，花十秒看一下", style = TFoot)

            Spacer(Modifier.height(22.dp))

            GroupCard {
                Point(
                    "只用来登录",
                    "账号和密码只提交给学校的教务系统（219.138.200.19），用来换一张登录凭证。"
                )
                GroupDivider()
                Point(
                    "不会保存密码",
                    "App 不存你的密码，也不会把它发到任何别的服务器；密码只在这次登录用一次。"
                )
                GroupDivider()
                Point(
                    "数据只在这台手机",
                    "课表存在手机本地，没有注册、没有云端，别人看不到你的课表。"
                )
                GroupDivider()
                Point(
                    "随时可以清掉",
                    "卸载 App，或者到系统设置里「清除应用数据」，本地记录就没了。"
                )
                GroupDivider()
                Point(
                    "名字没出现，再导入一次",
                    "顶栏的姓名是从课表页表头读的，表头还没加载完就可能读不到。回课表点右上角「重新导入」再抓一次就能补上；还是空的话，点顶栏自己填。"
                )
            }

            Spacer(Modifier.height(26.dp))

            PrimaryButton("我知道了，开始同步", onClick = onAgree)
            Spacer(Modifier.height(4.dp))
            PlainButton("返回重新输入", onClick = onBack)

            Spacer(Modifier.height(36.dp))
        }
    }
}

@Composable
private fun Point(title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(4.dp))
        Text(body, fontSize = 13.sp, lineHeight = 19.sp, color = Ink2)
    }
}
