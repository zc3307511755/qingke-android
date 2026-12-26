package app.qingke.timetable

import app.qingke.timetable.core.*
import app.qingke.timetable.exchange.*
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class LessonChangesTest {
    private val course=Course(name="管理学",weeks=listOf(1,3),room="东101",note="通用")
    private val t=Term(startDate="2026-09-07",courses=listOf(course))
    private val row=t.lessons().first()
    private val to=t.date(2,4)
    private val shift=Destination(to,course.copy(customStart=505,customEnd=580,room="东402")).change(row)
    private val moved=t.copy(shifts=listOf(shift)).withNote(row,"带实验报告")
    private val axis=TimeAxis.week(t,t.lessons(),750f,1f,true)

    @Test fun swapAfterCrossWeekAndUndo(){
        val swap=Shift(ShiftKind.SWAP,to.toString(),t.date(3,1).toString())
        val swapped=moved.copy(shifts=moved.shifts+swap)
        val rows=swapped.lessons()
        assertEquals(3,rows.first().sourceWeek)
        assertEquals("",rows.first().instanceNote)
        val changed=rows.last()
        assertEquals(row.key,changed.key)
        assertEquals("带实验报告",changed.instanceNote)
        assertEquals("东402",changed.course.room)
        assertEquals("08:25–09:40",changed.course.timeRange(t))
        val undo=swapped.copy(shifts=swapped.shifts.dropLast(1))
        assertEquals(moved.lessons(),undo.lessons())
        val original=undo.copy(shifts=emptyList()).lessons().first()
        assertEquals(row.date,original.date)
        assertEquals("东101",original.course.room)
        assertEquals("带实验报告",original.instanceNote)
        assertEquals(490,original.course.start(t))
    }

    @Test fun dragPreservesSlotsOrCustomDuration(){
        val thursday=t.date(1,4)
        fun drop(min:Int)=axis.destination(t,row,thursday,axis.y(min)-axis.y(490))
        val regular=drop(610)!!.course
        assertEquals(3,regular.first)
        assertEquals(4,regular.last)
        assertEquals(-1,regular.customStart)
        val lunch=drop(755)!!.course
        assertEquals(755,lunch.customStart)
        assertEquals(850,lunch.customEnd)
        val other=row.copy(course=course.copy(customStart=504,customEnd=582))
        assertEquals(other.course,axis.destination(t,other,thursday,4f)!!.course)
        val minute=axis.destination(t,other,thursday,axis.y(660)-axis.y(504))!!.course
        assertEquals(78,minute.customEnd-minute.customStart)
        assertNull(drop(1290))
        assertNull(axis.destination(t,row,to,0f))
        assertNull(axis.destination(t,row,thursday,-20f))
    }

    @Test fun backToSameNominalPeriodsAndInvalidPair(){
        val r=moved.lessons().first()
        val cleared=Destination(to,course).change(r)
        val restored=moved.copy(shifts=moved.shifts+cleared).lessons().first()
        assertEquals(490,restored.course.start(t))
        assertEquals(-1,restored.course.customStart)
        listOf(shift.copy(customEnd=null),shift.copy(customEnd=505),shift.copy(customEnd=1440),
            shift.copy(originalWeek=2),shift.copy(kind=ShiftKind.DAY)).forEach{
            assertThrows(Exception::class.java){Book(listOf(t.copy(shifts=listOf(it)))).checked()}
        }
    }

    @Test fun conflictsUseMinutesAndExcludeSelf(){
        val c=course.copy(id=newId(),customStart=580,customEnd=585)
        val a=Lesson(c,1,to)
        val b=Lesson(c.copy(id=newId(),customStart=570),1,to)
        val dest=Destination(to,moved.lessons().first().course)
        assertEquals(listOf(b),dest.conflicts(t,row,listOf(a,b,moved.lessons().first())))
        val blocks=t.timeBlocks(listOf(a,moved.lessons().first()))
        assertEquals(2,blocks.size)
        assertEquals(1,t.timeBlocks(blocks.flatten()+b).size)
    }

    @Test fun backupOldAndNewPrivacy(){
        val old=String(Transfer.backup(Book(listOf(t)))).replace(",\"instanceNotes\":{}","")
        assertEquals(t,Transfer.restore(old.toByteArray()).active())
        val book=Book(listOf(moved))
        val bytes=Transfer.backup(book)
        assertEquals(book,Transfer.restore(bytes))
        val share=Transfer.share(moved)
        val calendar=String(Transfer.calendar(moved,ZoneId.of("Asia/Shanghai")))
        for(file in listOf(String(share),calendar)){
            assertFalse("带实验报告" in file)
            assertFalse("通用" in file)
        }
        assertTrue("DTSTART:20260917T002500Z" in calendar)
        assertTrue("\"version\":2" in String(share))
        val copy=Transfer.receive(share).lessons().first()
        assertTrue(copy.instanceNote.isEmpty())
        assertEquals(505,copy.course.start(t))
        assertThrows(Exception::class.java){Transfer.restore(String(bytes).replace("\"1\":\"带实验报告\"","\"2\":\"带实验报告\"").toByteArray())}
    }

    @Test fun noteScopeCancelAndCopy(){
        val other=course.copy(id=newId(),weekday=3)
        val both=moved.copy(courses=moved.courses+other)
        val cancel=shift.copy(kind=ShiftKind.CANCEL_ONE,customStart=null,customEnd=null)
        val paused=both.copy(shifts=both.shifts+cancel)
        assertTrue(paused.lessons().all{it.instanceNote.isEmpty()})
        val copy=paused.duplicate()
        Book(listOf(paused,copy)).checked()
        assertNotEquals(paused.id,copy.id)
        assertNotEquals(paused.courses.first().id,copy.courses.first().id)
        assertEquals(1,copy.copy(shifts=copy.shifts.dropLast(1)).lessons().count{it.instanceNote.isNotBlank()})
        assertEquals("",both.withNote(row,"").lessons().first{it.key==row.key}.instanceNote)
        assertTrue(both.dropCourses(setOf(course.id)).shifts.isEmpty())
        val imported=review(t,listOf(Draft(other.copy(instanceNotes=mapOf(1 to "私有")),"测试")),false).confirmed()
        assertTrue(imported.courses.all{it.instanceNotes.isEmpty()})
    }

    @Test fun actualAlarmsAndMute(){
        val prefs=Preferences(current=t.id,remind=true,endReminder=true,advance=15)
        val b=Book(listOf(moved),prefs=prefs)
        val alerts=b.alerts(t.anchor().atStartOfDay())
        assertEquals(4,alerts.size)
        assertEquals(to.atTime(8,10),alerts.first().at)
        assertEquals(to.atTime(9,40),alerts[1].at)
        assertTrue(alerts.none{"实验报告" in it.message})
        assertEquals(2,b.copy(prefs=prefs.copy(muteDates=listOf(to.toString()))).alerts(t.anchor().atStartOfDay()).size)
        assertEquals(t.anchor().atTime(7,55),b.withTerm(t).alerts(t.anchor().atStartOfDay()).first().at)
    }
}
