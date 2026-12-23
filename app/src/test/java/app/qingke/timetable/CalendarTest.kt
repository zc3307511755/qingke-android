package app.qingke.timetable

import app.qingke.timetable.core.*
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class CalendarTest {
    private val start=LocalDate.of(2026,9,7)
    private val math=Course(name="高数",weeks=listOf(1,3),room="A101")
    private val term=Term(startDate=start.toString(),courses=listOf(math))
    private val move=Shift(ShiftKind.SINGLE,"2026-09-21","2026-09-26",math.id,3)
    private fun Term.adjust(vararg changes: Shift)=copy(shifts=changes.toList())
    private fun Term.days(w: Int) = visibleDays(w,lessons())
    private fun Term.book()=Book(listOf(this),prefs=Preferences(current=id,remind=true)).checked()

    @Test fun semester() {
        assertEquals(0,term.week(start.minusDays(1)))
        assertEquals(1,term.week(start))
        assertEquals(2,term.week(start.plusWeeks(1)))
        assertEquals(listOf(start,start.plusWeeks(2)),term.lessons().map { it.date })
        assertEquals("08:10–09:45",math.timeRange(term))
        assertEquals(start.plusDays(6),term.date(1,7))
        assertEquals(5,term.days(3).size)
        assertEquals(7,term.visibleDays(3,term.lessons(),true).size)
    }
    @Test fun weekendsAreIndependent() {
        val sat=term.adjust(move)
        assertEquals(listOf(1,2,3,4,5,6),sat.days(3))
        assertEquals(5,sat.days(1).size)
        assertEquals("2026-09-26",sat.lessons().last().date.toString())
        assertEquals(listOf(1,2,3,4,5,7),term.adjust(move.copy(to="2026-09-27")).days(3))
        assertEquals(7,sat.copy(courses=listOf(math,Course(name="化学",weekday=7))).days(3).size)
        assertEquals(5,sat.copy(shifts=emptyList()).days(3).size)
        assertEquals(5,sat.copy(style=Style(sat=2)).days(3).size)
    }
    @Test fun overlapAndMoveAcrossParity() {
        val next=Course(name="物理",weeks=listOf(4))
        val t=term.copy(courses=listOf(math,next)).adjust(move.copy(to="2026-09-28"))
        val items=t.lessons().filter { t.week(it.date)==4 }
        assertEquals(2,items.size)
        assertTrue(items.first().overlaps(items.last(),t))
        assertEquals(3,items.first { it.course.id==math.id }.sourceWeek)
        assertEquals(0,t.lessons().count { t.week(it.date)==3 })
    }
    @Test fun chainSwapMoveUndo() {
        val art=Course(name="美术",weeks=listOf(3),weekday=3)
        val base=term.copy(courses=listOf(math,art))
        val swap=Shift(ShiftKind.SWAP,move.from,"2026-09-23")
        val once=move.copy(from=swap.to,first=3,last=3,room="B404")
        assertEquals("B404",base.adjust(swap,once).lessons().last().course.room)
        assertEquals(3,base.adjust(swap,once).lessons().last().course.first)
        assertEquals(3,base.adjust(swap).lessons().last().date.dayOfWeek.value)
        assertEquals("美术",base.adjust(swap).lessons()[1].course.name)
        assertEquals("高数",base.adjust().lessons()[1].course.name)
        assertEquals(2,base.adjust(swap,once,once.copy(kind=ShiftKind.CANCEL_ONE)).lessons().size)
        assertEquals(0,base.adjust(swap,once).dropCourses(setOf(math.id)).shifts.count { it.slot==math.id })
    }
    @Test fun activeTableAndBoundaries() {
        val other=Term(name="下一学期",firstDay=7,startDate="2027-03-01",weekCount=18)
        val book=term.book().addTerm(other).checked()
        assertEquals(other,book.active())
        assertEquals("2027-02-28",book.active().date(1,7).toString())
        assertEquals(term,book.remove(other.id).active())
        assertThrows(IllegalArgumentException::class.java) { term.book().remove(term.id) }
        assertThrows(IllegalArgumentException::class.java) { term.copy(periods=listOf(Period(540,590),Period(580,610))).book() }
        assertThrows(IllegalStateException::class.java) { term.copy(weekCount=2).book() }
    }
    @Test fun alertsRespectActualDatesAndBeyond128() {
        val now=start.atStartOfDay()
        val rows=term.adjust(move).book().alerts(now)
        assertEquals(listOf("2026-09-07T07:50","2026-09-26T07:50"),rows.map { it.at.toString() })
        val dense=term.example().book()
        assertTrue(dense.alerts(now).size>128)
        assertEquals(dense.alerts(now).drop(128),dense.alerts(dense.alerts(now)[127].at.plusSeconds(1)))
        assertTrue(term.adjust(move).book().alerts(LocalDateTime.of(2026,9,27,1,0)).isEmpty())
    }
    @Test fun midnightAndMute() {
        val book=term.copy(courses=listOf(math.copy(customStart=10,customEnd=50))).book()
        val now=start.minusDays(1).atTime(23,45)
        assertEquals("2026-09-06T23:50",book.alerts(now).first().at.toString())
        assertEquals(1,book.copy(prefs=book.prefs.copy(muteDates=listOf(term.startDate))).alerts(now).size)
    }
    @Test fun recurrenceDoesNotMutateCourse() {
        val a=Agenda(title="社团面试",repeat=Cycle.WEEKLY,allDay=true,advance=15,date=term.startDate)
        val b=term.book().copy(agenda=listOf(a.checkDate(start)))
        assertFalse(a.on(start.plusDays(1)))
        assertEquals(start.plusWeeks(1).atTime(7,45),b.alerts(start.atStartOfDay()).first { it.event }.at)
        assertEquals(term,b.active())
        assertTrue(a.copy(date="2024-01-31",repeat=Cycle.MONTHLY).on("2024-02-29".asDate()))
        assertTrue(a.copy(date="2024-02-29",repeat=Cycle.YEARLY).on("2025-02-28".asDate()))
    }
}
