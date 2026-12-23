package app.qingke.timetable.ui

import android.app.Application
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import java.time.LocalDate
import kotlinx.coroutines.*

sealed interface Page
class WidgetView(val id:String,val week:Boolean):Page
class EditCourse(val course:Course,val original:Course?=null):Page
class EditTerm(val data:Term,val fresh:Boolean=false):Page
class EditAgenda(val item:Agenda,val fresh:Boolean=false):Page
class Change(val lesson:Lesson?=null):Page
enum class Section:Page { CLOUD, FILES, IMPORT, NOTIFY, MANAGE, STYLE, TIMES, TABLES }
class Board(application:Application):AndroidViewModel(application) {
    private val store=Store.get(application)
    val data=store.state
    val pages=mutableStateListOf<Page>()
    var tab by mutableIntStateOf(1)
    var week by mutableIntStateOf(1)
    var date by mutableStateOf(LocalDate.now())
    var today by mutableStateOf(LocalDate.now())
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var details by mutableStateOf<List<Lesson>>(emptyList())
    var chooseWeek by mutableStateOf(false)
    var expanded by mutableStateOf(false)
    var loaded by mutableStateOf(false)
        private set

    var pending:Int? by mutableStateOf(null)
    var pendingTerm=""
    fun route(){
        val tabId=pending?:return
        pending=null
        val book=data.value?:return
        pages.filterIsInstance<Preview>().forEach{it.close()}
        pages.clear();details=emptyList();chooseWeek=false;tab=tabId;date=today
        val requested=book.terms.find {it.id==pendingTerm}
        pendingTerm=""
        goWeek(book.active(),book.active().week(today))
        if(requested!=null && requested.id!=book.prefs.current){
            open(WidgetView(requested.id,tabId==1))
        }
    }
    init { load() }

    override fun onCleared(){pages.filterIsInstance<Preview>().forEach{it.close()}}
    fun say(message:String) {
        Toast.makeText(getApplication<Application>(),message,Toast.LENGTH_SHORT).show()
    }
    fun load() {
        viewModelScope.launch {
            problem=null
            try {
                val book=store.load()
                home(book.active())
                loaded=true;route()
            } catch(e:Exception) {
                if(e is CancellationException)throw e
                problem="无法打开本机课表。原数据已保留，请检查可用空间后重试。"
            }
        }
    }
    fun open(page:Page) { details=emptyList();chooseWeek=false;pages.add(page) }
    fun back() { if(!busy && pages.isNotEmpty())(pages.removeAt(pages.lastIndex) as? Preview)?.close() }
    fun goWeek(term:Term,w:Int) { week=w.coerceIn(1,term.weekCount);expanded=false;chooseWeek=false }
    fun home(term:Term,w:Int=term.week(today)) {
        pages.filterIsInstance<Preview>().forEach{it.close()}
        pages.clear();details=emptyList();tab=1;goWeek(term,w)
    }
    fun dayChanged(now:LocalDate) {
        if(today==now)return
        if(date==today)date=now
        data.value?.active()?.let { if(week==it.week(today))goWeek(it,it.week(now)) }
        today=now
    }
    fun commit(message:String="",after:(Book)->Unit={back()},transform:(Book)->Book) {
        if(busy)return
        busy=true
        viewModelScope.launch {
            try {
                val book=store.update(transform)
                busy=false
                app.qingke.timetable.system.ReminderReceiver.reload(getApplication<Application>())
                after(book)
                if(message.isNotBlank())say(message)
            } catch(e:Exception) {
                if(e is CancellationException)throw e
                say(if(e is IllegalArgumentException || e is IllegalStateException) e.message?.take(120)?:"请检查输入"
                    else "保存失败，请检查可用空间，原数据已保留")
            } finally { busy=false }
        }
    }
    fun save(term:Term,message:String="",after:(Book)->Unit={back()}) {
        commit(message,after) { it.withTerm(term) }
    }
    fun example() {
        val sample=Term(name="示例课表",startDate=today.weekBase().toString()).example()
        commit("已新建独立的示例课表",{ home(sample) }) { it.addTerm(sample) }
    }
}
