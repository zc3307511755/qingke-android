package app.qingke.timetable
import android.graphics.*
import app.qingke.timetable.core.*
import app.qingke.timetable.exchange.*
import app.qingke.timetable.ui.offline
import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.*
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

class VisionTest {
    @Test fun onDeviceModel()=runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        for(dark in listOf(false,true)){
            val bmp=Bitmap.createBitmap(1500,1600,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(bmp)
            canvas.drawColor(if(dark)Color.BLACK else Color.WHITE)
            val p=Paint(Paint.ANTI_ALIAS_FLAG)
            p.color=Color.GRAY
            for(i in 0..5)canvas.drawLine(i*300f,0f,i*300f,1600f,p)
            for(i in 0..4)canvas.drawLine(0f,i*400f,1500f,i*400f,p)
            p.color=if(dark)Color.WHITE else Color.BLACK
            p.textSize=40f
            fun draw(x:Int,y:Int,lines:List<String>){
                lines.forEachIndexed { i,text->canvas.drawText(text,x*300+28f,y*400+76f+60*i,p) }
            }
            draw(0,0,listOf("高等数学","张老师","A101","1-2节","1-16周"))
            draw(2,2,listOf("大学英语","李老师","B203","3节","1-8周"))
            val file=File(ctx.filesDir,if(dark)"dark.png" else "light.png")
            file.outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)}
            val words=withTimeout(45000){offline(ctx,bmp)}
            val drafts=recognizeGrid(words,Grid(5,4),Term())
            android.util.Log.i("QKTest","dark=$dark "+drafts.map{it.course.toString()+" "+it.review})
            assertEquals(2,drafts.size)
            val a=drafts[0].course
            val z=drafts[1].course
            assertEquals(listOf(1,2,16),listOf(a.first,a.last,a.weeks.size))
            assertEquals(listOf(3,3,8),listOf(z.first,z.last,z.weeks.size))
            assertEquals(listOf("张老师","A101","李老师","B203"),listOf(a.teacher,a.room,z.teacher,z.room))
            assertTrue(words.isNotEmpty())
            assertTrue(drafts.any{it.course.name.contains("数学") && it.course.weekday==1})
            assertTrue(drafts.any{it.course.name.contains("英语") && it.course.weekday==3})
        }
    }
}
