package app.qingke.timetable

import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import app.qingke.timetable.system.*
import kotlinx.coroutines.*
import java.time.*
import org.junit.Assert.*
import org.junit.Assume.*
import org.junit.Test

/** Opt in on a dedicated emulator with both permissions already granted. */
class AlarmTimingTest {
    private fun minutesToMidnight(t:LocalDateTime)=1440-t.hour*60-t.minute
    @Test fun realDispatch()=runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(InstrumentationRegistry.getArguments().getString("timing")=="yes")
        assumeTrue(ctx.notificationsOK() && ctx.exactOK())
        val now=LocalDateTime.now()
        val due=now.plusSeconds(12).withSecond(0).withNano(0).plusMinutes(1)
        val target=due.plusMinutes(20)
        assumeTrue(minutesToMidnight(target)>10)
        val d=target.toLocalDate()
        val minutes=target.hour*60+target.minute
        val course=Course(name="晴课计时验证",weeks=listOf(1),weekday=d.dayOfWeek.value,customStart=minutes,customEnd=minutes+10)
        val initial=Term(startDate=d.toString(),courses=listOf(course.copy(customStart=minutes+1)))
        val move=Destination(d,course).change(initial.lessons().single())
        val term=initial.copy(shifts=listOf(move))
        val data=Book(listOf(term),prefs=Preferences(current=term.id,remind=true))
        val store=Store.get(ctx)
        val previous=store.load()
        val nm=ctx.getSystemService(NotificationManager::class.java)
        val alert=data.alerts(now).first()
        try{
            store.update{data.withTerm(initial)}
            ReminderReceiver.refresh(ctx)
            val old=ctx.getSharedPreferences("alarms",0).getLong("due",0L)
            assertEquals(alert.millis()+60000L,old)
            store.update{data}
            ReminderReceiver.refresh(ctx)
            ReminderReceiver.refresh(ctx,old)
            assertEquals(alert.millis(),ctx.getSharedPreferences("alarms",0).getLong("due",0L))
            val tag=alert.key
            val notification=withTimeout(95000L){
                var found=nm.activeNotifications.find{it.tag==tag}
                while(found==null){delay(300);found=nm.activeNotifications.find{it.tag==tag}}
                found
            }
            val elapsed=notification.postTime-alert.millis()
            android.util.Log.i("QKTest","schedule="+alert.millis()+" received="+notification.postTime+" delayMs="+elapsed)
            assertTrue(elapsed in -500L..15000L)
            ReminderReceiver.refresh(ctx,alert.millis())
            assertEquals(1,nm.activeNotifications.count{it.tag==tag})
            assertEquals(notification.postTime,nm.activeNotifications.single{it.tag==tag}.postTime)
            nm.cancel(tag,tag.hashCode())
        }finally{store.update{previous};ReminderReceiver.refresh(ctx)}
    }
}
