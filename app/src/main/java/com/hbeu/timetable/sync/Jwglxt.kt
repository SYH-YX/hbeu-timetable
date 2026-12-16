/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * 正方教务系统的地址与页面解析：登录后把课表 DOM 抓成课程列表。
 */
package com.hbeu.timetable.sync

import com.hbeu.timetable.data.Course
import org.json.JSONObject
import org.json.JSONTokener

/**
 * 正方教务（湖北工程学院 V-9.0）课表抓取。
 *
 * 页面是 JS 渲染的，直接下载 HTML 拿到的是空壳，所以必须在 WebView 里已经渲染好的 DOM 上取值：
 * 注入 [CAPTURE_JS] → 返回 JSON 字符串 → Kotlin 侧只做周次展开。
 */
object Jwglxt {

    const val HOST = "219.138.200.19"
    const val LOGIN_URL = "http://219.138.200.19/jwglxt/xtgl/login_slogin.html"

    /**
     * layout=default 是关键：正方只在这个参数存在时才渲染完整页面（导航条 + CSS + 标签页），
     * 不带它返回的是没有样式的裸内容片段，标签页和表格都不会出现。
     */
    const val KB_URL = "http://219.138.200.19/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N2151&layout=default"

    /** 电脑端 UA：让学校按桌面版返回页面，DOM 结构才和样本一致 */
    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    /**
     * 抓取前先准备：如果表格还没渲染，就点一下「学期课表」标签把它切出来。
     * 页面用 bootstrap tab，点 <a> 会触发 ajax 渲染。
     */
    val PREPARE_JS = """
(function(){
  try{
    var grid = document.getElementById('kbgrid_table_0');
    if (grid && grid.querySelector('td[id] span.title')) return 'ready:' + document.querySelectorAll('#kbgrid_table_0 td[id] span.title').length;
    var all = document.querySelectorAll('a,li,span,button');
    for (var i=0;i<all.length;i++){
      var el = all[i];
      var t = (el.textContent||'').replace(/\s+/g,'');
      if (t === '学期课表') {
        var target = el;
        if (el.tagName === 'SPAN' && el.parentElement && el.parentElement.tagName === 'A') target = el.parentElement;
        target.click();
        return 'clicked';
      }
    }
    return 'notab';
  }catch(e){ return 'err:' + e; }
})()
""".trimIndent()

