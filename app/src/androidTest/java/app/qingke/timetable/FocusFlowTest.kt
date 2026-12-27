package app.qingke.timetable

import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import app.qingke.timetable.system.*
import app.qingke.timetable.ui.*
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class FocusFlowTest {
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val ctx=runner.targetContext
    private val store=Store.get(ctx)
    private val device=UiDevice.getInstance(runner)
    private val nm=ctx.getSystemService(NotificationManager::class.java)
    private fun awaitReady(test:()->Boolean){
        repeat(60){if(test())return;Thread.sleep(100)}
        assertTrue("等待设备状态变化超时",test())
    }
    private fun screen()=ActivityScenario.launch<MainActivity>(
        Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    @Test fun moveInsideAlertWindow() {
        check(BuildConfig.DEBUG && ctx.notificationsOK())
        val before=runBlocking{store.load()}
        val now=LocalDateTime.now()
        val m=now.hour*60+now.minute
        check(m in 6..1350)
        val d=now.toLocalDate()
        val c=Course(name="大学英语",room="B203",weekday=d.dayOfWeek.value,weeks=listOf(1),customStart=m+35,customEnd=m+80)
        val t=Term(courses=listOf(c))
        val l=t.lessons().single()
        val book=Book(listOf(t),prefs=Preferences(current=t.id,remind=true,countdown=false,advance=20))
        val tag=book.alerts(now).single().key
        fun shown()=nm.activeNotifications.filter{it.tag==tag}
        try {
            runBlocking{store.update{book};ReminderReceiver.refresh(ctx)}
            assertTrue(shown().isEmpty())
            screen().use { activity->
                awaitReady{device.hasObject(By.desc("添加课程"))}
                activity.onActivity{
                    val b=ViewModelProvider(it)[Board::class.java]
                    b.open(Change(l,Destination(d,c.copy(customStart=m+10,room="B305"))))
                }
                val button=checkNotNull(device.wait(Until.findObject(By.text("确认调整")),5000))
                device.waitForIdle(700)
                button.click()
                awaitReady{store.state.value?.active()?.shifts?.size==1}
                repeat(30){if(shown().isEmpty())Thread.sleep(100)}
                assertEquals("提前进入提醒窗口应有一条普通提醒",1,shown().size)
                val n=shown().single()
                assertTrue(n.notification.extras.getString(android.app.Notification.EXTRA_TEXT)!!.contains("B305"))
                runBlocking{repeat(2){ReminderReceiver.refresh(ctx)}}
                assertEquals(n.postTime,shown().single().postTime)
                checkNotNull(device.wait(Until.findObject(By.text("撤销")),2000)).click()
                awaitReady{store.state.value?.active()?.shifts?.isEmpty()==true && shown().isEmpty()}
            }
        }finally{
            nm.cancel(tag,tag.hashCode())
            runBlocking{store.update{before};ReminderReceiver.refresh(ctx)}
        }
    }

    @Test fun showChosenClass() {
        val now=LocalDateTime.now()
        val day=now.toLocalDate()
        val m=now.hour*60+now.minute
        val courses=listOf("大学物理","高等数学").map{Course(name=it,weeks=listOf(1),
            weekday=day.dayOfWeek.value,customStart=m-5,customEnd=m+38)}
        val t=Term(courses=courses)
        val chosen=t.lessons().last()
        val old=runBlocking{store.load()}
        val book=Book(listOf(t))
        try{
            runBlocking{store.update{book}}
            assertTrue(LessonNotice.pin(ctx,book,chosen))
            val tracked=ctx.getSharedPreferences("alarms",0).getString("tracking",null)
            assertEquals(chosen,t.moment(t.lessons(),day,m,tracked).item)
            val bitmap=Widgets.render(t,false,218,82,false,2,now,tracked)
            if(InstrumentationRegistry.getArguments().getString("capture")=="yes"){
                File(ctx.getExternalFilesDir(null),"chosen.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
            }
            val unselected=Widgets.render(t,false,218,82,false,2,now)
            assertFalse("追踪第二门后，组件应随选择变化",bitmap.sameAs(unselected))
            val first=t.lessons().first().trackingKey(t)
            assertFalse(bitmap.sameAs(Widgets.render(t,false,218,82,false,2,now,first)))
            assertTrue(unselected.sameAs(Widgets.render(t,false,218,82,false,2,now,"other/$tracked")))
            val tap=openApp(ctx,777,0,t.id,focusNow=true)
            screen().use{ activity->
                awaitReady{device.hasObject(By.desc("添加课程"))}
                activity.onActivity {tap.send()}
                awaitReady{device.hasObject(By.desc("编辑课程"))}
                activity.onActivity{assertEquals(listOf(chosen),ViewModelProvider(it)[Board::class.java].details)}
                LessonNotice.stop(ctx)
                activity.onActivity{tap.send()}
                awaitReady{device.hasObject(By.text("同一时段 · 2 门课"))}
                activity.onActivity{ a->
                    a.startActivity(Intent(a,MainActivity::class.java).putExtra("term",t.id)
                        .putExtra("tab",0).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
                }
                device.waitForIdle(700)
                activity.onActivity{assertEquals(t.lessons(),ViewModelProvider(it)[Board::class.java].details)}
            }
        }finally{
            LessonNotice.stop(ctx)
            runBlocking{store.update{old};ReminderReceiver.refresh(ctx)}
        }
    }
}
