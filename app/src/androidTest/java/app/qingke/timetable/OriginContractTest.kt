package app.qingke.timetable

import android.graphics.drawable.Icon
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.system.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Offline template exercise for https://dev.vivo.com.cn/documentCenter/doc/896 .
 * Test APK only. No approved scene has been assigned. Never post this fixture to a device service.
 */
class OriginContractTest {
    private val ctx=InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix="notification.superx."
    private val icon=Icon.createWithResource(ctx,R.drawable.ic_notification)

    private fun draft(t:Term,l:Lesson,now:Long,update:Boolean):Bundle{
        val w=l.window(t)
        require(now in w)
        val click=LessonNotice.open(ctx,t,l)
        val end=timeText(l.course.end(t))
        val short="$end 下课"
        val minute=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toSecondOfDay()/60
        val phase=t.segment(l.course,minute)?.label
        return Bundle().apply{
            putInt(prefix+"operation",if(update)1 else 0)
            putInt(prefix+"template",2)
            putBoolean(prefix+"showNotify",true)
            putBoolean(prefix+"sound",false)
            putInt(prefix+"displays",0x101)
            putParcelable(prefix+"clickResp",click)
            putBundle(prefix+"baseInfos",Bundle().apply{
                putCharSequence(prefix+"baseInfos.title",l.course.name)
                putCharSequence(prefix+"baseInfos.content",listOfNotNull(phase,l.course.visibleRoom(t),l.course.timeRange(t)).filter{it.isNotBlank()}.joinToString(" · "))
            })
            putBundle(prefix+"infos",Bundle().apply{
                putParcelableArrayList(prefix+"infos.nodeIcon",arrayListOf(icon,icon))
                putInt(prefix+"infos.progress",w.percent(now))
            })
            putBundle(prefix+"shortInfos",Bundle().apply{
                putParcelable(prefix+"shortInfos.image",icon)
                putParcelable(prefix+"shortInfos.imageClickResp",click)
                putString(prefix+"shortInfos.describeShort","晴课")
                putString(prefix+"shortInfos.coreInfoShort","上课中")
            })
            putBundle(prefix+"capsule",Bundle().apply{
                putInt(prefix+"capsule.state",1)
                putParcelable(prefix+"capsule.icon",icon)
                putString(prefix+"capsule.content",short)
            })
            putBundle(prefix+"island",Bundle().apply{
                putInt("island.superx.leftTemplate",1)
                putInt("island.superx.rightTemplate",2)
                putInt("island.superx.template",2)
                putBundle("island.superx.leftInfo",Bundle().apply{
                    putParcelable("island.superx.leftInfo.icon",icon)
                    putCharSequence("island.superx.leftInfo.content",short)
                })
                putBundle("island.superx.rightInfo",Bundle().apply{
                    putInt("island.superx.rightInfo.progressValue",w.percent(now))
                    putInt("island.superx.rightInfo.progressState",0)
                })
            })
        }
    }
    @Test fun originStatusIsNotProofOfAnIsland(){
        val ordinary=TrackingReport(Presentation.NORMAL,true,true,true,4)
        assertTrue(ordinary.originPath(true).startsWith("普通通知"))
        assertTrue(ordinary.originPath(false).contains("通知已关闭"))
        val promoted=ordinary.copy(actual=Presentation.PROMOTED)
        assertTrue(promoted.originPath(true).contains("目测确认"))
        assertFalse(promoted.originPath(true).contains("已上岛"))
        assertTrue(ordinary.copy(actual=Presentation.UNKNOWN).originPath(true).contains("未知"))
    }

    @Test fun offlineRecessKeepsOneDeadlineAndEnds(){
        val t=Term(courses=listOf(Course(name="数学",room="A101",weeks=listOf(1))))
        val l=t.lessons().single()
        val w=l.window(t)
        val pause=draft(t,l,w.start+45*60000L,true)
        val resumed=draft(t,l,w.start+50*60000L,true)
        assertTrue(pause.getBundle(prefix+"baseInfos")!!.getCharSequence(prefix+"baseInfos.content").toString().contains("09:00 继续"))
        for(data in listOf(pause,resumed)){
            assertEquals("09:45 下课",data.getBundle(prefix+"capsule")!!.getString(prefix+"capsule.content"))
            assertFalse(data.containsKey(prefix+"scene"))
            assertFalse(data.getBoolean(prefix+"sound"))
        }
        val end=Bundle().apply{putInt(prefix+"operation",2);putBoolean(prefix+"showNotify",false)}
        assertEquals(2,end.getInt(prefix+"operation"))
        assertFalse(end.containsKey(prefix+"scene"))
        assertFalse(end.getBoolean(prefix+"showNotify"))
    }

    @Test fun islandAndFlipFallbackStayInSync(){
        assertTrue(isVivoDevice("iQOO","vivo"))
        assertTrue(isVivoDevice("vivo","VIVO"))
        assertFalse(isVivoDevice("Android","google"))
        val c=Course(name="实验课",room="东402",note="私有",instanceNotes=mapOf(1 to "仅本次"),weeks=listOf(1))
        val t=Term(courses=listOf(c))
        val l=t.lessons().single()
        val w=l.window(t)
        for(stamp in listOf(w.start,(w.start+w.end)/2,w.end-1)){
            val data=draft(t,l,stamp,stamp!=w.start)
            assertFalse(data.containsKey(prefix+"scene"))
            assertEquals(if(stamp==w.start)0 else 1,data.getInt(prefix+"operation"))
            assertTrue(data.getBoolean(prefix+"showNotify"))
            val island=data.getBundle(prefix+"island")!!
            assertEquals(data.getBundle(prefix+"capsule")!!.getString(prefix+"capsule.content"),
                island.getBundle("island.superx.leftInfo")!!.getCharSequence("island.superx.leftInfo.content"))
            assertEquals(w.percent(stamp),island.getBundle("island.superx.rightInfo")!!.getInt("island.superx.rightInfo.progressValue"))
            val lock=data.getBundle(prefix+"shortInfos")!!
            assertEquals("上课中",lock.getString(prefix+"shortInfos.coreInfoShort"))
            assertFalse(lock.toString().contains("东402"))
            assertFalse(data.toString().contains("仅本次"))
        }
        val hidden=t.copy(style=t.style.copy(showRoom=false))
        val redacted=draft(hidden,l,w.start,false).getBundle(prefix+"baseInfos")!!
        assertFalse(redacted.getCharSequence(prefix+"baseInfos.content").toString().contains("东402"))
        assertThrows(IllegalArgumentException::class.java){draft(t,l,w.end,true)}
    }
}
