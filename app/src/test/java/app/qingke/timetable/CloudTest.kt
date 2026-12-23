package app.qingke.timetable
import app.qingke.timetable.core.*
import app.qingke.timetable.exchange.*
import app.qingke.timetable.data.json
import org.junit.Test
import org.junit.Assert.*
class CloudTest {
    @Test fun reviewOnly(){
        val text="""[{"name":"高数","weekday":1,"first":1,"last":2,"weeks":"1-16","room":"A102"},{"name":"英语","weekday":2,"first":1,"last":2,"weeks":[1,3],"room":"B205"}]"""
        val body=json.toJson(mapOf("choices" to listOf(mapOf("message" to mapOf("content" to text)))))
        val suggestions=modelResult(body,Term())
        val math=Course(name="高数",room="A101")
        val result=listOf(math)+suggestions[1].course
        assertEquals("A101",result.first().room)
        assertEquals("英语",result.last().name)
        assertEquals(math.copy(room="A102"),mergeField(math,suggestions[0].course,2))
        assertThrows(Exception::class.java){modelResult("{}",Term())}
    }
    @Test fun scope(){
        assertEquals("https://example.org/v1/chat/completions",endpoint("https://example.org/v1/"))
        listOf("http://host/","https://user@host","https://example.org/path?query","file:///tmp/x").forEach{
            assertThrows(Exception::class.java){endpoint(it)}
        }
    }
}
