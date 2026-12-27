package app.qingke.timetable.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import app.qingke.timetable.data.WallpaperFiles
import app.qingke.timetable.system.ReminderReceiver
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
class Change(val lesson:Lesson?=null,val target:Destination?=null):Page
enum class Section:Page { WELCOME, UPDATES, CLOUD, FILES, IMPORT, NOTIFY, MANAGE, STYLE, TIMES, TABLES }
class PaperDraft(val term:Term) {
    var style by mutableStateOf(term.style)
    var image by mutableStateOf<Bitmap?>(null)
    var loading by mutableStateOf(false)
    var preview by mutableStateOf(false)
    fun clear(reset:Boolean){
        image=null
        style=if(reset)style.resetPaper() else style.removePhoto()
    }
}

class Board(application:Application):AndroidViewModel(application) {
    val updates=app.qingke.timetable.update.Updates(application,viewModelScope)
    class Undo(val text:String,val before:Book,val after:Book,val oldWeek:Int)
    var undo by mutableStateOf<Undo?>(null)
        private set
    fun undoable(message:String,after:(Book)->Unit={back()},move:SingleMove?=null,transform:(Book)->Book){
        val before=data.value?:return
        val oldWeek=week
        commit(move=move,after={result->
            after(result)
            if(result!=before){
                val item=Undo(message,before,result,oldWeek)
                undo=item
                viewModelScope.launch { delay(6000);if(undo===item)undo=null }
            }
        }){
            require(it==before){"课表已变化，请重新操作"}
            transform(it)
        }
    }
    fun remove(message:String,after:(Book)->Unit={back()},transform:(Book)->Book)=undoable(message,after,transform=transform)
    fun restore(item:Undo){
        if(undo!==item || busy)return
        commit("已撤销",after={
            details=emptyList()
            if(item.before.active().id!=item.after.active().id || item.before.active().shifts!=item.after.active().shifts)goWeek(it.active(),item.oldWeek)
        }){
            require(it==item.after){"数据已变化，无法撤销"}
            item.before
        }
    }
    private val store=Store.get(application)
    val data=store.state
    val pages=mutableStateListOf<Page>()
    var tab by mutableIntStateOf(1)
    var week by mutableIntStateOf(1)
    var date by mutableStateOf(LocalDate.now())
    var minute by mutableIntStateOf(java.time.LocalTime.now().toSecondOfDay()/60)
    var today by mutableStateOf(LocalDate.now())
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var details by mutableStateOf<List<Lesson>>(emptyList())
    var chooseWeek by mutableStateOf(false)
    var fullHours by mutableStateOf(false)
    var expanded by mutableStateOf(false)
    var loaded by mutableStateOf(false)
        private set

    var paper by mutableStateOf<PaperDraft?>(null)
        private set
    fun editPaper(t:Term){
        if(busy)return
        undo=null
        paper=PaperDraft(t)
    }
    fun cancelPaper(){if(!busy)paper=null}
    fun choosePhoto(draft:PaperDraft,uri:Uri) {
        if(draft!==paper || draft.loading || busy)return
        val app=getApplication<Application>()
        draft.loading=true
        viewModelScope.launch {
            try {
                val photo=withContext(Dispatchers.IO){WallpaperFiles.flatten(readBitmap(app,uri,2048))}
                if(paper===draft){
                    draft.image=photo
                    draft.style=draft.style.newPhoto(newId())
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){if(paper===draft)say("图片读取失败，请选择本机可打开的照片")}
            finally{draft.loading=false}
        }
    }
    fun applyPaper(draft:PaperDraft){
        if(paper!==draft || draft.loading || busy)return
        val t=draft.term
        val style=draft.style
        val image=draft.image
        val app=getApplication<Application>()
        if(style==t.style){paper=null;return}
        undo=null
        busy=true
        viewModelScope.launch {
            var written=false
            try{
                val saved=store.update { current->
                    require(current.active().id==t.id && current.active().style==t.style){"课表已变化，请重新设置背景"}
                    val result=current.withTerm(current.active().copy(style=style)).checked()
                    if(image!=null){
                        WallpaperFiles.write(app,style.wallpaper,image)
                        written=true
                    }
                    result
                }
                paper=null
                if(style.paper.monochrome!=t.style.paper.monochrome)ReminderReceiver.reload(app)
                if(t.style.wallpaper!=style.wallpaper)withContext(Dispatchers.IO){
                    WallpaperFiles.discardIfUnused(app,t.style.wallpaper,saved)
                }
                say("已保存到「${t.name}」")
            }catch(e:CancellationException){throw e}
            catch(_:Exception){
                if(written)withContext(Dispatchers.IO){
                    data.value?.let{WallpaperFiles.discardIfUnused(app,style.wallpaper,it)}
                }
                say("背景保存失败，原有设置已保留")
            }finally{busy=false}
        }
    }

    var pending:Int? by mutableStateOf(null)
    var pendingTerm=""
    var pendingLesson=""
    var pendingFocus=false
    fun route(){
        val tabId=pending?:return
        val lessonKey=pendingLesson
        val focus=pendingFocus
        pendingFocus=false
        pendingLesson=""
        pending=null
        paper=null
        val book=data.value?:return
        if(tabId==3){
            updates.resume()
            updates.notice=false
            if(pages.lastOrNull()!=Section.UPDATES)open(Section.UPDATES)
            return
        }
        pages.filterIsInstance<Preview>().forEach{it.close()}
        pages.clear();details=emptyList();chooseWeek=false;tab=tabId;date=today
        val requested=book.terms.find {it.id==pendingTerm}
        pendingTerm=""
        goWeek(book.active(),book.active().week(today))
        if(focus && requested!=null && requested.id==book.active().id){
            // Resolve at tap time, even if the launcher still has yesterday's views.
            val now=java.time.LocalDateTime.now()
            val active=requested.inProgress(requested.lessons(),now.toLocalDate(),now.hour*60+now.minute)
            val selected=active.find{app.qingke.timetable.system.LessonNotice.pinned(getApplication(),requested,it)}
            details=if(selected==null)active else listOf(selected)
        }else if(lessonKey.isNotEmpty() && requested?.id==book.active().id){
            val match=book.active().lessons().find{it.key==lessonKey}
            if(match!=null){
                date=match.date
                goWeek(book.active(),book.active().week(match.date))
                details=listOf(match)
            }else say("该课程已取消或调整")
        }else if(requested!=null && requested.id!=book.prefs.current){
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
                if(store.takeFirstRun() && pending==null && book.terms.size==1 && book.active().courses.isEmpty())open(Section.WELCOME)
                loaded=true;route()
            } catch(e:Exception) {
                if(e is CancellationException)throw e
                problem="无法打开本机课表。原数据已保留，请检查可用空间后重试。"
            }
        }
    }
    fun open(page:Page) { paper=null; undo=null; details=emptyList();chooseWeek=false;pages.add(page) }
    fun back() { if(!busy && pages.isNotEmpty())(pages.removeAt(pages.lastIndex) as? Preview)?.close() }
    fun goWeek(term:Term,w:Int) { week=w.coerceIn(1,term.weekCount);expanded=false;fullHours=false;chooseWeek=false }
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
    fun commit(message:String="",after:(Book)->Unit={back()},move:SingleMove?=null,transform:(Book)->Book) {
        if(busy)return
        undo=null
        busy=true
        viewModelScope.launch {
            try {
                val book=store.update(transform)
                busy=false
                ReminderReceiver.reload(getApplication<Application>(),move)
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
