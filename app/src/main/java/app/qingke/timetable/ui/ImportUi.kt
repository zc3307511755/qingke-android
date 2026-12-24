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
    var paste by remember{mutableStateOf(false)}
    var raw by remember{mutableStateOf("")}
    var example by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var problem by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    fun parse(label:String,bytes:()->ByteArray){
        if(busy)return
        val term=target
        busy=true;problem=""
        scope.launch {
            try{
                val sheets=withContext(Dispatchers.IO){readSheets(bytes())}
                paste=false
                b.open(MatchSheet(term,sheets,label))
            }catch(e:CancellationException){throw e}
            catch(e:Exception){
                problem=if(e is IllegalArgumentException || e is IllegalStateException)e.message?.take(120).orEmpty()
                    else "无法读取表格，请使用未加密的 XLSX、CSV 或制表符文本。"
            }finally{busy=false}
        }
    }
    val choose=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri->
        if(uri!=null)parse("本地表格"){readFile(ctx,uri)}
    }
    if(paste){
        androidx.activity.compose.BackHandler {paste=false}
        Form("粘贴表格",{paste=false}){
            Panel("从表格软件复制"){
                Hint("从列名开始选择课程数据，复制后在下方长按粘贴。支持制表符和 CSV。")
                Field("课程数据",raw,Modifier.heightIn(min=160.dp),multi=true){if(it.length<=200000){raw=it;problem=""}else problem="文本超过 20 万字，请分批粘贴或导入文件"}
                if(problem.isNotBlank())Hint(problem,true)
                Button(onClick={val value=raw;parse("粘贴表格"){value.toByteArray()}},enabled=!busy && raw.isNotBlank(),
                    modifier=Modifier.fillMaxWidth()){Text("核对表格")}
            }
        }
        return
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
            Menu(Mark.File,"Excel 或 CSV","选择工作表，自动匹配列名"){if(!busy)choose.launch(arrayOf("*/*"))}
            Menu(Mark.Edit,"粘贴表格","直接粘贴带列名的单元格"){problem="";paste=true}
        }
        TextButton(onClick={example=!example}){Text(if(example)"收起示例" else "查看 CSV 格式示例")}
        if(example)Panel("CSV 格式"){
            Text("课程名称,星期,开始节数,结束节数,老师,地点,周次\n高数,1,1,2,周老师,A101,\"1,3,5\"\n大学英语,3,3,4,林老师,B203,1-16单",fontSize=14.sp)
            Hint("第一行填写列名。节次从 1 开始，单节课的开始和结束节数相同。含英文逗号的字段请用英文双引号包围。")
        }
    }
}

@Composable fun ImportPreview(b:Board,page:Preview){
    val t=page.target
    var drafts by page::content
    var filter by remember{mutableIntStateOf(0)}
    var batch by remember{mutableStateOf(false)}
    var weeks by remember{mutableStateOf("1-${t.weekCount}")}
    var undo by remember{mutableStateOf<List<Draft>?>(null)}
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
            undo=drafts
            drafts=drafts.toMutableList().apply{if(editing==size)add(corrected) else set(editing,corrected)}
            editing=-1
        }
        androidx.activity.compose.BackHandler{editing=-1}
        return
    }
    val missing=drafts.count{it.canFill(t)}
    if(batch){
        val selected=parseWeeks(weeks,t.weekCount)
        AlertDialog(onDismissRequest={batch=false},title={Text("补填 $missing 行周次")},
            text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                Hint("仅修改没有有效周次的行，已有有效周次的课程保持不变。")
                Options(listOf("全部","单周","双周"),listOf("1-${t.weekCount}","单","双").indexOf(weeks)){
                    weeks=listOf("1-${t.weekCount}","单","双")[it]
                }
                Field("周次，如 1-8,10,12",weeks){weeks=it}
                if(selected.isEmpty())Hint("请输入学期内的周次",true) else Hint(weekLabel(selected))
            }},
            dismissButton={TextButton(onClick={batch=false}){Text("取消")}},
            confirmButton={TextButton(enabled=selected.isNotEmpty() && missing>0,onClick={
                undo=drafts
                drafts=drafts.map{it.fillWeeks(t,selected)}
                batch=false;filter=0
            }){Text("应用到预览")}})
    }
    Column(Modifier.fillMaxSize().background(colors.background).padding(horizontal=12.dp)){
        Header("导入预览","${page.source}  →  ${t.name}",b::back){Action(Mark.Plus,"补充课程"){editing=drafts.size}}
        if(page.crop!=null)CloudBar(b,page,page.cloud,drafts){undo=drafts;drafts=it}
        Options(listOf("追加并去重","覆盖课程"),if(replace)1 else 0){replace=it==1}
        if(result!=null) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=7.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                val options=listOf("全部 ${result.rows.size}","待修正 ${result.errors}","撞课 ${result.conflicts}","重复 ${result.duplicates} 次")
                options.forEachIndexed{k,label->Chip(label,k==filter){filter=k}}
            }
            if(missing>0 || undo!=null)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                if(missing>0)TextButton(onClick={batch=true}){Text("补填 $missing 行周次")}
                Spacer(Modifier.weight(1f))
                if(undo!=null)TextButton(onClick={undo?.let{drafts=it};undo=null;filter=0}){Text("撤销修改")}
            }
            val visible=remember(result,filter){result.rows.indices.filter{i->
                val item=result.rows[i]
                when(filter){1->item.problem.isNotEmpty();2->item.collision;3->item.duplicate>0;else->true}
            }}
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                if(visible.isEmpty())item{Panel{Hint(if(drafts.isEmpty())"预览为空。可点击右上角加号补充课程。" else "当前分类没有记录，可切换到全部。")}}
                items(visible.size){index->
                    val i=visible[index]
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
                            if(item.collision)Hint("撞课 · ${item.conflictWith}，导入后同时保留",true)
                            if(draft.review!="")Hint(draft.review)
                        }
                        Action(Mark.Edit,"修正"){editing=i}
                        Action(Mark.Close,"移除"){undo=drafts;drafts=drafts.filterIndexed{idx,_->idx!=i}}
                    }
                }
            }
            if(result.errors>0)Hint("还有 ${result.errors} 行需要修正，点「待修正」查看。",true)
            else if(result.added==0 && drafts.isNotEmpty())Hint("没有新课程，重复的课次将跳过。")
            Button(onClick={confirm=true},enabled=result.added>0 && result.errors==0 && !b.busy,
                modifier=Modifier.fillMaxWidth().padding(vertical=8.dp).heightIn(min=48.dp)){Text(if(replace)"核对覆盖范围" else "确认导入 ${result.added} 个时段")}
        } else if(report==null || report?.isSuccess==true)CircularProgressIndicator() else Hint(report?.exceptionOrNull()?.message?:"无法预览",true)
    }
    if(confirm && result!=null)Confirm("导入至「${t.name}」？",
        (if(replace)"将替换该表 ${t.courses.size} 个时段及 ${t.shifts.size} 条调课记录。" else "保留已有课程。")+"写入 ${result.added} 个时段，跳过 ${result.duplicates} 次重复，保留 ${result.conflicts} 个撞课时段。其他课表和日程不变。",
        if(replace)"确认覆盖" else "导入",{confirm=false}){
        b.commit("课程已导入",{b.home(it.active())}){book->
            require(book.terms.find{it.id==t.id}==t){"目标课表已变更，请重新预览"}
            book.withTerm(result.confirmed()).select(t.id)
        }
    }
}
