/*
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：周条天气后面那行滚动小字的文案池（按时间段 + 天气 + 今天有没有课来挑）
 */
package com.hbeu.timetable.ui

import com.hbeu.timetable.data.Sessions
import com.hbeu.timetable.sync.Weather

/** 一行小字：warn = true 时用警示色（雨雪提醒） */
data class Phrase(val text: String, val warn: Boolean = false)

/** 一天分五段，文案跟着走 */
enum class Slot { DAWN, MORNING, NOON, AFTERNOON, EVENING }

object Phrases {

    fun slotOf(minute: Int): Slot = when {
        minute < 5 * 60 -> Slot.DAWN
        minute < 11 * 60 -> Slot.MORNING
        minute < 14 * 60 -> Slot.NOON
        minute < 18 * 60 -> Slot.AFTERNOON
        minute < 23 * 60 -> Slot.EVENING
        else -> Slot.DAWN
    }

    /** 同一段一天之内的变化：按「今天是第几天」挑一个，不至于每次打开都是同一句 */
    private fun pick(list: List<String>, seed: Int): String =
        if (list.isEmpty()) "" else list[Math.floorMod(seed, list.size)]

    fun pool(
        kind: Weather.Kind,
        temp: Int?,
        hasClass: Boolean,
        weekend: Boolean,
        hint: String,
        slot: Slot,
        seed: Int,
        name: String = "",
        majorLines: List<String> = emptyList(),
        collegeLines: List<String> = emptyList(),
        phaseLines: List<String> = emptyList()
    ): List<Phrase> {
        val out = ArrayList<Phrase>(16)
        if (hint.isNotBlank()) out += Phrase(hint, warn = true)

        // 1. 天气 + 时间段的组合，有的说得更具体
        val weatherLine = weatherLine(kind, slot, seed)
        if (weatherLine.isNotBlank()) out += Phrase(weatherLine)

        // 2. 冷热提醒
        when {
            temp != null && temp <= 5 -> out += Phrase("今天冷，出门加一件")
            temp != null && temp >= 30 -> out += Phrase("热，记得带瓶水")
            temp != null && temp in 6..10 -> out += Phrase("有点凉，外套别嫌沉")
        }

        // 3. 本专业那几句（一轮全排上），再轮到同院系共享的
        majorLines.forEach { out += Phrase(it) }
        collegeLines.forEach { out += Phrase(it) }

        // 4. 开学 / 期末各挑一句
        if (phaseLines.isNotEmpty()) out += Phrase(pick(phaseLines, seed + 11))

        // 5. 健康提醒：只挑和当下天气、当下时间都对得上的，晴天不会让你带伞
        healthLines(kind, temp, slot, seed).forEach { out += Phrase(it) }

        // 5.5 夜里、吃饭、用眼这类提醒，挑一句带上名字
        nameLines(name, slot, seed).forEach { out += Phrase(it) }

        // 6. 没填院系专业的，偶尔提一句去填
        if (majorLines.isEmpty() && collegeLines.isEmpty() && seed % 3 == 0) {
            out += Phrase("点顶栏填院系专业，文案会变")
        }

        // 6. 这个点适合干什么
        val slotLine = pick(slotLines(slot, hasClass, weekend), seed + 3)
        if (slotLine.isNotBlank()) out += Phrase(slotLine)

        // 7. 今天的状态收尾
        val dayLine = pick(dayLines(hasClass, weekend), seed + 7)
        if (dayLine.isNotBlank()) out += Phrase(dayLine)

        return out.distinctBy { it.text }
    }