    /**
     * 在课表页执行：遍历 table#kbgrid_table_0 里带 id="日-节" 的格子，
     * 按 rowspan 算连堂，按 "节/周" 切分同格内的多段课程。
     */
    val CAPTURE_JS = """
(function(){
  try{
    var t = document.getElementById('kbgrid_table_0')
         || document.querySelector('table.timetable1');
    if(!t){ return JSON.stringify({ok:false,reason:'当前页面没找到课表表格，请先进入「课表查询」页面'}); }
    var items = [];
    var sawZw = false;
    var tds = t.querySelectorAll('td[id]');
    for (var i=0;i<tds.length;i++){
      var td = tds[i];
      var m = /^(\d+)-(\d+)$/.exec(td.id || '');
      if(!m) continue;
      // 一个格子里可能塞了不止一门课：每门课是一个 div.timetable_con，
      // 各自带自己的课程名和字段（同一格单双周两门不同的课就是这样渲染的）。
      // 只取 td 里第一个 span.title 会把后面的课名丢掉、字段全并到第一门上。
      var blocks = td.querySelectorAll('.timetable_con');
      if (blocks.length === 0) blocks = [td];
      for (var b=0;b<blocks.length;b++){
        var box = blocks[b];
        var titleEl = box.querySelector('span.title');
        if(!titleEl) continue;
        var name = (titleEl.textContent || '').replace(/\s+/g,' ').trim();
        if(!name) continue;
        var segs = [], cur = null;
        var ps = box.querySelectorAll('p');
        for (var j=0;j<ps.length;j++){
          var p = ps[j];
          var sp = p.querySelector('span[title]');
          var key = sp ? (sp.getAttribute('title')||'').replace(/\s/g,'') : '';
          var val = (p.textContent||'').replace(/\s+/g,' ').trim();
          if(key === '节/周'){
            sawZw = true;
            cur = {zw: val, room:'', teacher:''};
            segs.push(cur);
          } else if(cur){
            if(key === '上课地点') cur.room = val;
            else if(key === '教师') cur.teacher = val;
          }
        }
        if(segs.length === 0){ segs.push({zw:'', room:'', teacher:''}); }
        items.push({
          day: parseInt(m[1],10),
          start: parseInt(m[2],10),
          span: parseInt(td.getAttribute('rowspan')||'1',10),
          name: name,
          segs: segs
        });
      }
    }
    if(items.length === 0){ return JSON.stringify({ok:false,reason:'课表还没加载出来，等表格出现后再点「抓取」'}); }
    if(!sawZw){ return JSON.stringify({ok:false,reason:'现在显示的是「周课表」，请先点上面的「学期课表」标签，表格出来后再抓取'}); }
    // 列表版（#kblist_table）是另一个来源：每门课一行，字段是纯文字。
    // 格子版和列表版互相补漏——任意一边漏画了某门课，另一边还能补上。
    var list = [];
    var lt = document.getElementById('kblist_table');
    if (lt) {
      var bodies = lt.querySelectorAll('tbody');
      for (var bi = 0; bi < bodies.length; bi++) {
        var tb = bodies[bi];
        var curDay = 0, curStart = 0, curEnd = 0;
        var tm = /^xq_(\d+)$/.exec(tb.id || '');
        if (tm) curDay = parseInt(tm[1], 10);
        var trs = tb.querySelectorAll('tr');
        for (var ri = 0; ri < trs.length; ri++) {
          var tr = trs[ri];
          var jc = tr.querySelector('td[id^="jc_"]');
          if (jc) {
            var jm = /^jc_(\d+)-(\d+)-(\d+)$/.exec(jc.id || '');
            if (jm) {
              curDay = parseInt(jm[1], 10);
              curStart = parseInt(jm[2], 10);
              curEnd = parseInt(jm[3], 10);
            }
          }
          if (!curDay || !curStart || !curEnd) continue;
          var cells = tr.querySelectorAll('td');
          var info = '';
          for (var ci = 0; ci < cells.length; ci++) {
            var ct = (cells[ci].textContent || '').replace(/\s+/g, ' ').trim();
            if (ct.length > info.length) info = ct;
          }
          if (info.indexOf('周数') < 0) continue;
          list.push({day: curDay, start: curStart, end: curEnd, text: info});
        }
      }
    }
    var headEl = document.querySelector('.timetable_title');
    var title = headEl ? (headEl.textContent || '') : '';
    if (title.indexOf('的课表') < 0) {
      // 兜底：有的模板表头类名不一样，直接在整页文本里找「XXX的课表」「学号：xxx」
      var bodyTxt = (document.body && document.body.innerText) ? document.body.innerText : '';
      var m1 = bodyTxt.match(/[^\n]{0,12}的课表/);
      var m2 = bodyTxt.match(/学号\s*[:：]\s*[0-9A-Za-z]+/);
      var m3 = bodyTxt.match(/\d{4}\s*[-—~]\s*\d{4}\s*学年\s*第\s*[一二三四1-4]\s*学期/);
      var frag = m1 ? m1[0] : '';
      frag = frag.replace(/^[\s\S]*(学期|学年)/, '');
      title = (m3 ? m3[0] + ' ' : '') + frag + (m2 ? ' ' + m2[0] : '');
    }
    return JSON.stringify({ok:true, items: items, list: list, title: title.replace(/\s+/g,' ').trim()});
  }catch(e){
    return JSON.stringify({ok:false, reason: '脚本异常: ' + ('' + e)});
  }
})()
""".trimIndent()

    /**
     * 课表页表头就是这个结构（来自 kbcx_sample.html）：
     *   <div class="timetable_title">
     *     <h6 class="pull-left">2026-2027学年第1学期</h6>史宇浩的课表
     *     <h6 class="pull-right">　学号：000000000000</h6>
     *   </div>
     * 姓名和学号都在这里，比去猜别的页面靠谱得多。
     */
    fun titleOf(raw: String): String =
        runCatching { JSONObject(raw).optString("title") }.getOrDefault("")

    private val xhRe = Regex("""学号\s*[:：]\s*([0-9A-Za-z]+)""")

    private val nameJunk = Regex("""^(第\s*[一二三四1234]\s*学期?|[一二三四1234]\s*学期|学期|学年|年度|年|级)""")
    private val nameBad = listOf(
        "课表", "学期", "学年", "教务", "学生", "教师", "学院", "专业",
        "首页", "应用", "我的", "更多", "登录", "退出", "查询", "通知", "公告"
    )

