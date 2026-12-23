package app.qingke.timetable.core

import app.qingke.timetable.data.json
import org.junit.Assert.*
import org.junit.Test

class WeekDisplayTest {
    private val term=Term(style=Style(otherWeeks=true),periods=listOf(Period(480,520),Period(600,650)))
    @Test fun clockRespectsBreaks(){
        assertNull(term.clockRow(479))
        assertEquals(0f,term.clockRow(480))
        assertEquals(.5f,term.clockRow(500))
        assertEquals(1f,term.clockRow(520))
        assertEquals(1f,term.clockRow(599))
        assertEquals(1.5f,term.clockRow(625))
        assertNull(term.clockRow(650))
    }
    @Test fun existingStyleGetsDefaults(){
        val style=json.fromJson("""{"sat":2,"showRoom":false}""",Style::class.java)
        assertEquals(Style(sat=2,showRoom=false),style)
    }
    @Test fun actualTimeAndReschedule(){
        val course=Course(name="英语",weeks=listOf(1,2),customStart=520,customEnd=620)
        val monday=term.anchor()
        val t=term.copy(courses=listOf(course),shifts=listOf(Shift(ShiftKind.DAY,monday.toString(),monday.plusDays(2).toString())))
        val rows=t.lessons()
        assertFalse(rows.first().ongoing(t,monday,520))
        assertTrue(rows.first().ongoing(t,monday.plusDays(2),520))
        assertEquals(rows[1],t.nextLesson(rows,monday.plusDays(2),620))
        assertNull(t.nextLesson(rows,monday.plusDays(8),0))
    }
    @Test fun hintsDoNotCoverLessonsOrExpandWeekends(){
        val t=term.copy(courses=listOf(Course(name="高数",weeks=listOf(1,3)),
            Course(name="物理",weeks=listOf(2),last=1),Course(name="法语",weeks=listOf(1,3),weekday=6)))
        val all=t.lessons()
        val actual=all.filter{it.sourceWeek==2}
        val hints=t.weekHints(2,all,actual)
        assertEquals(setOf(6),hints.keys)
        assertEquals(3,hints.getValue(6).single().sourceWeek)
        assertEquals((1..5).toList(),t.visibleDays(2,actual))
    }
    @Test fun cancelledSlotRemainsEmpty(){
        val d=term.anchor().toString()
        val t=term.copy(courses=listOf(Course(name="高数",weeks=listOf(1,3))),shifts=listOf(Shift(ShiftKind.CANCEL_DAY,d,d)))
        assertTrue(t.weekHints(1,t.lessons(),emptyList()).isEmpty())
        assertEquals(3,t.weekHints(2,t.lessons(),emptyList()).getValue(1).single().sourceWeek)
    }
}
