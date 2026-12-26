package app.qingke.timetable

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AxisFlowTest {
    @Test fun visibleTimesAndWeekChange(){
        check(BuildConfig.DEBUG)
        val runner=InstrumentationRegistry.getInstrumentation()
        val screen=UiDevice.getInstance(runner)
        val store=Store.get(runner.targetContext)
        val saved=runBlocking{store.load()}
        val base=Term(courses=listOf(
            Course(name="上午甲",weeks=listOf(1,2),first=1,last=2),
            Course(name="上午乙",weeks=listOf(1,2),weekday=2,first=1,last=2,customStart=520,customEnd=575),
            Course(name="第四节",weeks=listOf(1,2),first=4,last=4),
            Course(name="第八节",weeks=listOf(2),weekday=2,first=8,last=8)))
        fun find(s:BySelector)=checkNotNull(screen.wait(Until.findObject(s),6000)){s.toString()}
        fun bounds(name:String)=find(By.descStartsWith(name)).visibleBounds
        try{
            runBlocking{store.update{Book(listOf(base))}}
            ActivityScenario.launch(MainActivity::class.java).use{
                val regular=bounds("上午甲")
                val custom=bounds("上午乙")
                assertTrue(regular.top<custom.top && regular.bottom>custom.bottom)
                assertFalse(screen.hasObject(By.descStartsWith("第八节")))
                find(By.text("第 1 周")).click()
                find(By.text("2")).click()
                find(By.text("第 2 周"))
                screen.waitForIdle(800)
                assertTrue(bounds("上午甲").height()<regular.height())
                assertTrue(bounds("第八节").top>bounds("第四节").top)
                find(By.descStartsWith("上午乙")).click()
                find(By.textContains("08:40–09:35"))
                assertEquals(base,runBlocking{store.load()}.active())
            }
        } finally {runBlocking{store.update{saved}}}
    }
}
