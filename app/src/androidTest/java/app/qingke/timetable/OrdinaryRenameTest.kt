package app.qingke.timetable

import android.app.Notification
import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import app.qingke.timetable.system.*
import java.time.LocalDateTime
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class OrdinaryRenameTest{
    @Test fun visibleReminderMovesSilently()=runBlocking{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val manager=ctx.getSystemService(NotificationManager::class.java)
        val store=Store.get(ctx)
        val old=store.load()
        val now=LocalDateTime.now()
        val m=now.hour*60+now.minute
        val d=now.toLocalDate()
        check(ctx.notificationsOK() && m in 6..1380)
        val c=Course(name="课前变更",room="A101",customStart=m+15,customEnd=m+55,weeks=listOf(1),weekday=d.dayOfWeek.value)
        val t=Term(startDate=d.toString(),courses=listOf(c))
        val data=Book(listOf(t),prefs=Preferences(current=t.id,remind=true,countdown=false,advance=20))
        val alert=data.alerts(now.minusMinutes(10)).single()
        val tag=alert.key
        val prefs=ctx.getSharedPreferences("alarms",0)
        fun notice()=manager.activeNotifications.singleOrNull{it.tag==tag}?.notification
        suspend fun expectRoom(room:String){
            val found=withTimeoutOrNull(4200){
                while(notice()?.extras?.getString(Notification.EXTRA_TEXT)?.contains(room)!=true)delay(100)
                true
            }
            assertEquals("Expected $room on active alert, present=${notice()!=null}",true,found)
        }
        try{
            store.update{data}
            // Drain any queued refresh from the preceding activity before injecting
            // our alarm. A refresh would otherwise replace the simulated due time.
            ReminderReceiver.refresh(ctx)
            prefs.edit().putLong("due",alert.millis()).commit()
            ReminderReceiver.refresh(ctx,alert.millis())
            expectRoom("A101")
            val shift=Destination(d,c.copy(room="B203")).change(t.lessons().single())
            val moved=t.copy(shifts=listOf(shift))
            store.update{data.withTerm(moved)}
            ReminderReceiver.refresh(ctx)
            expectRoom("B203")
            val note=requireNotNull(notice())
            assertTrue(note.flags and Notification.FLAG_ONLY_ALERT_ONCE!=0)
            assertEquals(alert.millis(),note.`when`)
            assertFalse(note.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)!!.contains("A101"))
            store.update{data.withTerm(moved.copy(style=Style(showRoom=false)))}
            ReminderReceiver.refresh(ctx)
            withTimeout(4000){while(notice()?.extras?.getString(Notification.EXTRA_TEXT)?.contains("B203")!=false)delay(80)}
            manager.cancel(tag,tag.hashCode())
            withTimeout(4000){while(notice()!=null)delay(80)}
            store.update{data}
            ReminderReceiver.refresh(ctx)
            delay(300)
            assertNull(notice())
        }finally{
            manager.cancel(tag,tag.hashCode())
            prefs.edit().remove("posted:$tag").apply()
            store.update{old}
            ReminderReceiver.refresh(ctx)
        }
        Unit
    }
}
