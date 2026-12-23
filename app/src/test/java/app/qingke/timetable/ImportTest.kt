package app.qingke.timetable
import app.qingke.timetable.core.*
import app.qingke.timetable.exchange.*
import org.junit.Test
import org.junit.Assert.*
class ImportTest {
    val t=Term()
    val raw="课程名称,星期,节次,教室,周次\n数学,一,1-2,\"A,101\",\"1,3,5\"\n数学,1,1-2,\"A,101\",1-7单\n物理,1,2,B,3\n英语,周三,1,B,1-20双"
    @Test fun csvRoundTrip(){
        val input=csv(raw,t)
        val report=review(t,input,false)
        assertEquals(4,report.added)
        assertEquals(3,report.duplicates)
        assertEquals(2,report.conflicts)
        val next=report.confirmed()
        assertEquals("A,101",next.courses.first().room)
        assertEquals(listOf(7),next.courses[1].weeks)
        assertEquals(0,review(next,csv(raw,next),false).added)
        assertEquals(4,review(next,csv(raw,next),true).added)
    }
    @Test fun rejectBad(){
        assertThrows(IllegalArgumentException::class.java){review(t,emptyList(),true).confirmed()}
        val wrong=csv(raw+"\n无效,8,25,B,4",t)
        assertEquals(1,review(t,wrong,true).errors)
        assertThrows(IllegalArgumentException::class.java){review(t,wrong,true).confirmed()}
        assertThrows(IllegalStateException::class.java){csv(raw+"\"",t)}
        assertTrue(parseWeeks("2-70",20).isEmpty())
    }
    @Test fun clocksAndEncoding(){
        val file="课程名,星期,开始时间,结束时间,周数\n体育,周日,08:20,09:15,1-5周(单)、8-10双"
        val c=csv(decode(file.toByteArray(charset("GB18030"))),t).single().course
        assertEquals(listOf(1,3,5,8,10),c.weeks)
        assertEquals(500,c.customStart)
        assertEquals(2,c.last)
    }
}
