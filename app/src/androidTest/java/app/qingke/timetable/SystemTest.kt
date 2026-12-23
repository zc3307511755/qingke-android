package app.qingke.timetable

import android.app.NotificationManager
import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.data.*
import app.qingke.timetable.exchange.*
import app.qingke.timetable.system.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class SystemTest {
    private val ctx=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun transferToFreshDb()=runBlocking{
        val term=Term(startDate="2026-09-07").example()
        val b=Book(listOf(term,Term(name="第二学期")),listOf(Agenda(title="社团面试")))
        val db=androidx.room.Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        try{
            db.writeBook(Transfer.restore(Transfer.backup(b)))
            assertEquals(b,db.readBook())
            val shared=Transfer.receive(Transfer.share(term))
            assertEquals(term.lessons().size,shared.lessons().size)
            val next=review(term,csv("课程名称,星期,节次,周次\n物理,周日,1,1-4",term),false).confirmed()
            db.writeBook(b.withTerm(next))
            assertEquals(next,db.readBook()?.active())
            assertTrue(runCatching{Transfer.restore(byteArrayOf(2,5,6))}.isFailure)
            assertEquals(b.withTerm(next),db.readBook())
        }finally{db.close()}
    }
    @Test fun renderWidgets(){
        val t=Term().example()
        val now=LocalDate.now()
        val course=t.courses.first()
        val shifted=t.copy(shifts=listOf(Shift(ShiftKind.SINGLE,t.startDate,now.toString(),course.id,1)))
        for(weekly in listOf(false,true))for(w in listOf(160,340,510)){
            val image=Widgets.render(shifted,weekly,w,200)
            assertEquals(w*2,image.width)
            assertFalse(image.sameAs(Widgets.render(null,weekly,w,200)))
            assertFalse(image.sameAs(Widgets.render(Term(),weekly,w,200)))
        }
    }
    @Test fun scheduleAndDismiss()=runBlocking{
        val store=Store.get(ctx)
        val before=store.load()
        val now=LocalDateTime.now()
        val day=now.toLocalDate().plusDays(1)
        val c=Course(name="提醒验证",weekday=day.dayOfWeek.value,weeks=listOf(1))
        val t=Term(startDate=day.toString(),courses=listOf(c))
        val schedule=Book(listOf(t),prefs=Preferences(current=t.id,remind=true))
        val prefs=ctx.getSharedPreferences("alarms",Context.MODE_PRIVATE)
        try{
            store.update{schedule}
            ReminderReceiver.refresh(ctx)
            assertEquals(schedule.alerts(now).first().millis(),prefs.getLong("due",0))
            val next=if(t.inTerm(day.plusDays(1)))day.plusDays(1) else day.minusDays(1)
            val edited=t.copy(shifts=listOf(Shift(ShiftKind.SINGLE,day.toString(),next.toString(),c.id,1)))
            store.update{schedule.withTerm(edited)}
            ReminderReceiver.refresh(ctx)
            assertEquals(schedule.withTerm(edited).alerts(now).firstOrNull()?.millis()?:0L,prefs.getLong("due",0))
            store.update{Book()}
            ReminderReceiver.refresh(ctx)
            assertEquals(0L,prefs.getLong("due",1))
        } finally {
            store.update{before}
            ReminderReceiver.refresh(ctx)
        }
    }
    @Test fun keystoreTest(){
        val cfg=CloudSettings(ctx)
        if(cfg.config().url.isNotBlank())return
        val test=Config("https://example.org/v1/chat/completions","mock")
        val dummy=newId()
        try{
            cfg.save(test,dummy)
            assertEquals(dummy,cfg.load(test))
            assertTrue(runCatching{cfg.load(test.copy(url="https://example.net/v1/chat/completions"))}.isFailure)
            assertFalse(String(Transfer.backup(Book())).contains(dummy))
        }finally{cfg.clear()}
    }
}
