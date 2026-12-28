package app.qingke.timetable

import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import app.qingke.timetable.system.*
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SeriesDeviceTest{
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val ctx=runner.targetContext
    private val nm=ctx.getSystemService(NotificationManager::class.java)

    @Test fun vivoReportsOnlyWhatWasObserved(){
        val promoted=TrackingReport(Presentation.PROMOTED,true,true,true,NotificationManager.IMPORTANCE_HIGH)
        assertTrue(promoted.surfaceAdvice(VisibleSurface.CHIP,true,true).contains("状态栏胶囊"))
        assertTrue(promoted.surfaceAdvice(VisibleSurface.SHADE,true,true).contains("未观察到原子岛"))
        assertTrue(promoted.surfaceAdvice(VisibleSurface.ISLAND,true,true).contains("你看到"))
        assertTrue(promoted.surfaceAdvice(VisibleSurface.NONE,false,true).contains("允许"))
        assertFalse(promoted.surfaceAdvice(VisibleSurface.CHIP,true,false).contains("原子岛"))
    }
    @Test fun trialDuringRecessAndPrivacy()=runBlocking{
        val now=LocalDateTime.now()
        val m=now.hour*60+now.minute
        val day=now.toLocalDate()
        check(ctx.notificationsOK() && m in 12..1349)
        val course=Course(name="本机课程名",teacher="保密教师",note="课表备注",room="测试楼302",weeks=listOf(1),weekday=day.dayOfWeek.value)
        val table=Term(startDate=day.toString(),courses=listOf(course),periods=listOf(Period(m-10,m-2),Period(m+3,m+48)))
        val lesson=table.lessons().single()
        val db=Store.get(ctx)
        val old=db.load()
        val book=Book(listOf(table))
        fun live()=nm.activeNotifications.singleOrNull{it.tag=="pinned-course"}?.notification
        try{
            db.update{book}
            TrialStore.clear(ctx)
            assertTrue(LessonNotice.pin(ctx,book,lesson))
            withTimeout(6000){while(live()==null)delay(100)}
            val note=requireNotNull(live())
            assertEquals(lesson.window(table).end,note.`when`)
            assertTrue(note.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)!!.contains("课间休息"))
            assertTrue(note.extras.getString(Notification.EXTRA_TEXT)!!.contains(timeText(m+3)))
            assertNull(TrialStore.read(ctx))
            assertTrue(TrialStore.begin(ctx))
            TrialStore.returnToApp(ctx)
            val trial=TrialStore.read(ctx)!!
            assertNotNull(trial.after)
            TrialStore.mark(ctx,trial.started,VisibleSurface.SHADE)
            val summary=TrialStore.read(ctx)!!.summary()
            assertTrue(summary.contains("仅通知栏"))
            assertFalse(listOf(course.name,course.teacher,course.note,course.room,course.id).any{summary.contains(it)})
            assertFalse(TrialStore.read(ctx)!!.ended)
            LessonNotice.stop(ctx)
            assertTrue(TrialStore.read(ctx)!!.ended)
            assertFalse(LessonNotice.retry(ctx))
            assertNull(TrialStore.read(ctx,trial.started+86400000L))
            assertNull(TrialStore.read(ctx))
        }finally{
            TrialStore.clear(ctx)
            LessonNotice.stop(ctx)
            db.update{old}
            ReminderReceiver.refresh(ctx)
        }
        Unit
    }

    private fun save(name:String,bitmap:Bitmap){
        if(InstrumentationRegistry.getArguments().getString("capture")!="yes")return
        File(ctx.getExternalFilesDir(null),name+".png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun renderWidgetsInBothThemes(){
        val at=LocalDate.of(2026,12,21).atTime(8,56)
        val term=Term(name="冬季课表",startDate=at.toLocalDate().toString(),courses=listOf(
            Course(name="高等数学",room="A101"),Course(name="大学英语",first=3,last=4,room="B203",color=1),
            Course(name="计算机网络",first=5,last=6,room="实验楼 302",color=2),
            Course(name="线性代数",weekday=2,first=3,last=4,room="西 202",color=3),
            Course(name="大学英语",weekday=3,room="B203",color=1),
            Course(name="设计基础",weekday=4,first=5,last=6,room="艺 302",color=5),
            Course(name="体育",weekday=5,first=3,last=4,room="操场",color=4)
        ))
        val id=19008
        val review=if(InstrumentationRegistry.getArguments().getString("capture")=="yes"){
            Bitmap.createBitmap(720,624,Bitmap.Config.ARGB_8888)
        }else null
        val sheet=review?.let{Canvas(it).apply{drawColor(0xffd6ded9.toInt())}}
        try{
            for(dark in listOf(false,true)){
                val mode=if(dark)"ink" else "paper"
                val left=if(dark)369 else 15
                fun include(b:Bitmap,y:Int,h:Int){
                    sheet?.drawBitmap(b,null,android.graphics.Rect(left,y,left+336,y+h),
                        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                }
                ctx.getSharedPreferences("widgets",0).edit().putInt("theme:$id",if(dark)2 else 1).commit()
                for(weekly in listOf(false,true)){
                    val b=Widgets.render(term,weekly,340,if(weekly)255 else 183,dark,3,at)
                    save((if(weekly)"week-" else "today-")+mode,b)
                    if(weekly)include(b,355,252) else include(b,160,181)
                    val small=Widgets.render(term,weekly,150,90,dark,2,at)
                    assertTrue(small.width==300)
                    save((if(weekly)"week-mini-" else "today-mini-")+mode,small)
                }
                runner.runOnMainSync{
                    for((width,height) in listOf(160 to 64,270 to 104,340 to 192)){
                        val now=at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        val (v,target)=NextWidget.renderClock(ctx,id,term,false,now,true,height,20,width)
                        assertEquals(now+240000L,target)
                        val view=v.apply(ctx,FrameLayout(ctx))
                        fun exact(dp:Int)=View.MeasureSpec.makeMeasureSpec((dp*ctx.resources.displayMetrics.density).toInt(),View.MeasureSpec.EXACTLY)
                        view.measure(exact(width),exact(height))
                        view.layout(0,0,view.measuredWidth,view.measuredHeight)
                        val info=view.findViewById<TextView>(R.id.clock_detail)
                        assertTrue(info.text.contains("09:00"))
                        assertTrue(info.bottom<=view.height)
                        val b=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                        view.draw(Canvas(b))
                        save("next-$width-$mode",b)
                        if(width==270)include(b,17,129)
                    }
                }
            }
            review?.let{save("review-both",it)}
        }finally{ctx.getSharedPreferences("widgets",0).edit().remove("theme:$id").apply()}
    }
}
