package app.qingke.timetable

import app.qingke.timetable.core.*
import app.qingke.timetable.data.json
import org.junit.Assert.*
import org.junit.Test

class TimeAxisTest {
    private val term=Term()
    private fun lesson(a:Int,z:Int,day:Int=1,from:Int=-1,to:Int=-1)=
        Lesson(Course(name="测试",weekday=day,first=a,last=z,customStart=from,customEnd=to),1,term.date(1,day))
    private fun axis(vararg lessons:Lesson)=TimeAxis.week(term,lessons.toList(),500f,1f)
    @Test fun fourOutOfTwelve(){
        val day=axis(lesson(1,2),lesson(3,4))
        assertEquals(490,day.start)
        assertEquals(700,day.end)
        assertEquals(500f,day.height,.02f)
        assertEquals(4,day.ticks.count{it.number>0})
        assertEquals(500f*95/210,day.span(490,585),.02f)
    }
    @Test fun mixedRangeAndLunch(){
        val mixed=axis(lesson(1,4),lesson(5,8,2))
        assertEquals(1050,mixed.end)
        assertTrue(mixed.height>=499.9)
        assertTrue(mixed.span(700,840)>mixed.span(490,585))
        assertEquals(5,mixed.nearest(term.periods,840))
        assertEquals(4,mixed.nearest(term.periods,699))
        assertEquals(750,mixed.tapped(term,3,mixed.y(750)).customStart)
        assertEquals(8,mixed.tapped(term,3,mixed.y(1020)).first)
    }
    @Test fun unequalLengthsAndRoundTrip(){
        val changed=term.copy(periods=listOf(Period(480,510),Period(520,580)))
        val a=TimeAxis.week(changed,listOf(lesson(1,2)),400f,1f)
        assertEquals(2*a.span(480,510),a.span(520,580),.01f)
        for(i in 480..579)assertEquals(i,a.minuteAt(a.y(i)))
        assertEquals(2,a.tapped(changed,5,a.y(520)).first)
    }
    @Test fun sameNominalSlotDifferentMinutes(){
        val early=lesson(2,2,1,385,428)
        val late=lesson(2,2,1,428,460)
        val a=axis(early,late)
        assertEquals(385,a.start)
        assertEquals(460,a.end)
        assertEquals(2,term.timeBlocks(listOf(early,late)).size)
        assertEquals(1,term.timeBlocks(listOf(early,lesson(6,7,1,425,490))).size)
        assertEquals(405,a.tapped(term,2,a.y(406)).customStart)
    }
    @Test fun scrollingAndEmpty(){
        val a=TimeAxis.week(term,emptyList(),230f,1.8f)
        assertTrue(a.height>230)
        assertEquals(12,a.ticks.count{it.number>0})
        val wide=TimeAxis.week(term,listOf(lesson(3,4)),340f,1f,true)
        assertEquals(12,wide.ticks.count{it.number>0})
        assertEquals(605,axis(lesson(3,4)).start)
    }
    @Test fun legacyManualHeight(){
        val manual=json.fromJson("""{"cellHeight":88}""",Style::class.java)
        assertFalse(manual.fitsScreen)
        assertTrue(Style().fitsScreen)
        val a=TimeAxis.week(term.copy(style=manual),listOf(lesson(3,4)),380f,1f)
        assertEquals(88f,a.span(605,650),.01f)
        assertEquals(12,a.ticks.count{it.number>0})
    }
    @Test fun reverseDragAcrossLunch(){
        val axis=axis(lesson(1,8))
        val picked=axis.dragged(term,4,axis.y(905),axis.y(630))
        assertEquals(3,picked.first)
        assertEquals(6,picked.last)
        assertEquals(4,picked.weekday)
        assertEquals(605,picked.start(term))
        assertEquals(935,picked.end(term))
        val lunch=axis.dragged(term,2,axis.y(755),axis.y(792))
        assertEquals(755,lunch.customStart)
        assertEquals(795,lunch.customEnd)
    }
    @Test fun tinyCustomLesson(){
        val a=axis(lesson(1,8),lesson(4,4,3,752,753))
        assertTrue(a.span(752,753)>=41.99f)
        assertTrue(a.height<800)
        assertEquals(752,a.minuteAt(a.y(752)+1))
    }
}