    /**
     * 健康和作息提醒：分两半——
     * 一半跟天气挂钩（只在对应天气/温度才出，晴天绝不会让你带伞）；
     * 一半跟时间段挂钩（中午不会说别熬夜，深夜不会说去晒太阳）。
     */
    private fun healthLines(kind: Weather.Kind, temp: Int?, slot: Slot, seed: Int): List<String> {
        val out = ArrayList<String>(2)

        // 天气那一半：只说这个天气下该做的事
        val weatherPoint: List<String> = when (kind) {
            Weather.Kind.RAIN -> listOf("鞋湿了回宿舍换掉", "淋了雨先擦干头发")
            Weather.Kind.THUNDER -> listOf("打雷时别在阳台站着", "雷雨天电器拔了插头")
            Weather.Kind.SNOW -> listOf("雪天小步走，别手插兜", "路滑的时候慢半拍")
            Weather.Kind.FOG -> listOf("雾天出门戴个口罩", "雾大就走慢一点")
            Weather.Kind.SUN -> when (slot) {
                Slot.MORNING -> listOf("太阳好，晒五分钟也不亏", "早上太阳不毒，走两步")
                Slot.NOON -> listOf("晴天中午别在太阳下站", "太阳大，伞用来遮阳")
                Slot.AFTERNOON -> listOf("天晴，出去走十分钟", "下午光好，眼睛歇一歇")
                Slot.EVENING -> listOf("天晴，晚上开窗换换气")
                Slot.DAWN -> listOf("天晴，睡前开窗透透气")
            }
            Weather.Kind.CLOUD_SUN -> listOf("云一散就晒，注意防晒")
            Weather.Kind.CLOUD -> listOf("天闷就多喝两口水")
            Weather.Kind.NONE -> emptyList()
        }
        // 温度那一半：冷热也决定提醒什么
        val tempPoint: List<String> = when {
            temp == null -> emptyList()
            temp <= 5 -> listOf("脖子和脚踝别漏风", "冷就多穿，别逞强")
            temp in 6..10 -> listOf("早晚凉，外套随身带")
            temp >= 30 -> listOf("渴之前先喝一口水", "空调别对着人吹")
            else -> emptyList()
        }
        val point = (weatherPoint + tempPoint).ifEmpty {
            // 天气平和、温度也正常，就说一句最普通的
            listOf("今天天气平，出去走走也好", "不冷不热，正好做点事")
        }
        out += pick(point, seed + 13)

        // 时间段那一半：只在这个点说得通的话
        val slotPoint = when (slot) {
            Slot.MORNING -> listOf("别空着肚子去上早课", "早饭吃一口，比多睡十分钟值")
            Slot.NOON -> listOf("吃完走两百步再坐下", "午睡别超过二十分钟")
            Slot.AFTERNOON -> listOf("坐一小时就起来走两步", "眼睛看远处，二十秒")
            Slot.EVENING -> listOf("晚饭别拖到九点以后", "晚上少喝浓茶和咖啡")
            Slot.DAWN -> listOf("这个点还没睡，明天会难受", "放下手机，先闭眼十分钟")
        }
        out += pick(slotPoint, seed + 17)

        return out
    }

    /**
     * 带名字的那一句：只挂到作息、吃饭、用眼这几类提醒上，每个时段挑一句。
     * 名字空着就返回空列表——一句都不生成，所以不会出现「，早点睡」这种前面空一块的标点。
     */
    private fun nameLines(name: String, slot: Slot, seed: Int): List<String> {
        val n = name.trim()
        if (n.isEmpty()) return emptyList()
        val lines: List<String> = when (slot) {
            Slot.DAWN -> listOf(
                "$n，放下手机，先闭眼十分钟",
                "该睡了，$n",
                "$n，明天还有课，别硬撑"
            )
            Slot.MORNING -> listOf(
                "$n，早饭别省，吃一口再走",
                "早上好，$n，今天慢慢来"
            )
            Slot.NOON -> listOf(
                "$n，吃完走两百步再坐下",
                "午睡别超过二十分钟，$n"
            )
            Slot.AFTERNOON -> listOf(
                "$n，眼睛看远处，二十秒",
                "坐一小时就起来走两步，$n"
            )
            Slot.EVENING -> listOf(
                "$n，晚饭别拖到九点以后",
                "早点睡，$n",
                "$n，今晚少喝浓茶"
            )
        }
        return lines.filter { it.isNotBlank() }.let { listOf(pick(it, seed + 23)) }
    }

