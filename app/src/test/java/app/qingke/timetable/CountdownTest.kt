package app.qingke.timetable

import app.qingke.timetable.core.*
import app.qingke.timetable.update.*
import app.qingke.timetable.data.json
import java.time.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CountdownTest {
    private val day=LocalDate.of(2027,3,1)
    private val first=Course(name="英语",weeks=listOf(1),customStart=500,customEnd=540)
    private val next=Course(name="高数",weeks=listOf(1),first=3,last=4)
    private val t=Term(startDate=day.toString(),courses=listOf(first,next))
    private val rows=t.lessons()

    @Test fun upcomingAndInClass(){
        val before=t.clockFor(rows.first(),day,499,rows,ZoneOffset.UTC)
        assertEquals("距上课",before.caption)
        assertEquals(2,before.remaining)
        assertEquals(day.atTime(8,20).toInstant(ZoneOffset.UTC).toEpochMilli(),before.at)
        val started=t.clockFor(rows.first(),day,500,rows,ZoneOffset.UTC)
        assertEquals("距下课",started.caption)
        assertEquals(1,started.remaining)
        assertEquals(day.atTime(9,0).toInstant(ZoneOffset.UTC).toEpochMilli(),started.at)
        assertEquals(next,t.nextLesson(rows,day,540)?.course)
        assertNull(t.nextLesson(rows,day,1000))
    }
    @Test fun mutedAndMoved(){
        val moved=t.copy(shifts=listOf(Shift(ShiftKind.DAY,day.toString(),day.plusDays(1).toString())))
        val scheduled=moved.lessons()
        assertEquals("明天",moved.clockFor(scheduled[0],day,480,scheduled).caption)
        assertEquals(0,moved.clockFor(scheduled[0],day,480,scheduled).remaining)
        val prefs=Preferences(current=t.id,remind=true,countdown=true)
        val book=Book(listOf(moved),prefs=prefs)
        assertEquals(day.plusDays(1).atTime(8,20),book.alerts(day.atStartOfDay()).first().starts)
        assertTrue(book.copy(prefs=prefs.copy(muteDates=listOf(day.plusDays(1).toString()))).alerts(day.atStartOfDay()).isEmpty())
    }
    @Test fun tickBoundaries(){
        assertEquals("00:00",clockText(50L,100L))
        assertEquals("00:01",clockText(1001L,1000L))
        assertEquals("01:00",clockText(60000L,0))
        assertEquals("01:00:00",clockText(3600000,0))
    }
    @Test fun legacyPreferences(){
        assertFalse(json.fromJson("""{"remind":true}""",Preferences::class.java).countdown)
        assertTrue(json.fromJson("""{"nowLine":false}""",Style::class.java).showCountdown)
    }
    @Test fun offlineRetry(){
        assertFalse(autoDue(2_000_000,0,1_000_000))
        assertTrue(autoDue(2_800_000,0,1_000_000))
        assertFalse(autoDue(2_800_000,1_000_000,1_000_000))
        assertTrue(autoDue(86_401_000,1_000,999))
        assertTrue(autoDue(100,1_000,999))
    }
    @Test fun reverifyCachedPackage(){
        val info=Release("1.3.0","含中文和换行\n新版本",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        assertEquals(info,parseRelease(info.manifest()))
        val f=File.createTempFile("qingke",".apk")
        try{
            f.writeText("abc")
            runBlocking{recheck(info,f)}
            f.writeText("xyz")
            assertThrows(IllegalArgumentException::class.java){runBlocking{recheck(info,f)}}
            f.writeText("ab")
            assertThrows(IllegalArgumentException::class.java){runBlocking{recheck(info,f)}}
        }finally{f.delete()}
    }
}
