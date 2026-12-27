package app.qingke.timetable

import app.qingke.timetable.core.*
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class SeriesTest {
    private val day=LocalDate.of(2026,12,21)
    private val course=Course(name="高等数学",weeks=listOf(1))
    private val table=Term(startDate=day.toString(),courses=listOf(course))
    private fun Term.at(minute:Int):CourseMoment{
        val rows=lessons()
        return moment(rows,day,minute,rows.firstOrNull()?.trackingKey(this))
    }
    @Test fun recessNeverResetsTheTarget(){
        val row=table.lessons().single()
        val zone=ZoneOffset.ofHours(8)
        for(minute in 490 until 585){
            val m=table.at(minute)
            assertTrue(m.pinned)
            assertEquals(row.window(table,zone).end,table.clockFor(row,day,minute,listOf(row),zone).at)
            assertEquals(if(minute in 535..539)540 else null,m.segment?.resume)
            assertEquals(when{minute<535->535;minute<540->540;else->585},m.nextChange)
        }
        assertEquals("课间休息 · 09:00 继续",table.at(535).segment?.label)
        assertEquals("第 2 节",table.at(540).segment?.label)
        assertNull(table.at(585).segment)
        assertTrue(table.at(585).justEnded)
    }
    @Test fun threePeriodsAndZeroGap(){
        val c=course.copy(last=3)
        val t=table.copy(courses=listOf(c))
        assertEquals(605,t.at(585).segment?.resume)
        assertEquals(3,t.at(605).segment?.number)
        assertEquals(2,t.copy(periods=listOf(Period(490,540))+t.periods.drop(1)).at(540).segment?.number)
    }
    @Test fun customTimesAndSinglePeriodsStayContinuous(){
        val single=course.copy(last=1)
        val pair=table.copy(courses=listOf(single,single.copy(id=newId(),first=2,last=2)))
        assertEquals(PhaseOfDay.BREAK,pair.at(535).phase)
        assertFalse(pair.at(535).pinned)
        val custom=table.copy(courses=listOf(course.copy(customStart=490,customEnd=585)))
        assertNull(custom.at(535).segment)
        assertTrue(custom.at(535).pinned)
        assertEquals(585,custom.todayRedraw(day,535))
    }
    @Test fun longPauseAndLunch(){
        for(gap in listOf(30,31)){
            val t=table.copy(periods=listOf(Period(490,535),Period(535+gap,625)))
            assertEquals(gap>30,t.at(535).segment!!.longBreak)
        }
        val t=table.copy(courses=listOf(course.copy(first=4,last=5)))
        assertEquals("14:00 继续上课",t.at(729).segment?.label)
    }
    @Test fun widgetRollsWithoutReminders(){
        assertEquals(490,table.todayRedraw(day,489))
        assertEquals(535,table.todayRedraw(day,534))
        assertEquals(540,table.todayRedraw(day,535))
        assertEquals(585,table.todayRedraw(day,540))
        assertNull(table.todayRedraw(day,585))
        assertNull(table.todayRedraw(day.plusDays(1),500))
    }
    @Test fun fridayToMondayHasTwoChoices(){
        val friday=day.plusDays(4)
        val next=course.copy(id=newId(),weeks=listOf(2))
        val t=table.copy(courses=listOf(course.copy(weekday=5),next,next.copy(id=newId(),name="英语")))
        val m=t.moment(t.lessons(),friday,585,null)
        assertTrue(m.justEnded)
        assertEquals(friday.plusDays(3),m.item?.date)
        assertEquals("下一时段有 2 门",m.conflictTitle)
    }
}
