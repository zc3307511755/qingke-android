package app.qingke.timetable

import app.qingke.timetable.core.*
import app.qingke.timetable.exchange.*
import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.util.zip.*

class SheetTest {
    private val t=Term(startDate="2026-12-21")
    private fun list(s:Sheet)=s.drafts(t,s.header,detectColumns(s.lines[s.header].second),s.gridAt(s.header))
    private fun example()=readSheets(File("../样本/课表导入示例.xlsx").readBytes())
    @Test fun actualWorkbook(){
        val sheets=example()
        assertEquals(listOf("课程列表","周课表"),sheets.map{it.name})
        val courses=list(sheets[0])
        val book=review(t,courses,false).confirmed()
        assertEquals(4,book.courses.size)
        assertEquals(840,book.courses[2].customStart)
        assertEquals(935,book.courses[2].customEnd)
        assertEquals("周老师",book.courses[0].teacher)
        assertEquals("机房 2",book.courses[2].room)
        assertEquals(32,book.lessons().size)
        assertEquals(0,review(book,courses,false).added)
    }
    @Test fun mergedGrid(){
        val s=example()[1]
        assertTrue(s.gridAt(0))
        val rows=list(s)
        assertEquals(4,rows.size)
        val math=rows.single{it.course.name=="高等数学"}.course
        assertEquals(2,math.last)
        val itClass=rows.single{it.course.name=="信息技术"}.course
        assertEquals(2,itClass.weekday)
        assertEquals(listOf(2,4,6,8,10,12),itClass.weeks)
        assertEquals(4,review(t,rows,false).confirmed().courses.size)
    }
    @Test fun pasteAndMapping(){
        val text="2026 秋季\n学科\t星期\t节次\t上课周\t校区教室\n数学\t礼拜三\t3-4\t1-4\t东校区"
        val s=readSheets(text.toByteArray()).single()
        assertEquals(1,s.header)
        val map=detectColumns(s.lines[1].second)+mapOf(ColumnKey.NAME to 0,ColumnKey.ROOM to 4)
        val row=s.drafts(t,1,map,false).single()
        assertEquals("第 3 行",row.source)
        assertEquals("东校区",row.course.room)
        assertEquals(3,row.course.weekday)
        assertThrows(IllegalArgumentException::class.java){s.drafts(t,1,map+(ColumnKey.ROOM to 0),false)}
    }
    @Test fun fillOnlyMissing(){
        val draft=Draft(Course(name="物理",weeks=emptyList()),"本地截图",review="未读出周次，请选择 · 原始文字")
        assertTrue(draft.canFill(t))
        val changed=draft.fillWeeks(t,listOf(1,3))
        assertEquals(listOf(1,3),changed.course.weeks)
        assertSame(changed,changed.fillWeeks(t,listOf(2)))
        assertFalse(draft.copy(issue="列数不符").canFill(t))
        assertTrue(changed.review.contains("原始文字"))
        assertFalse(changed.review.contains("未读出"))
    }
    @Test fun clashNamesAndDuplicates(){
        val rows=list(readSheets("课程,星期,节次,周次\nA,一,1-2,1\nB,一,2-3,1\nB,一,2-3,1".toByteArray()).single())
        val report=review(t,rows,false)
        assertEquals(1,report.duplicates)
        assertEquals(2,report.conflicts)
        assertEquals("12月21日 · A",report.rows[1].conflictWith)
    }
    @Test fun invalidWorkbook(){
        assertThrows(IllegalStateException::class.java){readSheets(byteArrayOf(0xd0.toByte(),0xcf.toByte()))}
        assertThrows(IllegalArgumentException::class.java){readSheets(byteArrayOf(80,75,3,4))}
        assertThrows(IllegalArgumentException::class.java){readSheets("只有一行".toByteArray())}
        assertThrows(IllegalArgumentException::class.java){readSheets(ByteArray(5000001))}
    }
    @Test fun sharedStringsAndHiddenSheet(){
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use{zip->
            fun part(name:String,data:String){
                zip.putNextEntry(ZipEntry("xl/$name"));zip.write(data.toByteArray());zip.closeEntry()
            }
            part("workbook.xml","""<workbook xmlns:r="urn:r"><sheets><sheet name="课程" r:id="r1"/><sheet name="隐藏" r:id="r2" state="hidden"/></sheets></workbook>""")
            part("_rels/workbook.xml.rels","""<Relationships><Relationship Id="r1" Target="worksheets/sheet1.xml"/><Relationship Id="r2" Target="worksheets/sheet2.xml"/></Relationships>""")
            part("sharedStrings.xml","""<sst><si><t>课程</t></si><si><r><t>物</t></r><r><t>理</t></r></si></sst>""")
            val body="""<worksheet><sheetData><row r="1"><c r="A1" t="s"><v>0</v></c></row><row r="3"><c r="A3" t="s"><v>1</v></c></row></sheetData></worksheet>"""
            part("worksheets/sheet1.xml",body)
            part("worksheets/sheet2.xml",body)
        }
        val s=readSheets(out.toByteArray()).single()
        assertEquals("课程",s.name)
        assertEquals(3 to listOf("物理"),s.lines.last())
    }
}
