package app.qingke.timetable

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.*
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.system.*
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WidgetLayoutTest {
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val ctx=runner.targetContext
    private val at=LocalDateTime.of(2026,12,21,8,12)
    private val classA=Course(name="工程流体力学及实验",room="实验楼 302")
    private val term=Term(name="冬季课表",startDate=at.toLocalDate().toString(),
        courses=listOf(classA,Course(name="计算机网络",first=3,last=4,room="B203")))

    private fun capture(name:String,b:Bitmap){
        if(InstrumentationRegistry.getArguments().getString("capture")!="yes")return
        File(ctx.getExternalFilesDir(null),"review-$name.png").outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun clockFitsLauncherCellsAndLargeFonts(){
        val now=at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val scaled=ctx.createConfigurationContext(Configuration(ctx.resources.configuration).apply{fontScale=1.5f})
        runner.runOnMainSync{
            for(c in listOf(ctx,scaled)){
                val host=FrameLayout(c)
                val density=c.resources.displayMetrics.density
                fun spec(dp:Int)=View.MeasureSpec.makeMeasureSpec((dp*density).toInt(),View.MeasureSpec.EXACTLY)
                for((w,h) in listOf(160 to 64,208 to 88,228 to 104,300 to 133,340 to 163,340 to 192)){
                    val view=NextWidget.renderClock(c,8310,term,false,now,true,h,20,w).first.apply(c,host)
                    view.measure(spec(w),spec(h))
                    view.layout(0,0,view.measuredWidth,view.measuredHeight)
                    val bounds=android.graphics.Rect()
                    for(id in listOf(R.id.clock_label,R.id.clock_timer,R.id.clock_title,R.id.clock_detail,R.id.clock_follow)){
                        val child=view.findViewById<TextView>(id)
                        if(child.visibility!=View.VISIBLE)continue
                        child.getDrawingRect(bounds)
                        (view as FrameLayout).offsetDescendantRectToMyCoords(child,bounds)
                        assertTrue("$w × $h  ${child.text}  $bounds",bounds.top>=0 && bounds.bottom<=view.height && bounds.right<=view.width)
                        if(id==R.id.clock_timer){
                            assertTrue(child.text.toString(),child.paint.measureText(child.text.toString())<=child.width+1f)
                        }
                    }
                    val b=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                    view.draw(Canvas(b))
                    capture("clock-$w-$h-"+(if(c==ctx)"normal" else "large"),b)
                }
            }
        }
    }

    @Test fun scheduleRespectsRoomsAndCompactFallback(){
        val hidden=term.copy(style=term.style.copy(showRoom=false))
        val redacted=hidden.copy(courses=hidden.courses.map{it.copy(room="新的地点")})
        for(week in listOf(false,true)){
            for((w,h) in listOf(150 to 90,250 to 115,340 to 228)){
                val b=Widgets.render(hidden,week,w,h,false,2,at)
                assertTrue(b.sameAs(Widgets.render(redacted,week,w,h,false,2,at)))
                assertEquals(0,b.getPixel(0,0))
                assertEquals(255,b.getPixel(w,h) ushr 24)
                capture("hidden-$week-$w",b)
            }
            val empty=term.copy(courses=emptyList())
            assertFalse(Widgets.render(empty,week,210,105).sameAs(Widgets.render(null,week,210,105)))
        }
        val seven=term.copy(courses=(1..7).map{classA.copy(weekday=it,id=newId(),name="计算机网络")})
        capture("seven",Widgets.render(seven,true,300,200,false,2,at))
    }
}
