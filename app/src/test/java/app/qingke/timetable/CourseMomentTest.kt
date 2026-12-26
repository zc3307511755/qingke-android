package app.qingke.timetable

import app.qingke.timetable.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CourseMomentTest{
    private val day=LocalDate.of(2026,12,21)
    private val a=Course(name="数学",room="A101",weeks=listOf(1),customStart=490,customEnd=585)
    private val b=Course(name="英语",room="B203",weeks=listOf(1),customStart=605,customEnd=700)
    private val t=Term(startDate=day.toString(),courses=listOf(a,b))
    private fun Term.at(m:Int,key:String?=null,lead:Int=20)=moment(lessons(),day,m,key,lead)
    @Test fun previewAndShortGaps(){
        for(gap in listOf(0,1,20,30)){
            val table=t.copy(courses=listOf(a,b.copy(customStart=585+gap)))
            assertNull(table.at(574).preview)
            assertEquals(575,table.at(574).nextChange)
            assertTrue(table.at(575).preview!!.contains("B203"))
            assertEquals(585,table.at(584).nextChange)
            if(gap>0)assertEquals("下一间 · B203",table.at(585).place)
            assertEquals(b.id,table.at(585+gap).active.single().course.id)
            assertFalse(table.at(585+gap).pinned)
        }
    }
    @Test fun restUsesFullGapAndExistingLead(){
        for(gap in listOf(31,140)){
            val start=585+gap
            val table=t.copy(courses=listOf(a,b.copy(customStart=start,customEnd=start+60)))
            assertNull(table.at(580).preview)
            assertTrue(table.at(585).resting)
            assertEquals(start-20,table.at(585).nextChange)
            assertTrue(table.at(start-21).resting)
            assertEquals(PhaseOfDay.BEFORE,table.at(start-20).phase)
            assertNull(table.at(start-1).place)
            assertTrue(table.at(start-1,lead=0).resting)
        }
    }
    @Test fun overlapChoiceAndStaleKey(){
        val lab=b.copy(customStart=550,customEnd=590)
        val table=t.copy(courses=listOf(a,lab))
        val select=table.lessons().last().trackingKey(table)
        assertTrue(table.at(580).conflict)
        assertNull(table.at(580).preview)
        assertTrue(table.at(580,select).pinned)
        assertFalse(table.at(580,select).conflict)
        assertEquals(lab,table.at(580,select).item?.course)
        assertTrue(table.copy(id=newId()).at(580,select).conflict)
        val other=table.lessons().first().trackingKey(table)
        assertEquals("下课后另有课程进行中",table.at(580,other).preview)
        assertFalse(table.at(585,other).pinned)
        assertEquals(lab,table.at(585,other).item?.course)
    }
    @Test fun futureConflictsDontChooseSilently(){
        val table=t.copy(courses=listOf(a,b,b.copy(id=newId(),room="实验室")))
        assertEquals("下一时段有 2 门",table.at(580).preview)
        assertTrue(table.at(590).conflict)
        assertNull(table.at(590).place)
    }
    @Test fun hideAndReuseRooms(){
        val hidden=t.copy(style=Style(showRoom=false))
        assertFalse(hidden.at(580).preview!!.contains(b.room))
        assertNull(hidden.at(590).place)
        val same=t.copy(courses=listOf(a,b.copy(room=" A101 ")))
        assertTrue(same.at(580).preview!!.contains("原教室"))
        assertEquals("原教室 · A101",same.at(590).place)
        assertNull(t.copy(courses=listOf(a,b.copy(room=""))).at(590).place)
        val book=Book(listOf(hidden),prefs=Preferences(current=t.id,remind=true,endReminder=true))
        val notices=book.alerts(day.atStartOfDay())
        assertTrue(notices.isNotEmpty())
        assertTrue(notices.none{it.message.contains(a.room)||it.message.contains(b.room)})
    }
    @Test fun changesCancelAndUndo(){
        val l=t.lessons().last()
        val shift=Destination(day,b.copy(room="新楼")).change(l)
        val moved=t.copy(shifts=listOf(shift))
        assertTrue(moved.at(581).preview!!.contains("新楼"))
        assertNull(t.copy(shifts=listOf(shift.copy(kind=ShiftKind.CANCEL_ONE))).at(581).preview)
        assertTrue(moved.copy(shifts=emptyList()).at(581).preview!!.contains(b.room))
    }
    @Test fun weekAndDayBoundaries(){
        assertTrue(t.at(700).justEnded)
        assertFalse(t.at(701).justEnded)
        assertNull(t.at(701).item)
        val later=t.copy(courses=listOf(a,b.copy(weeks=listOf(2))))
        assertTrue(later.at(585).justEnded)
        assertEquals(PhaseOfDay.LATER,later.at(585).phase)
        assertNull(later.at(580).preview)
        assertNull(later.at(585).nextChange)
        assertEquals(PhaseOfDay.EMPTY,t.copy(courses=emptyList()).at(0).phase)
    }
}
