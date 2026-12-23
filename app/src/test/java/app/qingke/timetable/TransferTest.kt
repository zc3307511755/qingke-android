package app.qingke.timetable
import app.qingke.timetable.core.*
import app.qingke.timetable.exchange.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.io.File
class TransferTest{
    val c=Course(name="高数",room="A101",teacher="周老师",weeks=listOf(1,3),note="私人笔记")
    val t=Term(name="秋季学期",startDate="2026-09-07",courses=listOf(c),shifts=listOf(Shift(ShiftKind.SINGLE,"2026-09-21","2026-09-26",c.id,3)))
    val book=Book(listOf(t,Term(name="另一张课表",startDate="2027-03-01").example()),listOf(Agenda(title="社团面试",date="2026-09-16",advance=20)),Preferences(current=t.id,remind=true))
    @Test fun restoreBoth(){
        assertEquals(book,Transfer.restore(Transfer.backup(book)))
        assertThrows(Exception::class.java){Transfer.restore(Transfer.share(t))}
        val damaged=String(Transfer.backup(book)).replace("\"version\":1","\"version\":2").toByteArray()
        assertThrows(Exception::class.java){Transfer.restore(damaged)}
        assertThrows(Exception::class.java){Transfer.restore(damaged.take(30).toByteArray())}
    }
    @Test fun privacyAndTime(){
        val share=Transfer.share(t)
        val other=Transfer.receive(share)
        assertNotEquals(t.id,other.id)
        assertEquals(listOf("2026-09-07","2026-09-26"),other.lessons().map{it.date.toString()})
        val cal=Transfer.calendar(t,ZoneId.of("Asia/Shanghai"))
        listOf(String(share),String(cal)).forEach{data->
            listOf("社团面试","另一张课表","私人笔记","apiKey").forEach{assertFalse(data.contains(it))}
        }
        assertTrue("DTSTART:20260926T001000Z" in String(cal))
        assertTrue("DTEND:20260907T014500Z" in String(cal))
        assertFalse("20260921" in String(cal))
        val long=String(Transfer.calendar(t.copy(courses=listOf(c.copy(name="高数".repeat(50),room="A,B;C\nD")))))
        assertTrue(long.split("\r\n").all{it.toByteArray().size<=75})
        assertTrue("A\\,B\\;C\\nD" in long)
        System.getenv("QINGKE_EXAMPLES")?.let {folder->
            File(folder,"个人备份.qkb").writeBytes(Transfer.backup(book))
            File(folder,"秋季课表.qkt").writeBytes(share)
            File(folder,"秋季课程.ics").writeBytes(cal)
        }
    }
}
