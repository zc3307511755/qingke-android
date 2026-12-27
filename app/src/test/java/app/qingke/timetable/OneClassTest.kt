package app.qingke.timetable

import app.qingke.timetable.core.*
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class OneClassTest {
    private val day=LocalDate.of(2026,12,28)
    private val now=day.atTime(8,5)
    private val c=Course(name="物理",room="A101",customStart=520,customEnd=565,weeks=listOf(1))
    private val t=Term(startDate=day.toString(),courses=listOf(c))
    private val before=t.lessons().single()
    private val newTime=Destination(day,c.copy(customStart=495,room="B305")).change(before)
    private val moved=t.copy(shifts=listOf(newTime))
    private val p=Preferences(current=t.id,advance=20,remind=true)
    private val change=SingleMove(t,moved)
    private val book=Book(listOf(moved),prefs=p)
    private fun query(minute:Int)=change.catchUp(book,day.atStartOfDay().plusMinutes(minute.toLong()))

    @Test fun onlyInsideNewWindow(){
        assertNull(query(474))
        val alert=requireNotNull(query(475))
        assertEquals(day.atTime(7,55),alert.at)
        assertEquals(before.key,alert.lesson!!.key)
        assertTrue(alert.message.contains("B305"))
        assertFalse(alert.message.contains("A101"))
        assertEquals(alert,query(494))
        assertNull(query(495))
    }
    @Test fun honorPreferencesAndStaleChanges(){
        for(prefs in listOf(p.copy(countdown=true),p.copy(remind=false),p.copy(advance=0),
            p.copy(muteDates=listOf(day.toString())),p.copy(advance=55))){
            assertNull(change.catchUp(book.copy(prefs=prefs),now))
        }
        assertNull(change.catchUp(book.withTerm(t),now))
        assertNull(change.catchUp(book.addTerm(Term()),now))
        assertNull(change.catchUp(book.withTerm(moved.copy(shifts=moved.shifts+newTime)),now))
    }
    @Test fun roomAndBatchAreNotCatchUp(){
        val same=t.copy(shifts=listOf(Destination(day,c.copy(room="D207")).change(before)))
        assertNull(SingleMove(t,same).catchUp(book.withTerm(same),now))
        val bulk=t.copy(shifts=listOf(newTime,newTime))
        assertNull(SingleMove(t,bulk).catchUp(book.withTerm(bulk),now))
        val swap=t.copy(shifts=listOf(newTime.copy(kind=ShiftKind.SWAP)))
        assertNull(SingleMove(t,swap).catchUp(book.withTerm(swap),now))
        val hidden=moved.copy(style=Style(showRoom=false))
        assertFalse(requireNotNull(SingleMove(t,hidden).catchUp(book.withTerm(hidden),now)).message.contains("B305"))
    }
    @Test fun nextDayMoveUsesOriginalWeek(){
        val original=t.copy(courses=listOf(c.copy(weekday=2)))
        val shifted=original.copy(shifts=listOf(Destination(day,c.copy(customStart=495)).change(original.lessons().single())))
        val alert=SingleMove(original,shifted).catchUp(book.withTerm(shifted),now)!!
        assertEquals(day,alert.lesson!!.date)
        assertEquals(1,alert.lesson!!.sourceWeek)
    }
    @Test fun longClassHasSeparateRecesses(){
        val periods=listOf(Period(480,525),Period(530,575),Period(575,620),Period(840,885))
        val table=t.copy(courses=listOf(Course(name="连堂",weeks=listOf(1),last=4)),periods=periods)
        val rows=table.lessons().single().phases(table,ZoneOffset.UTC)
        assertEquals(listOf(480,525,530,620,840,885),rows.map{((it.at/60000)%1440).toInt()})
        assertEquals(listOf(PhaseType.START,PhaseType.RECESS,PhaseType.RESUME,PhaseType.RECESS,PhaseType.RESUME,PhaseType.END),rows.map{it.type})
        assertEquals(rows.size,rows.distinctBy{it.key}.size)
    }
    @Test fun explicitTimeAndSingleRemainContinuous(){
        assertEquals(2,before.phases(t).size)
        val single=Lesson(Course(name="单节",first=2,last=2),1,day)
        assertEquals(2,single.phases(t).size)
        val pair=single.copy(course=single.course.copy(first=1))
        assertEquals(listOf("上课","课间","复课","下课"),pair.phases(t).map{it.type.title})
    }
}
