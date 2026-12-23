package app.qingke.timetable.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.qingke.timetable.core.*
import java.time.LocalDate


import app.qingke.timetable.exchange.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.*

class Preview(val target:Term,val rows:List<Draft>,val source:String,val crop:android.graphics.Bitmap?=null):Page {
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    val cloud=CloudSession()
    var content by mutableStateOf(rows)
    fun close(){scope.cancel()}
}
fun readFile(ctx:Context,uri:Uri,max:Int=5_000_000):ByteArray{
    require(uri.scheme=="content"){"请选择本地文档"}
    return checkNotNull(ctx.contentResolver.openInputStream(uri)).use{ stream->
        val out=java.io.ByteArrayOutputStream()
        val buffer=ByteArray(16384)
        while(true){
            val n=stream.read(buffer)
            if(n<0)break
            require(out.size()+n<=max){"文件过大"}
            out.write(buffer,0,n)
        }
        out.toByteArray()
    }
}
@Composable fun ImportMenu(b:Board,book:Book) {
    val ctx=LocalContext.current
    var target by remember{mutableStateOf(book.active())}
    var busy by remember{mutableStateOf(false)}
    var problem by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    val choose=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri->
        if(uri!=null)scope.launch {
            busy=true
            runCatching{withContext(Dispatchers.IO){csv(decode(readFile(ctx,uri)),target)}}.onSuccess{
                b.open(Preview(target,it,"CSV"))
            }.onFailure{problem=it.message?:"无法解析，请检查文件"}
            busy=false
        }
    }
    Form("导入课程",b::back){
        Panel("目标课表") {
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                book.terms.forEach{ t->Chip(t.name,t.id==target.id){target=t} }
            }
            Hint("${target.startDate} 开学 · ${target.weekCount} 周 · 每天 ${target.periods.size} 节")
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(problem.isNotBlank())Hint(problem,true)
        Panel(pad=4) {
            Menu(Mark.School,"教务系统","正方、强智、青果 · 网页或本地表格"){b.open(SchoolPage(target))}
            ImageEntry(b,target)
            Menu(Mark.File,"CSV 文件","支持中文表头、单双周和分段周次"){if(!busy)choose.launch(arrayOf("*/*"))}
        }
        Panel("CSV 格式"){
            Text("课程名称,星期,开始节数,结束节数,老师,地点,周次\n高数,1,1,2,周老师,A101,\"1,3,5\"\n大学英语,3,3,4,林老师,B203,1-16单",fontSize=14.sp)
            Hint("第一行填写列名。节次从 1 开始，单节课的开始和结束节数相同。含英文逗号的字段请用英文双引号包围。")
        }
    }
}

@Composable fun ImportPreview(b:Board,page:Preview){
    val t=page.target
    var drafts by page::content
    var editing by remember{mutableIntStateOf(-1)}
    var replace by remember{mutableStateOf(false)}
    var confirm by remember{mutableStateOf(false)}
    val report by produceState<Result<Report>?>(null,drafts,replace){
        value=null
        value=withContext(Dispatchers.Default){runCatching{review(t,drafts,replace)}}
    }
    val result=report?.getOrNull()?.takeIf { result->
        result.rows.size==drafts.size && result.rows.indices.all{result.rows[it].draft==drafts[it]} &&
            result.result.courses.size==result.added+(if(replace)0 else t.courses.size)
    }
    if(editing>=0) {
        val row=drafts.getOrNull(editing)
        val c=remember(editing){row?.course?:t.newCourse()}
        EditableCourse("核对课程",c,t,{editing=-1},b::say,"确认",listOfNotNull(row?.source,row?.issue,row?.review).filter{it.isNotBlank()}.joinToString("\n")){
            val corrected=Draft(it,row?.source?:"手动补充")
            drafts=drafts.toMutableList().apply{if(editing==size)add(corrected) else set(editing,corrected)}
            editing=-1
        }
        androidx.activity.compose.BackHandler{editing=-1}
        return
    }
    Column(Modifier.fillMaxSize().background(colors.background).padding(horizontal=12.dp)){
        Header("导入预览","${page.source}  →  ${t.name}",b::back){Action(Mark.Plus,"补充课程"){editing=drafts.size}}
        if(page.crop!=null)CloudBar(b,page,page.cloud,drafts){drafts=it}
        Options(listOf("追加并去重","覆盖课程"),if(replace)1 else 0){replace=it==1}
        if(result!=null) {
            Text("${result.added} 个新时段 · ${result.duplicates} 次重复 · ${result.conflicts} 个撞课时段",Modifier.padding(vertical=8.dp),fontSize=14.sp)
            if(result.errors>0)Hint("${result.errors} 行有问题，点击修正或移除后继续。",true)
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                items(result.rows.size){i->
                    val item=result.rows[i]
                    val draft=item.draft
                    val c=draft.course
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.surface).clickable{editing=i}.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){
                            Hint(draft.source)
                            Text(c.name.ifBlank{"未识别课程名"},fontWeight=FontWeight.Bold)
                            if(item.problem.isNotBlank())Hint(item.problem,true)
                            else Hint("${dayName(c.weekday)} ${c.periodText()}  ${weekLabel(c.weeks)}\n${c.timeRange(t)}  ${c.room}  ${c.teacher}")
                            if(item.duplicate>0)Hint("跳过 ${item.duplicate} 次重复课")
                            if(item.collision)Hint("与其他课程冲突，确认后同时保留",true)
                            if(draft.review!="")Hint(draft.review)
                        }
                        Action(Mark.Edit,"修正"){editing=i}
                        Action(Mark.Close,"移除"){drafts=drafts.filterIndexed{idx,_->idx!=i}}
                    }
                }
            }
            Button(onClick={confirm=true},enabled=result.added>0 && result.errors==0 && !b.busy,
                modifier=Modifier.fillMaxWidth().padding(vertical=8.dp).heightIn(min=48.dp)){Text(if(replace)"核对覆盖范围" else "确认导入")}
        } else if(report==null || report?.isSuccess==true)CircularProgressIndicator() else Hint(report?.exceptionOrNull()?.message?:"无法预览",true)
    }
    if(confirm && result!=null)Confirm("导入至「${t.name}」？",
        (if(replace)"将替换该表 ${t.courses.size} 个时段及 ${t.shifts.size} 条调课记录。" else "保留已有课程。")+"写入 ${result.added} 个新时段，其他课表和个人日程不变。",
        if(replace)"确认覆盖" else "导入",{confirm=false}){
        b.commit("课程已导入",{b.home(it.active())}){book->
            require(book.terms.find{it.id==t.id}==t){"目标课表已变更，请重新预览"}
            book.withTerm(result.confirmed()).select(t.id)
        }
    }
}
