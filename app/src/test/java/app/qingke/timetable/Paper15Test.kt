package app.qingke.timetable

import app.qingke.timetable.core.*
import app.qingke.timetable.exchange.*
import app.qingke.timetable.data.json
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.*

class Paper15Test{
    private val day=LocalDate.of(2026,10,19)
    private val c=Course(name="数据结构",room="北301",weeks=listOf(1),last=2)
    private val term=Term(startDate=day.toString(),courses=listOf(c))
    private val book=Book(listOf(term),prefs=Preferences(current=term.id,remind=true,countdown=true,endReminder=true))

    @Test fun legacyOptIn(){
        val p=json.fromJson("""{"remind":true,"advance":15,"countdown":true}""",Preferences::class.java)
        assertFalse(p.endReminder)
        assertTrue(p.countdown)
        assertEquals(1,book.copy(prefs=p).alerts(day.atStartOfDay()).size)
        assertEquals(book,Transfer.restore(Transfer.backup(book)))
    }
    @Test fun boundariesAndZeroLead(){
        val rows=book.alerts(day.atStartOfDay())
        assertEquals(listOf(day.atTime(7,50),day.atTime(9,45)),rows.map{it.at})
        assertEquals(rows.first().lesson,rows.last().lesson)
        assertNotEquals(rows[0].key,rows[1].key)
        assertTrue(book.alerts(day.atTime(8,10)).single().finish)
        assertTrue(book.alerts(day.atTime(9,46)).isEmpty())
        assertEquals(day.atTime(8,10),book.copy(prefs=book.prefs.copy(advance=0)).alerts(day.atStartOfDay()).first().at)
    }
    @Test fun movedCancelledAndMuted(){
        val shift=Shift(ShiftKind.SINGLE,day.toString(),day.plusDays(1).toString(),c.id,1,3,4,"东402")
        val moved=book.withTerm(term.copy(shifts=listOf(shift)))
        val rows=moved.alerts(day.atStartOfDay())
        assertEquals(2,rows.size)
        assertTrue(rows.all{it.message.contains("东402")&&it.lesson?.key==c.id+"@1"})
        assertEquals(day.plusDays(1).atTime(11,40),rows.last().at)
        assertTrue(moved.copy(prefs=book.prefs.copy(muteDates=listOf(shift.to))).alerts(day.atStartOfDay()).isEmpty())
        assertTrue(book.withTerm(term.copy(shifts=listOf(shift.copy(kind=ShiftKind.CANCEL_ONE)))).alerts(day.atStartOfDay()).isEmpty())
    }
    @Test fun aliasesAndDomains(){
        assertEquals("南昌大学",searchSchools("NCU",Campus.ZF).single().name)
        assertEquals(Campus.QG,searchSchools("新乡医学院",Campus.QZ).single().system)
        assertEquals(3,searchSchools("正方",Campus.QG).size)
        assertEquals(9,schools.map{it.host}.distinct().size)
        assertTrue(searchSchools("虚构大学",Campus.ZF).isEmpty())
    }
    @Test fun listImportAndErrors(){
        val html="""<table><tr><th>课程名称</th><th>星期</th><th>上课节次</th><th>上课周次</th><th>任课教师</th><th>上课地点</th></tr>
            <tr><td>写作 基础</td><td>星期三</td><td>第3至4节</td><td>1-10周(双)</td><td>沈老师</td><td>文 305</td></tr>
            <tr><td>大数据</td><td>星期四</td><td>1-4</td><td>1-32</td></tr></table>"""
        val drafts=schoolDrafts(term,Campus.QG,fromHtml(html))
        assertEquals(2,drafts.size)
        val first=drafts.first().course
        assertEquals(listOf(2,4,6,8,10),first.weeks)
        assertEquals("文 305",first.room)
        assertEquals(4,first.last)
        assertTrue(drafts.last().issue.isNotEmpty())
    }
    @Test fun labelledGridWithHiddenDuplicates(){
        val html="""<table><tr><th>时间</th><th>周 1</th><th>周2</th><th>周3</th></tr>
          <tr><th>1</th><td><div style="display: none">隐藏</div><div>数据库</div>
          <span title="教师">钱老师</span><span title="上课地点">西305</span><br>1-16(单周)[03-04节]</td></tr></table>"""
        val v=schoolDrafts(term,Campus.QZ,fromHtml(html)).single().course
        assertEquals("数据库",v.name)
        assertEquals("钱老师",v.teacher)
        assertEquals("西305",v.room)
        assertEquals(3,v.first)
        assertEquals(4,v.last)
        assertEquals((1..15 step 2).toList(),v.weeks)
    }
    @Test fun multipleClassesPerCell(){
        val rows=listOf(listOf(Cell(""),Cell("周一"),Cell("周二"),Cell("周三")),
            listOf(Cell("1-2"),Cell("管理学\n1-4周\n\n英语\n5-8周")))
        val html="""<table><tr><td></td><td>周一</td><td>周二</td><td>周三</td></tr>
           <tr><td>1-2</td><td>管理学<br>1-4周<br><br>英语<br>5-8周</td></tr></table>"""
        for(tables in listOf(listOf(rows),fromHtml(html))){
            assertEquals(listOf("管理学","英语"),schoolDrafts(term,Campus.ZF,tables).map{it.course.name})
        }
    }
    @Test fun weekGroupsAndFallback(){
        val rows=listOf(listOf(Cell(""),Cell("周一"),Cell("周二"),Cell("周三")),
            listOf(Cell("1-2"),Cell("管理学\n1~4周,6-10周(双)"),Cell("英语\n周次：1-12\n节次：3-4"),Cell("需补周次")))
        val drafts=schoolDrafts(term,Campus.ZF,listOf(rows))
        assertEquals(listOf(1,2,3,4,6,8,10),drafts[0].course.weeks)
        assertEquals(4,drafts[1].course.last)
        assertEquals(12,drafts[1].course.weeks.size)
        assertTrue(drafts[2].issue.isNotEmpty())
    }
}