    private fun weatherLine(kind: Weather.Kind, slot: Slot, seed: Int): String = when (kind) {
        Weather.Kind.THUNDER -> pick(listOf(
            "有雷，别在树下等雨",
            "打雷了，伞收着走"
        ), seed)
        Weather.Kind.SNOW -> pick(listOf(
            "下雪了，路上走慢点",
            "雪天路滑，鞋底留点神"
        ), seed)
        Weather.Kind.RAIN -> when (slot) {
            Slot.MORNING -> pick(listOf("早上下雨，伞放包里", "出门带伞，路上别跑"), seed)
            Slot.NOON -> pick(listOf("中午雨还没停，饭别拖太晚", "雨天食堂人多，早去一会儿"), seed)
            Slot.AFTERNOON -> pick(listOf("下午有雨，伞别忘了", "雨一直下，回去路上慢点"), seed)
            Slot.EVENING -> pick(listOf("晚上有雨，早点回宿舍", "夜里雨凉，回去加件衣服"), seed)
            Slot.DAWN -> "还在下雨，别急着出门"
        }
        Weather.Kind.FOG -> "起雾了，出门早点走"
        Weather.Kind.SUN -> when (slot) {
            Slot.MORNING -> pick(listOf("早上有太阳，趁着去教室", "晴天，把书翻到下一页"), seed)
            Slot.NOON -> pick(listOf("中午太阳好，吃完走两步", "晒会儿太阳，下午不犯困"), seed)
            Slot.AFTERNOON -> pick(listOf("下午光线好，适合啃难的", "天晴，窗户开一点"), seed)
            Slot.EVENING -> pick(listOf("天晴，晚风正好", "晚上天干净，抬头看看"), seed)
            Slot.DAWN -> "天还没亮，再睡一会儿"
        }
        Weather.Kind.CLOUD_SUN -> "云散开了，今天也学得进去"
        Weather.Kind.CLOUD -> when (slot) {
            Slot.MORNING -> "天阴着，教室里反而安静"
            Slot.EVENING -> "云压着，晚上早点回去"
            else -> "天有点闷，坐下来就静了"
        }
        Weather.Kind.NONE -> ""
    }

    private fun slotLines(slot: Slot, hasClass: Boolean, weekend: Boolean): List<String> = when (slot) {
        Slot.MORNING -> if (weekend) listOf(
            "周末的早上，慢一点也没关系",
            "睡够了再起，今天不急"
        ) else listOf(
            "早上脑子最清，难的先做",
            "第一节别踩点，早点出门",
            "早晨这一小时，抵下午三小时"
        )
        Slot.NOON -> if (weekend) listOf(
            "周末中午，吃顿像样的",
            "吃完出去走走，别直接躺下"
        ) else if (hasClass) listOf(
            "吃完走一走，下午还有课",
            "中午眯二十分钟，下午不一样",
            "饭别吃太撑，下午会困"
        ) else listOf(
            "中午空着，吃点好的",
            "午后的时间，晒晒太阳也好"
        )
        Slot.AFTERNOON -> if (hasClass) listOf(
            "下午最容易困，坐前面点",
            "这一节撑过去，今天就轻了",
            "困了就站起来，喝口水"
        ) else listOf(
            "下午没课，做点自己想做的",
            "这个点适合把拖了很久的事做完"
        )
        Slot.EVENING -> if (hasClass) listOf(
            "晚上的课，上完就自由了",
            "晚课容易走神，笔记记两行就够"
        ) else listOf(
            "今天到这儿，剩下的明天再说",
            "晚上把今天的笔记翻一遍",
            "夜里安静，适合写点东西"
        )
        Slot.DAWN -> listOf(
            "这个点该睡了，明天还有课",
            "太晚了，明早起来再看"
        )
    }

    private fun dayLines(hasClass: Boolean, weekend: Boolean): List<String> = when {
        weekend -> listOf(
            "周末，出去走走，别窝一天",
            "吃顿好的，犒劳一下自己",
            "周末出去晒晒太阳，别在屋里待一天",
            "今天不赶课，慢慢来也没事",
            "把攒了一周的衣服洗了，心里也清爽",
            "有空给家里打个电话",
            "周末的图书馆，人少座多"
        )
        hasClass -> listOf(
            "一节课一节课来，总能上完",
            "上完这几节，今天就轻了",
            "今天有课，也有能喘气的空"
        )
        else -> listOf(
            "今天没课，睡到自然醒也行",
            "空出来的时间，也归你",
            "没课的一天，别全用来补觉"
        )
    }
}