    /**
     * "2026-2027学年第1学期史宇浩的课表" → 史宇浩
     *
     * 名字有 2 个字也有 4 个字，前面还紧挨着「学年学期」，
     * 所以不能按固定长度往前截：先从「的课表」往左取一段汉字，
     * 再把「第1学期 / 一学期 / 学年 / 年」一层层削掉，最后落在 2-4 个字上。
     */
    fun nameOf(title: String): String? {
        val idx = title.indexOf("的课表")
        if (idx <= 0) return null
        val sb = StringBuilder()
        var i = idx - 1
        while (i >= 0 && sb.length < 8 && title[i] in '一'..'龥') {
            sb.append(title[i]); i--
        }
        var s = sb.reverse().toString()
        var guard = 0
        while (guard++ < 6) {
            val m = nameJunk.find(s) ?: break
            s = s.removeRange(m.range)
        }
        s = s.trim()
        if (s.length > 4) s = s.takeLast(4)
        return s.takeIf { it.length in 2..4 && nameBad.none(it::contains) }
    }

    /** "…学号：000000000000…" → 000000000000 */
    fun xhOf(title: String): String = xhRe.find(title)?.groupValues?.get(1) ?: ""

    /**
     * 表头里带着学年学期：「2026-2027学年第1学期」，直接抠出来，不用再让用户选。
     */
    private val yqRe = Regex("""(\d{4}-\d{4})\s*学年\s*第\s*([一二三123])\s*学期""")

    fun yearTermOf(title: String): Pair<String, Int>? {
        val m = yqRe.find(title) ?: return null
        val year = m.groupValues[1]
        val term = when (m.groupValues[2]) {
            "一", "1" -> 1
            "二", "2" -> 2
            "三", "3" -> 0 // 小学期就不要了
            else -> 0
        }
        if (term == 0) return null
        return year to term
    }

    /**
     * 「学期课表」这张页面上的学年/学期下拉：value 分别是起始年（2026）和 3 / 12 / 16
     * （1、2、3 学期）。把它掰到指定学期，页面会自己重新拉一遍这张表。
     */
    fun switchTermJs(year: String, term: Int): String {
        val y = year.trim().substringBefore("-").ifEmpty { year.trim() }
        val q = if (term == 2) "12" else "3"
        return """
(function(){
  try{
    var f = document.querySelector('select[name="xnm"]');
    var g = document.querySelector('select[name="xqm"]');
    if (!f || !g) return JSON.stringify({ok:false, why:'no-select'});
    function set(el, v){
      el.value = v;
      if (window.jQuery) { jQuery(el).val(v).trigger('change'); }
      else { el.dispatchEvent(new Event('change', {bubbles:true})); }
      return el.value == v;
    }
    var a = set(f, "$y"), b = set(g, "$q");
    // 有的版本改了学年学期不会自己刷新，还得点一下「查询」
    try{
      var bs = document.querySelectorAll('button, a, input[type="button"]');
      for (var i = 0; i < bs.length; i++){
        var txt = ((bs[i].innerText || bs[i].value || '') + '').replace(/\s+/g, '');
        if (txt === '查询' || txt === '搜索'){ bs[i].click(); break; }
      }
    }catch(e2){}
    return JSON.stringify({ok: a && b, y: f.value, q: g.value});
  }catch(e){ return JSON.stringify({ok:false, why:'' + e}); }
})()
""".trimIndent()
    }

    /**
     * 登录后落在移动门户首页，右上角（蓝色标题栏里、头像左边）就是学生姓名。
     * 模板结构各版本不一样，所以不按 class 找，按「位置」找：
     * 视口顶部 20% 以内、右半边、内容正好 2-4 个汉字的叶子节点。
     */
    val NAME_JS = """
(function(){
  try{
    var W = window.innerWidth || 360, H = window.innerHeight || 640;
    var re = /^[\u4e00-\u9fa5]{2,4}$/;
    var bad = /^(教务系统|正方|首页|应用|我的|通知公告|消息提醒|更多|登录|退出|返回|学生|教师|课表|设置|服务|资产|日历)$/;
    var els = document.getElementsByTagName('*');
    var best = '', bestScore = 1e18;
    for (var i = 0; i < els.length; i++){
      var el = els[i];
      if (el.childElementCount) continue;
      var t = (el.textContent || '').replace(/\s+/g, '').trim();
      if (!re.test(t) || bad.test(t)) continue;
      var r = el.getBoundingClientRect();
      if (r.width <= 0 || r.height <= 0) continue;
      if (r.top > H * 0.20 || r.left < W * 0.42) continue;
      var score = Math.abs(r.left - W * 0.80) + Math.abs(r.top - H * 0.05) * 0.5;
      if (score < bestScore){ bestScore = score; best = t; }
    }
    return JSON.stringify({name: best});
  }catch(e){ return JSON.stringify({name:''}); }
})()
""".trimIndent()

