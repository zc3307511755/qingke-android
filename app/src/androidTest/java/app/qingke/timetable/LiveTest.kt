package app.qingke.timetable

import android.app.*
import android.app.job.JobScheduler
import android.widget.*
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import app.qingke.timetable.system.*
import app.qingke.timetable.update.*
import java.time.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class LiveTest {
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val ctx=runner.targetContext

    @Test fun widgetCountdownAndPrivacy(){
        val d=LocalDate.of(2027,3,1)
        val t=Term(startDate=d.toString(),courses=listOf(Course(name="英语",room="A203",weeks=listOf(1))))
        val now=d.atTime(8,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun render(locked:Boolean,exact:Boolean,term:Term?=t):View{
            val (remote,target)=NextWidget.renderClock(ctx,10009,term,locked,now,exact)
            if(term!=null)assertEquals(now+600000L,target)
            lateinit var view:View
            runner.runOnMainSync{view=remote.apply(ctx,FrameLayout(ctx))}
            return view
        }
        val view=render(false,true)
        assertEquals("英语",view.findViewById<TextView>(R.id.clock_title).text.toString())
        assertTrue(view.findViewById<Chronometer>(R.id.clock_timer).isCountDown)
        assertEquals(View.GONE,render(false,false).findViewById<Chronometer>(R.id.clock_timer).visibility)
        val hidden=render(true,true)
        assertFalse(hidden.findViewById<TextView>(R.id.clock_detail).text.contains("A203"))
        assertFalse(hidden.findViewById<TextView>(R.id.clock_title).text.contains("英语"))
        assertTrue(render(false,true,null).findViewById<TextView>(R.id.clock_title).text.contains("绑定"))
    }
    @Test fun scheduleAndCancelBackground(){
        val jobs=ctx.getSystemService(JobScheduler::class.java)
        val enabled=ctx.updateSettings().enabled()
        try{
            assertTrue(configureJob(ctx,true))
            val job=jobs.allPendingJobs.single{it.service.className==UpdateJob::class.java.name}
            assertTrue(job.isPeriodic && job.isPersisted)
            assertTrue(configureJob(ctx,false))
            assertNull(jobs.getPendingJob(job.id))
            val prefs=ctx.updateSettings()
            val oldAuto=prefs.getBoolean("auto",true)
            try{
                prefs.edit().putBoolean("auto",true).putBoolean("background",true).apply()
                val scope=CoroutineScope(Dispatchers.Main)
                try{
                    Updates(ctx.applicationContext as Application,scope).resume()
                    assertNotNull(jobs.getPendingJob(job.id))
                }finally{scope.cancel()}
            }finally{prefs.edit().putBoolean("auto",oldAuto).putBoolean("background",enabled).apply()}
        }finally{configureJob(ctx,enabled)}
    }

    @Test fun countdownPostsRedactsAndWithdraws()=runBlocking {
        assumeTrue(ctx.notificationsOK())
        val nm=ctx.getSystemService(NotificationManager::class.java)
        val store=Store.get(ctx)
        val prior=store.load()
        val time=LocalDateTime.now().plusMinutes(5).withSecond(0).withNano(0)
        val minute=time.hour*60+time.minute
        assumeTrue(minute<1439)
        val day=time.toLocalDate()
        val c=Course(name="倒计时验证",room="C302",weeks=listOf(1),weekday=day.dayOfWeek.value,customStart=minute,customEnd=minute+1)
        val t=Term(startDate=day.toString(),courses=listOf(c))
        val b=Book(listOf(t),prefs=Preferences(current=t.id,remind=true,countdown=true))
        val tag="live:c-${t.id}-${c.id}@1"
        fun current()=nm.activeNotifications.firstOrNull{it.tag==tag}
        try{
            store.update{b}
            ReminderReceiver.refresh(ctx)
            withTimeout(5000){while(current()==null)delay(100)}
            val n=current()!!.notification
            assertEquals(time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),n.`when`)
            assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            assertTrue(n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
            assertEquals(Notification.VISIBILITY_PRIVATE,n.visibility)
            assertTrue(n.timeoutAfter in 1..300000L)
            assertFalse(n.publicVersion.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains(c.room))
            store.update{b.copy(prefs=b.prefs.copy(muteDates=listOf(day.toString())))}
            ReminderReceiver.refresh(ctx)
            withTimeout(5000){while(current()!=null)delay(100)}
        }finally{
            nm.cancel(tag,tag.hashCode())
            store.update{prior}
            ReminderReceiver.refresh(ctx)
        }
        Unit
    }
}
