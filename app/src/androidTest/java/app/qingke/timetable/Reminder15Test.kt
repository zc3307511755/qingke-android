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
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class Reminder15Test{
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val ctx=runner.targetContext
    private val nm=ctx.getSystemService(NotificationManager::class.java)
    private val db=Store.get(ctx)
    private val device=UiDevice.getInstance(runner)
    private val now=LocalDateTime.now()
    private val day=now.toLocalDate()
    private val minute=now.hour*60+now.minute
    private val course=Course(name="通知直达验证",room="C306",teacher="测老师",weekday=day.dayOfWeek.value,
        weeks=listOf(1),customStart=(minute-5).coerceAtLeast(0),customEnd=(minute+15).coerceAtMost(1439))
    private val table=Term(startDate=day.toString(),courses=listOf(course))
    private val book=Book(listOf(table))
    private fun checkNotification(tag:String)=nm.activeNotifications.firstOrNull{it.tag==tag}
    private suspend fun waitFor(condition:()->Boolean)=withTimeout(7000){while(!condition())delay(125)}
    private fun tap(text:String){
        checkNotNull(device.wait(Until.findObject(By.text(text)),7000)){"找不到 $text"}.click()
        device.waitForIdle(500)
    }

    @Test fun explicitTrackingAndUnpin()=runBlocking {
        org.junit.Assume.assumeTrue(ctx.notificationsOK() && minute<1439)
        val prior=db.load()
        val lesson=table.lessons().single()
        val tag="pinned-course"
        try{
            db.update{book}
            ReminderReceiver.refresh(ctx)
            assertNull(checkNotification(tag))
            val later=lesson.copy(date=day.plusDays(1))
            assertFalse(LessonNotice.pin(ctx,book,later))
            assertTrue(LessonNotice.pin(ctx,book,lesson))
            waitFor{checkNotification(tag)!=null}
            val n=checkNotification(tag)!!.notification
            assertTrue(n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
            assertTrue(n.timeoutAfter in 1..900000)
            assertTrue(n.extras.getString(Notification.EXTRA_BIG_TEXT).orEmpty().contains("C306"))
            assertFalse(n.publicVersion.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("C306"))
            n.actions.single().actionIntent.send()
            waitFor{checkNotification(tag)==null}
            ReminderReceiver.refresh(ctx)
            assertNull(checkNotification(tag))
            assertTrue(LessonNotice.pin(ctx,book,lesson))
            waitFor{checkNotification(tag)!=null}
            val move=Destination(day,course.copy(room="新教室")).change(lesson)
            val relocated=table.copy(shifts=listOf(move))
            db.update{book.withTerm(relocated)}
            ReminderReceiver.refresh(ctx)
            waitFor{checkNotification(tag)?.notification?.extras?.getString(Notification.EXTRA_TEXT)?.contains("新教室")==true}
            assertTrue(LessonNotice.pinned(ctx,relocated,relocated.lessons().single()))
            val cancelled=move.copy(kind=ShiftKind.CANCEL_ONE)
            db.update{book.withTerm(table.copy(shifts=listOf(cancelled)))}
            ReminderReceiver.refresh(ctx)
            waitFor{checkNotification(tag)==null}
            db.update{book}
            ReminderReceiver.refresh(ctx)
            assertFalse(LessonNotice.pinned(ctx,table,lesson))
            assertNull(checkNotification(tag))
            assertTrue(LessonNotice.pin(ctx,book,lesson))
            db.update{book.withTerm(table.copy(courses=emptyList()))}
            ReminderReceiver.refresh(ctx)
            waitFor{checkNotification(tag)==null}
        }finally{LessonNotice.stop(ctx);db.update{prior};ReminderReceiver.refresh(ctx)}
        Unit
    }
    @Test fun diagnosticsSendTestAndSearch(){
        check(BuildConfig.DEBUG)
        try{
            ActivityScenario.launch(MainActivity::class.java).use{
                tap("我的")
                tap("提醒与桌面组件")
                tap("发送测试通知")
                runBlocking{waitFor{checkNotification("test")!=null}}
                nm.cancel("test",15016)
                tap("查看诊断")
                assertTrue(device.wait(Until.hasObject(By.textStartsWith("通知及类别")),5000))
                device.pressBack()
                assertTrue(device.wait(Until.hasObject(By.text("课表管理")),6000))
                tap("课表")
                checkNotNull(device.wait(Until.findObject(By.desc("导入课程")),5000)).click()
                tap("教务系统")
                val input=checkNotNull(device.wait(Until.findObject(By.clazz(android.widget.EditText::class.java)),5000))
                input.text="ncu"
                tap("南昌大学")
                assertTrue(device.wait(Until.hasObject(By.text("南昌大学 · 强智")),5000))
                assertTrue(device.hasObject(By.textContains("jwpt.ncu.edu.cn")))
            }
        }finally{nm.cancel("test",15016)}
    }
    @Test fun lessonTapAndStaleRoute(){
        check(BuildConfig.DEBUG)
        val prior=runBlocking{db.load()}
        val lesson=table.lessons().single()
        try{
            runBlocking{db.update{book}}
            ActivityScenario.launch(MainActivity::class.java).use{scenario->
                scenario.onActivity{LessonNotice.open(it,table,lesson).send()}
                assertTrue(device.wait(Until.hasObject(By.desc("编辑课程")),7000))
                assertTrue(device.hasObject(By.textContains("C306")))
                scenario.onActivity{LessonNotice.open(it,table,lesson.copy(sourceWeek=6)).send()}
                assertTrue(device.wait(Until.gone(By.desc("编辑课程")),5000))
            }
        }finally{runBlocking{db.update{prior};ReminderReceiver.refresh(ctx)}}
    }
}
