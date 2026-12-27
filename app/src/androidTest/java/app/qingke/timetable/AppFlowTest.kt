package app.qingke.timetable

import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AppFlowTest {
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val device=UiDevice.getInstance(runner)
    private val store=Store.get(runner.targetContext)
    private fun book()=runBlocking { store.load() }
    // The launcher animation consumes taps until it fades. Exercise the editor
    // and importer through an explicit activity intent without that overlay.
    private fun launchEditorHost()=ActivityScenario.launch<MainActivity>(
        android.content.Intent(runner.targetContext,MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    private fun await(condition:()->Boolean) {
        repeat(80){ if(condition())return; Thread.sleep(100) }
        assertTrue("等待状态超时",condition())
    }
    private fun click(selector:BySelector) {
        val obj=device.wait(Until.findObject(selector),6000)
        checkNotNull(obj) { "找不到 $selector" }
        obj.click()
        device.waitForIdle(450)
    }
    private fun click(text:String)=click(By.text(text))
    private fun input(index:Int,value:String) {
        val fields=device.wait(Until.findObjects(By.clazz(EditText::class.java)),6000)
        checkNotNull(fields) { "未显示编辑器输入框" }[index].text=value
        Thread.sleep(400)
        assertEquals(value,device.findObjects(By.clazz(EditText::class.java))[index].text)
        device.waitForIdle(450)
    }

    @Test fun addEditCancelAndDeleteThroughUI() {
        check(BuildConfig.DEBUG)
        val before=book()
        val base=Term(startDate=LocalDate.now().plusWeeks(2).weekBase().toString(),name="界面验证")
        val other=Term(name="隔离表").example()
        runBlocking { store.update { Book(listOf(base,other)) } }
        try {
            launchEditorHost().use {
                click(By.desc("添加课程"))
                input(0,"高数")
                input(1,"A101")
                click("清空")
                Thread.sleep(500)
                click("1")
                click("3")
                click("保存")
                await { book().active().courses.size==1 }
                val saved=book().active().courses.single()
                assertEquals("高数",saved.name)
                assertEquals("A101",saved.room)
                assertEquals(listOf(1,3),saved.weeks)
                assertEquals("08:10–09:45",saved.timeRange(base))
                click("高数")
                click(By.desc("编辑课程"))
                input(1,"Z222")
                click(By.desc("返回"))
                click("高数")
                assertEquals("A101",book().active().courses.first().room)
                click(By.desc("编辑课程"))
                input(1,"B505")
                click("保存")
                await { book().active().courses.single().room=="B505" }
            }
            launchEditorHost().use {
                click(By.textStartsWith("第 "))
                click("3")
                click("高数")
                click(By.desc("删除课程"))
                click("删除")
                await { book().active().courses.isEmpty() }
                assertEquals(other,book().terms[1])
                click("撤销")
                await { book().active().courses.singleOrNull()?.room=="B505" }
                assertEquals(other,book().terms[1])
            }
        } finally {
            runBlocking { store.update { before } }
        }
    }

    @Test fun pasteRepairUndoAndCommit() {
        check(BuildConfig.DEBUG)
        val before=book()
        val base=Term(name="粘贴验证",weekCount=4)
        runBlocking { store.update { Book(listOf(base)) } }
        try {
            launchEditorHost().use {
                click(By.desc("导入课程"))
                click("粘贴表格")
                input(0,"课程,星期,节次,周次\n物理,一,1-2,\n测绘,三,3-4,2")
                click("核对表格")
                click("预览导入结果")
                click("待修正 1")
                click("补填 1 行周次")
                click("单周")
                click("应用到预览")
                click("撤销修改")
                assertTrue(book().active().courses.isEmpty())
                click("补填 1 行周次")
                click("单周")
                click("应用到预览")
                click("确认导入 2 个时段")
                click("导入")
                await { book().active().courses.size==2 }
                val courses=book().active().courses
                assertEquals(listOf(1,3),courses.single{it.name=="物理"}.weeks)
                assertEquals(listOf(2),courses.single{it.name=="测绘"}.weeks)
            }
        } finally {
            runBlocking { store.update { before } }
        }
    }

    @Test fun previewCancelSaveAndResetPaper() {
        check(BuildConfig.DEBUG)
        val before=book()
        val t=Term(name="纸墨测试").example()
        val other=Term(name="隔离课表",style=Style().selectPaper(MIST))
        val first=Book(listOf(t,other))
        runBlocking{store.update{first}}
        try {
            launchEditorHost().use{
                click(By.desc("自定义背景"))
                click("晴海")
                click("预览")
                click("调整")
                click("取消")
                assertEquals(first,book())
                click(By.desc("自定义背景"))
                click("松间")
                click("完成")
                await{book().active().style.paper.preset==PINE}
                assertEquals(other,book().terms[1])
            }
            launchEditorHost().use{
                assertEquals(PINE,book().active().style.paper.preset)
                click("我的")
                click("自定义背景")
                click("恢复默认")
                click("完成")
                await{book()==first}
            }
        } finally {
            runBlocking{store.update{before}}
        }
    }

    @Test fun weekendAndHidden() {
        check(BuildConfig.DEBUG)
        val before=book()
        val base=Term(startDate="2026-09-07",name="周末检查",weekCount=4)
        val math=Course(name="高数",weeks=listOf(1,3),room="A101")
        val move=Shift(ShiftKind.SINGLE,"2026-09-21","2026-09-26",math.id,3)
        val hidden=base.copy(style=base.style.copy(sat=2),courses=listOf(math),shifts=listOf(move))
        runBlocking{store.update{Book(listOf(hidden))}}
        try {
            launchEditorHost().use {
                click(By.textStartsWith("第 "))
                click("3")
                click("展开")
                click("高数")
                assertTrue(device.wait(Until.hasObject(By.textContains("9月26日")),4000))
                device.pressBack()
                device.waitForIdle()
                click("我的")
                click("调休与撤销")
                click("撤销最近一次")
                click("撤销")
                await {book().active().shifts.isEmpty()}
                assertEquals("2026-09-21",book().active().lessons().last().date.toString())
            }
        }finally{runBlocking{store.update{before}}}
    }
}
