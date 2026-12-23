package app.qingke.timetable
import app.qingke.timetable.core.*
import app.qingke.timetable.exchange.*
import org.junit.Test
import org.junit.Assert.*
class GridTest {
    @Test fun sameSlotAndUnclear(){
        val input=listOf("高数","张老师","A101","1-2节","1-16周(单)","物理","李老师","B203","1-2节","1-16周(双)").mapIndexed{i,s->Word(s,.02f,.01f+.022f*i,.18f,.025f+.022f*i)}
        val rows=recognizeGrid(input+Word("美术",.82f,.7f,.96f,.72f),Grid(5,4),Term())
        assertEquals(3,rows.size)
        assertEquals("高数",rows[0].course.name)
        assertEquals("B203",rows[1].course.room)
        assertEquals(8,rows[0].course.weeks.size)
        assertEquals(2,rows[1].course.weeks.first())
        assertTrue(rows.last().issue.isNotBlank())
    }
}