    fun parseName(raw: String): String {
        val o = runCatching { JSONObject(unwrap(raw)) }.getOrNull() ?: return ""
        val n = o.optString("name").trim()
        return if (n.length in 2..4) n else ""
    }

    /** evaluateJavascript 的回调结果是「JSON 编码过的字符串」，这里是拆包 */
    fun unwrap(escaped: String?): String {
        if (escaped.isNullOrBlank() || escaped == "null") return ""
        return runCatching { JSONTokener(escaped).nextValue() as String }.getOrDefault(escaped)
    }

    private val weekRe = Regex("""(\d+(?:-\d+)?(?:\s*,\s*\d+(?:-\d+)?)*)\s*周\s*(?:[（(]?\s*(单双|单|双)\s*[)）]?)?""")

    /** 全角数字、全角破折号统一成半角，免得「５－１８周」这种写法漏掉 */
    private fun normalizeWeeksText(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            sb.append(
                when (ch) {
                    in '０'..'９' -> '0' + (ch - '０')
                    '－', '—', '–', '~', '～', '至' -> '-'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private val periodRe = Regex("""(\d+)\s*[-–—~至]\s*(\d+)\s*节""")

    /** "(9-10节)5-18周" → 9 to 10；取不到返回 null，调用方退回表格行号 */
    fun parsePeriods(zw: String): Pair<Int, Int>? {
        val m = periodRe.find(zw) ?: return null
        val a = m.groupValues[1].toIntOrNull() ?: return null
        val b = m.groupValues[2].toIntOrNull() ?: return null
        if (a < 1 || b < a || b > 20) return null
        return a to b
    }

    /**
     * "5-18周" → 5..18；"12-18周(双)" → 12,14,16,18；"7-17周(单)" → 奇数周。
     *
     * 有的课周次分两段写：「1-4周,6-8周」或「1-4周,6-8周(单)」——以前只取第一处匹配，
     * 第二段直接丢了，表现就是这门课有几周不显示。这里把所有「N周」段都吃下来；
     * 单/双 写在最后一段后面时，管的是它前面那几段。
     */
    fun parseWeeks(text: String): List<Int> {
        val ms = weekRe.findAll(normalizeWeeksText(text)).toList()
        if (ms.isEmpty()) return emptyList()
        val lastParityIdx = ms.indexOfLast { it.groupValues[2].isNotEmpty() }
        val parityAll = if (lastParityIdx >= 0) ms[lastParityIdx].groupValues[2] else ""
        val set = sortedSetOf<Int>()
        ms.forEachIndexed { idx, m ->
            val body = m.groupValues[1]
            val parity = m.groupValues[2].ifEmpty { if (idx < lastParityIdx) parityAll else "" }
            val seg = sortedSetOf<Int>()
            body.split(",").forEach { part ->
                val p = part.trim()
                if (p.isEmpty()) return@forEach
                if (p.contains("-")) {
                    val a = p.substringBefore("-").trim().toIntOrNull() ?: return@forEach
                    val b = p.substringAfter("-").trim().toIntOrNull() ?: return@forEach
                    for (w in a..b) seg.add(w)
                } else {
                    p.toIntOrNull()?.let { seg.add(it) }
                }
            }
            when (parity) {
                "单" -> seg.filter { it % 2 == 1 }.forEach { set.add(it) }
                "双" -> seg.filter { it % 2 == 0 }.forEach { set.add(it) }
                else -> seg.forEach { set.add(it) }
            }
        }
        return set.toList()
    }

    fun parseCaptured(raw: String, fallbackTotalWeeks: Int = 18): List<Course> {
        val o = JSONObject(raw)
        if (!o.optBoolean("ok")) {
            throw IllegalStateException(o.optString("reason", "抓取失败"))
        }
        val items = o.optJSONArray("items") ?: throw IllegalStateException("没有读到课程数据")
        val out = ArrayList<Course>()
        for (i in 0 until items.length()) {
            val it = items.getJSONObject(i)
            val day = it.optInt("day", 1)
            val start = it.optInt("start", 1)
            val span = it.optInt("span", 1)
            val end = start + span - 1
            val name = it.optString("name").trim()
            if (name.isEmpty()) continue
            val segs = it.optJSONArray("segs")
            if (segs == null || segs.length() == 0) {
                out.add(Course(name, "", "", day, start, end, (1..fallbackTotalWeeks).toList(), ""))
                continue
            }
            for (j in 0 until segs.length()) {
                val s = segs.getJSONObject(j)
                val zw = s.optString("zw").trim()
                var weeks = parseWeeks(zw)
                if (weeks.isEmpty()) weeks = (1..fallbackTotalWeeks).toList()
                // 节次优先用「节/周」文字自己写的（如 (9-10节)），格子的 rowspan 只是兜底：
                // 有的课格子跨了几行，但实际只上其中两节。
                val pr = parsePeriods(zw)
                out.add(
                    Course(
                        name = name,
                        teacher = s.optString("teacher").trim(),
                        room = cleanRoom(s.optString("room")),
                        day = day,
                        start = pr?.first ?: start,
                        end = pr?.second ?: end,
                        weeks = weeks,
                        weekText = zw
                    )
                )
            }
        }
        // 列表版（#kblist_table）每行都是完整的课程信息，和格子版合并、
        // 去重之后两边互为补漏：哪一边漏画了一条，另一条还在。
        val listArr = o.optJSONArray("list")
        if (listArr != null) {
            for (i in 0 until listArr.length()) {
                val it = listArr.getJSONObject(i)
                val day = it.optInt("day", 0)
                val start = it.optInt("start", 0)
                val end = it.optInt("end", 0)
                if (day !in 1..7 || start < 1 || end < start) continue
                val lr = parseListText(it.optString("text")) ?: continue
                var weeks = parseWeeks(lr.zw)
                if (weeks.isEmpty()) weeks = (1..fallbackTotalWeeks).toList()
                out.add(
                    Course(
                        name = lr.name,
                        teacher = lr.teacher.trim(),
                        room = cleanRoom(lr.room),
                        day = day,
                        start = start,
                        end = end,
                        weeks = weeks,
                        weekText = lr.zw
                    )
                )
            }
        }
        if (out.isEmpty()) throw IllegalStateException("课表是空的，可能还没选课或学期不对")
        // 页面对同一门课重复渲染时只留一条，避免「多课」
        val unique = LinkedHashMap<String, Course>()
        out.forEach { c ->
            val key = "${c.name}|${c.day}|${c.start}|${c.end}|${c.room}|${c.teacher}|${c.weeks}"
            if (!unique.containsKey(key)) unique[key] = c
        }
        return unique.values.sortedWith(compareBy({ it.day }, { it.start }))
    }

    private fun cleanRoom(s: String): String =
        s.replace("湖北工程学院", "").replace(Regex("\\s+"), " ").trim()

    private data class ListRow(val name: String, val zw: String, val room: String, val teacher: String)

    private val listLabelRe = Regex(
        """(教学班组成|教学班名称|教学班|周数|校区|上课地点|教师|考核方式|课程学时组成|选课备注|周学时|总学时|学分)\s*[:：]"""
    )

    /**
     * 列表版一行的文字：
     *   "大学英语（一） 周数：5-18周 校区:湖北工程学院 上课地点：教1楼406(多媒体) 教师 ：吴智浩 教学班：…"
     * 课程名是第一个标签之前的文字；字段按「标签：值」切。
     */
    private fun parseListText(text: String): ListRow? {
        val ms = listLabelRe.findAll(text).toList()
        if (ms.isEmpty()) return null
        val name = text.substring(0, ms.first().range.first).trim()
        if (name.isEmpty()) return null
        val fields = HashMap<String, String>()
        ms.forEachIndexed { i, m ->
            val from = m.range.last + 1
            val to = if (i + 1 < ms.size) ms[i + 1].range.first else text.length
            if (from < to) fields[m.groupValues[1]] = text.substring(from, to).trim()
        }
        val zw = fields["周数"] ?: return null
        return ListRow(name, zw, fields["上课地点"] ?: "", fields["教师"] ?: "")
    }
}
