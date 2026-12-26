package app.qingke.timetable

import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import app.qingke.timetable.system.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.LocalDateTime

class CapsuleFlowTest {
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val device=UiDevice.getInstance(runner)
    private val ctx=runner.targetContext
    private val store=Store.get(ctx)
    private val nm=ctx.getSystemService(NotificationManager::class.java)
    private fun find(s:BySelector)=checkNotNull(device.wait(Until.findObject(s),6500)){"找不到 $s"}
    private fun notices()=nm.activeNotifications.filter{it.tag=="pinned-course"}
    private fun waitUntil(check:()->Boolean)=runBlocking{withTimeout(5500){while(!check())delay(100)}}
    private fun scenario(overlap:Boolean,action:(Term)->Unit){
        check(BuildConfig.DEBUG)
        val now=LocalDateTime.now()
        val m=now.hour*60+now.minute
        assumeTrue(m in 6..1410 && ctx.notificationsOK())
        val first=Course(name="实验甲",weekday=now.dayOfWeek.value,weeks=listOf(1),room="东101",
            customStart=m-5,customEnd=m+22,instanceNotes=mapOf(1 to "私密笔记"))
        val second=first.copy(id=newId(),name="实验乙",room="西202")
        val t=Term(startDate=now.toLocalDate().toString(),courses=if(overlap)listOf(first,second) else listOf(first))
        val old=runBlocking{store.load()}
        try{
            LessonNotice.stop(ctx)
            runBlocking{store.update{Book(listOf(t))}}
            ActivityScenario.launch(MainActivity::class.java).use{action(t)}
        }finally{
            LessonNotice.stop(ctx)
            runBlocking{store.update{old};ReminderReceiver.refresh(ctx)}
        }
    }
    @Test fun startAndStopInOneTap()=scenario(false){t->
        find(By.text("追踪")).click()
        find(By.text("停止"))
        waitUntil{notices().size==1}
        val n=notices().single().notification
        assertEquals("实验甲",n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(100,n.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertTrue(n.extras.getInt(Notification.EXTRA_PROGRESS) in 1..99)
        assertFalse(n.extras.toString().contains("私密笔记"))
        assertFalse(n.publicVersion.extras.toString().contains("东101"))
        assertEquals(t.lessons().single().window(t).end,n.`when`)
        if(android.os.Build.VERSION.SDK_INT<36)assertEquals(Presentation.NORMAL,LessonNotice.status(ctx).actual)
        find(By.text("停止")).click()
        waitUntil{notices().isEmpty() && LessonNotice.status(ctx).actual==Presentation.IDLE}
        runner.waitForIdleSync()
        device.waitForIdle(1000)
        find(By.text("追踪"))
        runBlocking{ReminderReceiver.refresh(ctx)}
        assertEquals(Presentation.IDLE,LessonNotice.status(ctx).actual)
    }
    @Test fun chooseConflictThenSwitchAndRejectStaleStop()=scenario(true){t->
        find(By.text("选择")).click()
        find(By.text("选择要追踪的课程"))
        assertTrue(notices().isEmpty())
        find(By.textStartsWith("实验乙  西202")).click()
        waitUntil{notices().singleOrNull()?.notification?.extras?.getString(Notification.EXTRA_TITLE)=="实验乙"}
        find(By.text("实验乙 · 西202"))
        val (widget,_)=NextWidget.renderClock(ctx,801,t,false,System.currentTimeMillis(),true)
        runner.runOnMainSync{
            val card=widget.apply(ctx,android.widget.FrameLayout(ctx))
            assertEquals("实验乙",card.findViewById<android.widget.TextView>(R.id.clock_title).text.toString())
            assertTrue(card.findViewById<android.widget.TextView>(R.id.clock_detail).text.contains("西202"))
        }
        val old=notices().single().notification.actions.single().actionIntent
        val a=t.lessons().first{it.course.name=="实验甲"}
        assertTrue(LessonNotice.pin(ctx,Book(listOf(t)),a))
        waitUntil{notices().singleOrNull()?.notification?.extras?.getString(Notification.EXTRA_TITLE)=="实验甲"}
        old.send()
        device.waitForIdle(650)
        assertTrue(LessonNotice.pinned(ctx,t,a))
        val n=notices().single().notification
        n.deleteIntent.send()
        waitUntil{notices().isEmpty()}
        runBlocking{ReminderReceiver.refresh(ctx)}
        assertEquals(Presentation.IDLE,LessonNotice.status(ctx).actual)
    }
}
