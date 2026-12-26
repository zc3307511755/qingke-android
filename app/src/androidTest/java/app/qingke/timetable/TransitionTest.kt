package app.qingke.timetable

import android.app.Notification
import android.app.NotificationManager
import android.widget.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.uiautomator.*
import app.qingke.timetable.ui.QingTheme
import app.qingke.timetable.ui.TrackingDiagnostics
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import app.qingke.timetable.system.*
import java.time.LocalDateTime
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class TransitionTest{
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val ctx=runner.targetContext
    private val nm=ctx.getSystemService(NotificationManager::class.java)
    private fun notes()=nm.activeNotifications.filter{it.tag=="pinned-course"}.map{it.notification}
    @Test fun latePreviewRefreshAndPrivateWidget()=runBlocking{
        val now=LocalDateTime.now()
        val m=now.hour*60+now.minute
        assumeTrue(ctx.notificationsOK() && m in 8..1360)
        val a=Course(name="本堂",room="西100",weeks=listOf(1),weekday=now.dayOfWeek.value,
            customStart=m-6,customEnd=m+6)
        val b=a.copy(id=newId(),name="下堂",room="东300",customStart=m+21,customEnd=m+69)
        val t=Term(startDate=now.toLocalDate().toString(),courses=listOf(a,b))
        val table=Book(listOf(t))
        val db=Store.get(ctx)
        val prior=db.load()
        try{
            db.update{table}
            assertTrue(LessonNotice.pin(ctx,table,t.lessons().first()))
            withTimeout(6000){while(notes().isEmpty())delay(100)}
            fun body()=notes().single().extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
            assertTrue(body().contains("东300"))
            val moved=t.copy(courses=listOf(a,b.copy(room="北900")))
            db.update{table.withTerm(moved)}
            ReminderReceiver.refresh(ctx)
            withTimeout(6000){while(!body().contains("北900"))delay(100)}
            assertFalse(body().contains("东300"))
            val hidden=moved.copy(style=Style(showRoom=false))
            db.update{table.withTerm(hidden)}
            ReminderReceiver.refresh(ctx)
            withTimeout(6000){while(body().contains("北900"))delay(100)}
            assertFalse(body().contains("西100"))
            assertFalse(notes().single().extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("西100"))
            val (widget,_)=NextWidget.renderClock(ctx,809,hidden,false,System.currentTimeMillis(),true,195)
            runner.runOnMainSync{
                val card=widget.apply(ctx,FrameLayout(ctx))
                val detail=card.findViewById<TextView>(R.id.clock_detail).text
                val follow=card.findViewById<TextView>(R.id.clock_follow).text
                assertFalse(detail.contains("西100"))
                assertTrue(follow.contains("下堂"))
                assertFalse(follow.contains("北900"))
            }
            val report=LessonNotice.status(ctx)
            val summary=report.summary(true,listOf("未追踪"),VisibleSurface.SHADE)
            assertTrue(summary.contains("用户目测 · 仅通知栏"))
            assertFalse(listOf("西100","北900","本堂","下堂").any{summary.contains(it)})
        }finally{LessonNotice.stop(ctx);db.update{prior};ReminderReceiver.refresh(ctx)}
        Unit
    }
    // Render the vendor guidance with a test-only UI input. Android state is never spoofed.
    @Test fun originGuideLayout(){
        check(BuildConfig.DEBUG)
        val d=UiDevice.getInstance(runner)
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            scenario.onActivity{activity->
                activity.setContent{ QingTheme(false){
                    Surface{
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                            verticalArrangement=Arrangement.spacedBy(9.dp)){
                            Text("模拟器 · vivo 指引布局测试")
                            TrackingDiagnostics(ctx.notificationsOK(),device=true)
                        }
                    }
                }}
            }
            assertTrue(d.wait(Until.hasObject(By.text("OriginOS · 实机对照")),5000))
            assertTrue(d.hasObject(By.textContains("暂未获得专用课程场景授权")))
            assertTrue(d.hasObject(By.text("复制诊断")))
            if(InstrumentationRegistry.getArguments().getString("capture")=="yes"){
                d.waitForIdle(700)
                d.takeScreenshot(java.io.File(ctx.getExternalFilesDir(null),"guide180.png"))
            }
        }
    }
    @Test fun promotionAndObservationSeparate(){
        assertTrue(isVivoDevice("iQOO","unknown"))
        assertTrue(isVivoDevice("other","VIVO"))
        val base=TrackingReport(Presentation.NORMAL,true,true,true,NotificationManager.IMPORTANCE_HIGH)
        assertTrue(base.advice(true,36).contains("暂未提升"))
        assertTrue(base.copy(permitted=false).advice(true,36).contains("未开放"))
        assertTrue(base.advice(false).contains("已关闭"))
        val chip=base.copy(actual=Presentation.PROMOTED)
        val summary=chip.summary(true,emptyList(),VisibleSurface.NONE)
        assertTrue(summary.contains("系统已提升"))
        assertTrue(summary.contains("用户目测 · 没有看到"))
        assertFalse(summary.contains("已适配"))
    }
}
