package app.qingke.timetable

import android.app.NotificationManager
import android.app.Notification
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.qingke.timetable.core.*
import app.qingke.timetable.data.*
import app.qingke.timetable.exchange.Transfer
import app.qingke.timetable.system.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class MoveFlowTest {
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val ctx=runner.targetContext
    private val store=Store.get(ctx)
    private val device=UiDevice.getInstance(runner)
    private fun get(s:BySelector)=checkNotNull(device.wait(Until.findObject(s),7000)){"未找到 $s"}
    private fun tap(label:String){get(By.text(label)).click();device.waitForIdle(600)}
    private fun actual()=runBlocking{store.load().active()}

    @Test fun dragCancelConflictAndUndo(){
        check(BuildConfig.DEBUG)
        val before=runBlocking{store.load()}
        val original=Course(name="临时实验",weeks=listOf(1,2))
        val other=Course(name="调课冲突",weeks=listOf(1),weekday=4)
        val t=Term(courses=listOf(original,other))
        try{
            runBlocking{store.update{Book(listOf(t))}}
            ActivityScenario.launch<MainActivity>(android.content.Intent(ctx,MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)).use{
                fun drag(){
                    val a=get(By.descStartsWith("临时实验")).visibleBounds
                    val b=get(By.descStartsWith("调课冲突")).visibleBounds
                    device.drag(a.centerX(),a.centerY(),b.centerX(),a.centerY(),42)
                    get(By.textContains("时间重叠"))
                    assertEquals(t,actual())
                }
                drag()
                tap("取消")
                assertEquals(t,actual())
                drag()
                tap("确认调整")
                assertEquals(t,actual())
                tap("同时保留")
                get(By.text("撤销"))
                assertEquals(t.date(1,4),actual().lessons().single{it.key=="${original.id}@1"}.date)
                assertEquals(3,actual().lessons().size)
                tap("撤销")
                get(By.descStartsWith("临时实验"))
                assertEquals(t,actual())
                device.waitForIdle(1200)
                // At idle UiAutomation can still cache the pre-undo merged card.
                if(android.os.Build.VERSION.SDK_INT>=34)runner.uiAutomation.clearCache()
                // Wait for two distinct restored nodes, not the combined card whose
                // accessibility label also starts with the first course's name.
                val restoredOther=get(By.descStartsWith("调课冲突")).visibleBounds
                val restored=get(By.descStartsWith("临时实验")).visibleBounds
                assertTrue("未恢复原列 $restored / $restoredOther",restored.right<restoredOther.left)
                device.click(restored.centerX(),restored.centerY())
                get(By.text("临时实验"))
                assertFalse(device.hasObject(By.text("同一时段 · 2 门课")))
                tap("本次备注")
                get(By.clazz(android.widget.EditText::class.java)).text="report160"
                tap("保存")
                get(By.textContains("仅本次  report160"))
                assertTrue(actual().courses.single{it.id==other.id}.instanceNotes.isEmpty())
                assertEquals(listOf("report160",""),actual().lessons().filter{it.course.id==original.id}.map{it.instanceNote})
            }
        }finally{runBlocking{store.update{before};ReminderReceiver.refresh(ctx)}}
    }

    @Test fun widgetsUseMinutesThemesAndNoNotes()=runBlocking {
        val day=java.time.LocalDate.now()
        val c=Course(name="上半节",weekday=day.dayOfWeek.value,weeks=listOf(1),first=1,last=1,customStart=490,customEnd=510)
        val d=c.copy(name="下半节",id=newId(),customStart=510,customEnd=530,color=3)
        val t=Term(courses=listOf(c,d))
        val changed=t.withNote(t.lessons().first(),"私有")
        val db=androidx.room.Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        try{
            val edit=Destination(day,c.copy(customEnd=507)).change(t.lessons().first())
            val b=Book(listOf(changed.copy(shifts=listOf(edit))))
            db.writeBook(Transfer.restore(Transfer.backup(b)))
            assertEquals(b,db.readBook())
        }finally{db.close()}
        for(week in listOf(true,false)){
            val base=Widgets.render(t,week,340,260)
            assertTrue(base.sameAs(Widgets.render(changed,week,340,260)))
            assertFalse(base.sameAs(Widgets.render(t,week,340,260,true)))
            if(week)assertFalse(base.sameAs(Widgets.render(t.copy(courses=listOf(c.copy(customEnd=517),d)),true,340,260)))
            assertEquals(160,Widgets.render(t,week,130,80,true).height)
        }
        val p=ctx.getSharedPreferences("widgets",0)
        try{
            Widgets.bind(ctx,-160,t.id)
            Widgets.setTheme(ctx,-160,1)
            Widgets.setTheme(ctx,-161,2)
            assertEquals(1,Widgets.theme(ctx,-160))
            assertEquals(2,Widgets.theme(ctx,-161))
            assertEquals(t.id,Widgets.binding(ctx,-160))
        }finally{p.edit().remove("-160").remove("theme:-160").remove("theme:-161").apply()}
        Unit
    }

    @Test fun movingWithdrawsOldCountdownAndReplacesSchedule()=runBlocking{
        val now=LocalDateTime.now()
        val m=now.hour*60+now.minute
        org.junit.Assume.assumeTrue(ctx.notificationsOK() && m<1310)
        val before=store.load()
        val day=now.toLocalDate()
        val c=Course(name="提醒联动",weekday=day.dayOfWeek.value,weeks=listOf(1),customStart=m+6,customEnd=m+41,
            instanceNotes=mapOf(1 to "私人信息"))
        val t=Term(courses=listOf(c))
        val row=t.lessons().first()
        val shift=Destination(day,c.copy(customStart=m+65,customEnd=m+116)).change(row)
        val b=Book(listOf(t),prefs=Preferences(current=t.id,remind=true,countdown=true,endReminder=true))
        val nm=ctx.getSystemService(NotificationManager::class.java)
        val tag="live:c-${t.id}-${row.key}"
        fun live()=nm.activeNotifications.filter{it.tag==tag}
        val prefs=ctx.getSharedPreferences("alarms",0)
        try{
            store.update{b}
            ReminderReceiver.refresh(ctx)
            withTimeout(6000){while(live().isEmpty())delay(100)}
            assertFalse(live().single().notification.extras.getString(Notification.EXTRA_BIG_TEXT).orEmpty().contains("私人信息"))
            val old=prefs.getLong("due",0L)
            val shifted=b.withTerm(t.copy(shifts=listOf(shift)))
            store.update{shifted}
            ReminderReceiver.refresh(ctx)
            ReminderReceiver.refresh(ctx,old)
            withTimeout(6000){while(live().isNotEmpty())delay(100)}
            assertEquals(shifted.alerts(now).first().millis(),prefs.getLong("due",0L))
            store.update{b}
            repeat(2){ReminderReceiver.refresh(ctx)}
            withTimeout(6000){while(live().size!=1)delay(100)}
            assertEquals(old,prefs.getLong("due",0L))
            store.update{b.copy(prefs=b.prefs.copy(muteDates=listOf(day.toString())))}
            ReminderReceiver.refresh(ctx)
            withTimeout(6000){while(live().isNotEmpty())delay(100)}
            assertEquals(0L,prefs.getLong("due",1L))
        }finally{store.update{before};ReminderReceiver.refresh(ctx)}
    }
}
