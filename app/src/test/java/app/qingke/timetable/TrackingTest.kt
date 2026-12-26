package app.qingke.timetable

import app.qingke.timetable.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class TrackingTest {
    private val zone=ZoneId.of("Asia/Shanghai")
    private val a=Course(name="管理学",weeks=listOf(1,3),room="东402",customStart=505,customEnd=580)
    private val b=Course(name="高数",weeks=listOf(1),room="西303",customStart=580,customEnd=635)
    private val table=Term(startDate="2026-12-21",courses=listOf(a,b))
    private val today=table.anchor()
    private val item=table.lessons().first()
    private val key=item.trackingKey(table)
    private fun at(minutes:Int)=today.atStartOfDay().plusMinutes(minutes.toLong()).atZone(zone).toInstant().toEpochMilli()

    @Test fun boundariesAndProgress(){
        val clock=item.window(table,zone)
        assertFalse(at(504) in clock)
        assertTrue(at(505) in clock)
        assertFalse(at(580) in clock)
        assertEquals(57,clock.percent(at(548)))
        assertEquals(100,clock.percent(at(581)))
        assertEquals("32:00",clockText(clock.end,at(548)))
        assertEquals(listOf(b.id),table.inProgress(table.lessons(),today,580).map{it.course.id})
    }
    @Test fun nonWakingTickBudget(){
        for(minutes in listOf(1,5,8,45,75,180,480,1000)){
            val clock=LessonWindow(0L,minutes*60000L)
            val ticks=generateSequence(0L){clock.nextTick(it)}.toList()
            assertTrue(ticks.size<=10)
            assertTrue(ticks.zipWithNext().all{(x,y)->y-x>=300000L})
            assertTrue(ticks.all{it in clock})
            assertNull(clock.nextTick(clock.end))
        }
    }
    @Test fun sameRoomChangeAndCancellation(){
        val shift=Destination(today,a.copy(room="B104")).change(item)
        val relocated=table.copy(shifts=listOf(shift))
        val book=Book(listOf(relocated))
        assertEquals("B104",book.liveTarget(key,at(530),zone)?.course?.room)
        val cancelled=shift.copy(kind=ShiftKind.CANCEL_ONE)
        assertNull(book.withTerm(table.copy(shifts=listOf(cancelled))).liveTarget(key,at(530),zone))
        assertNull(book.withTerm(table.copy(shifts=listOf(shift.copy(to=today.plusDays(1).toString())))).liveTarget(key,at(530),zone))
        assertNull(book.copy(prefs=book.prefs.copy(muteDates=listOf(today.toString()))).liveTarget(key,at(530),zone))
        assertNull(book.addTerm(table.copy(id=newId())).liveTarget(key,at(530),zone))
    }
    @Test fun crossWeekKeepsSourceAndTracksCorrectDay(){
        val d=table.date(2,4)
        val shift=Destination(d,a).change(item)
        val t=table.copy(shifts=listOf(shift))
        val target=t.lessons().first{it.key==item.key}
        val now=target.window(t,zone).start+120000
        assertNull(Book(listOf(t)).liveTarget(key,now,zone))
        assertEquals(target,Book(listOf(t)).liveTarget(target.trackingKey(t),now,zone))
    }
    @Test fun roomTransitionRespectsPrivacyAndOverlap(){
        val next=table.lessons()[1].copy(course=b.copy(customStart=600))
        val rows=listOf(item,next)
        assertEquals("转场 · 西303",table.breakLabel(next,rows,today,590))
        assertEquals("课间 · 下一节",table.copy(style=Style(showRoom=false)).breakLabel(next,rows,today,590))
        assertNull(table.breakLabel(next,rows,today,570))
        assertNull(table.breakLabel(next,rows,today,600))
        assertNull(table.breakLabel(next,rows,today.plusDays(1),590))
        assertEquals(2,table.inProgress(listOf(item,item.copy(course=a.copy(id=newId()))),today,560).size)
    }
}
