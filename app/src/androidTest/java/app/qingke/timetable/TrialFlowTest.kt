package app.qingke.timetable

import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import app.qingke.timetable.system.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class TrialFlowTest {
    private val ctx=InstrumentationRegistry.getInstrumentation().targetContext
    private val store=Store.get(ctx)
    private val nm=ctx.getSystemService(NotificationManager::class.java)
    private fun token()=ctx.getSharedPreferences("alarms",0).getString("token",null)!!
    private fun trial()=requireNotNull(TrialStore.read(ctx))
    private fun oneLive()=nm.activeNotifications.filter{it.tag=="pinned-course"}
    private fun fixture(block:suspend (Book,Term,Lesson)->Unit)=runBlocking{
        check(BuildConfig.DEBUG && ctx.notificationsOK())
        val now=LocalDateTime.now()
        val m=now.hour*60+now.minute
        check(m in 15..1350)
        val day=now.toLocalDate()
        val c=Course(name="敏感课名",teacher="敏感教师",room="敏感地点",instanceNotes=mapOf(1 to "私人备注"),
            weeks=listOf(1),weekday=day.dayOfWeek.value)
        val term=Term(startDate=day.toString(),courses=listOf(c),periods=listOf(
            Period(m-14,m-8),Period(m-4,m+36)))
        val book=Book(listOf(term))
        val row=term.lessons().single()
        val before=store.load()
        try{
            store.update{book}
            TrialStore.clear(ctx)
            assertTrue(LessonNotice.pin(ctx,book,row))
            withTimeout(4500){while(oneLive().size!=1)delay(70)}
            assertTrue(TrialStore.begin(ctx))
            block(book,term,row)
        }finally{
            LessonNotice.stop(ctx)
            TrialStore.clear(ctx)
            store.update{before}
            ReminderReceiver.refresh(ctx)
        }
        Unit
    }

    @Test fun joinAfterBreakAndRecordDifferentSurfaces()=fixture{book,_,_->
        val saved=trial()
        assertEquals(4,saved.phases.size)
        val (start,rest,resume,end)=saved.phases
        assertNull(start.processed)
        assertNull(rest.processed)
        assertNotNull(resume.processed)
        assertTrue(rest.observations().contains("未测试"))
        TrialStore.mark(ctx,saved.started,VisibleSurface.ISLAND,start.phase)
        TrialStore.mark(ctx,saved.started,VisibleSurface.SHADE,rest.phase)
        TrialStore.markLock(ctx,saved.started,rest.phase,LockView.PRIVATE)
        TrialStore.mark(ctx,saved.started,VisibleSurface.NONE,resume.phase)
        TrialStore.mark(ctx,saved.started,VisibleSurface.NONE,end.phase)
        repeat(3){LessonNotice.reconcile(ctx,book,true,System.currentTimeMillis())}
        assertEquals(1,oneLive().size)
        val result=trial()
        assertEquals(listOf(VisibleSurface.ISLAND,VisibleSurface.SHADE,VisibleSurface.NONE,null),result.phases.map{it.seen})
        assertEquals(LockView.PRIVATE,result.phases[1].lock)
        assertEquals(resume.processed,result.phases[2].processed)
        val text=result.summary()
        assertTrue(text.contains("未知"))
        assertFalse(listOf("敏感","私人备注",token()).any{text.contains(it)})
        TrialStore.mark(ctx,saved.started,null,rest.phase)
        assertNull(trial().phases[1].seen)
        TrialStore.clear(ctx)
        ReminderReceiver.refresh(ctx)
        assertNull(TrialStore.read(ctx))
    }
    @Test fun stopsAndSessionIsolation()=fixture{book,t,l->
        val old=trial()
        val prior=token()
        assertTrue(LessonNotice.pin(ctx,book,l))
        assertEquals(TrialEnd.SWITCHED,trial().reason)
        val current=token()
        assertNotEquals(prior,current)
        LessonNotice.stop(ctx,prior)
        assertTrue(LessonNotice.pinned(ctx,t,l))
        assertTrue(TrialStore.begin(ctx))
        TrialStore.mark(ctx,old.started,VisibleSurface.CHIP)
        assertTrue(trial().phases.all{it.seen==null})
        LessonNotice.stop(ctx,current)
        assertEquals(TrialEnd.STOPPED,trial().reason)
        assertTrue(trial().phases.none{it.phase.type==PhaseType.END})
        assertFalse(LessonNotice.retry(ctx))
        assertNull(TrialStore.read(ctx,trial().started+86400000L))
    }
    @Test fun cancelTheLessonEndsTrial()=fixture{book,t,l->
        val s=Shift(ShiftKind.CANCEL_ONE,l.date.toString(),l.date.toString(),l.course.id,l.sourceWeek)
        store.update{book.withTerm(t.copy(shifts=listOf(s)))}
        ReminderReceiver.refresh(ctx)
        assertEquals(TrialEnd.CANCELLED,trial().reason)
        withTimeout(3500){while(oneLive().isNotEmpty())delay(80)}
        assertFalse(LessonNotice.retry(ctx))
    }
    @Test fun permissionLossDoesNotRepost()=fixture{book,_,_->
        LessonNotice.reconcile(ctx,book,false,System.currentTimeMillis())
        assertEquals(TrialEnd.BLOCKED,trial().reason)
        ReminderReceiver.refresh(ctx)
        withTimeout(3500){while(oneLive().isNotEmpty())delay(80)}
        assertFalse(LessonNotice.retry(ctx))
    }
}
