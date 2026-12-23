package app.qingke.timetable
import app.qingke.timetable.core.*
import app.qingke.timetable.exchange.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class SchoolTest {
    @Test fun replay(){
        for(v in Campus.entries){
            val text=File("../样本/${v.title}虚构学期.html").readText()
            val t=Term()
            val rows=schoolDrafts(t,v,fromHtml(text))
            val result=review(t,rows,false).confirmed()
            val c=result.courses
            assertEquals(6,c.size)
            assertEquals(listOf(8,8,7,16,8,16),c.map{it.weeks.size})
            assertEquals(listOf(1,1,3,2,4,5),c.map{it.weekday})
            assertEquals(listOf("A101","B202","C301","操场","C203","D401"),c.map{it.room})
            assertEquals(listOf("张老师","王老师","李老师","赵老师","李老师","周老师"),c.map{it.teacher})
            assertEquals(listOf(2,2,2,3,3,5),c.map{it.last})
            assertEquals(63,result.lessons().size)
        }
    }
    @Test fun rejectLoginAndForeignUrls(){
        assertThrows(IllegalArgumentException::class.java){schoolDrafts(Term(),Campus.ZF,fromHtml("<form>登录</form>"))}
        assertThrows(IllegalArgumentException::class.java){schoolUrl("https://example.edu.cn.example.org/")}
        assertThrows(IllegalArgumentException::class.java){schoolUrl("http://example.edu.cn")}
    }
}
