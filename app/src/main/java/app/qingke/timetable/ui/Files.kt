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
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.content.FileProvider
import android.content.Intent
import java.io.File
import kotlinx.coroutines.*

@Composable fun FilesPage(b:Board,book:Book){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var t by remember {mutableStateOf(book.active())}
    var op by remember {mutableIntStateOf(0)}
    var message by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var incoming by remember{mutableStateOf<Term?>(null)}
    var backup by remember{mutableStateOf<Book?>(null)}
    var confirm by remember{mutableStateOf(false)}
    fun task(block:suspend ()->Unit){
        if(busy)return
        scope.launch{
            busy=true;message=""
            try{block()}catch(e:Exception){
                message=if(e is IllegalArgumentException && e.message?.startsWith("暂不支持")==true)e.message.orEmpty()
                else "无法读写文件。请检查文件类型、版本、完整性和存储权限，原课表已保留。"
            }finally{busy=false}
        }
    }
    val create=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")){uri->
        if(uri!=null)task{
            withContext(Dispatchers.IO){
                val data=when(op){0->Transfer.backup(book);1->Transfer.share(t);else->Transfer.calendar(t)}
                checkNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use{it.write(data)}
            }
            b.say("文件已保存")
        }
    }
    val open=rememberLauncherForActivityResult(OpenDocument()){uri->
        if(uri!=null)task{
            if(op==0)backup=withContext(Dispatchers.IO){Transfer.restore(readFile(ctx,uri,16_000_000))}
            else incoming=withContext(Dispatchers.IO){Transfer.receive(readFile(ctx,uri,16_000_000))}
        }
    }
    Form("分享与备份",b::back){
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Hint(message,true)
        Panel("选择对外分享的课表"){
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                book.terms.forEach{table->Chip(table.name,t.id==table.id){t=table}}
            }
            Hint("分享包含课程、教师、教室、作息和调课。排除私人备注、个人日程、背景图和 API 配置。")
            if(t.shifts.any{it.customStart!=null})Hint("这张课表含单次自定义时刻，接收方需使用晴课 1.6.0 或更高版本。")
            Menu(Mark.Share,"发送课表文件","接收方可在晴课中打开 .qkt 文件"){
                task{
                    val file=withContext(Dispatchers.IO){
                        val dir=File(ctx.cacheDir,"sent").apply{mkdirs()}
                        dir.listFiles()?.filter{System.currentTimeMillis()-it.lastModified()>86400000}?.forEach{it.delete()}
                        File(dir,"晴课-${newId().take(8)}.qkt").apply{writeBytes(Transfer.share(t))}
                    }
                    val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".files",file)
                    val intent=Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM,uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(intent,"发送课表"))
                }
            }
            Menu(Mark.File,"保存分享文件"){op=1;create.launch("晴课-分享-${b.today}.qkt")}
            Menu(Mark.Import,"导入分享文件"){op=1;open.launch(arrayOf("*/*"))}
            Menu(Mark.Calendar,"导出 ICS 日历","按实际日期和手机时区生成。之后的调课需重新导出。"){
                op=2;create.launch("晴课-课程-${b.today}.ics")
            }
        }
        Panel("个人备份"){
            Hint("未加密的 .qkb 文件包含全部 ${book.terms.size} 张课表、私人备注、个人日程与提醒设置。请妥善保管。背景图、组件绑定和 API 配置仅留在本机。")
            if(book.terms.any{it.needsExtendedFormat()})Hint("含本次备注或单次自定义时刻的备份，需使用晴课 1.6.0 或更高版本恢复。")
            Menu(Mark.File,"保存个人备份"){op=0;create.launch("晴课-个人备份-${b.today}.qkb")}
            Menu(Mark.Import,"从备份恢复","校验文件并预览，确认后替换本机全部课表和日程"){op=0;open.launch(arrayOf("*/*"))}
        }
    }
    incoming?.let { source->
        AlertDialog(onDismissRequest={incoming=null},title={Text("导入「${source.name}」")},text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                Text("${source.startDate} 开学 · ${source.weekCount} 周\n${source.courses.size} 个时段 · ${source.shifts.size} 次调整")
                Hint("新建课表会原样保留作息和调课。合并时按调整后的周次、星期和时间导入，使用目标学期的日期。")
                source.courses.forEach { Text("${it.name}  ${dayName(it.weekday)} ${it.periodText()}  ${weekLabel(it.weeks)}",fontSize=14.sp) }
            }
        },confirmButton={TextButton(onClick={
            incoming=null
            b.commit("已新建课表",{b.home(it.active())}){it.addTerm(source)}
        }){Text("新建独立课表")}},dismissButton={TextButton(onClick={
            val drafts=source.lessons().groupBy{it.course.copy(weekday=it.date.dayOfWeek.value,weeks=emptyList())}.map{(c,items)->
                Draft(c.copy(id=newId(),weeks=items.map{source.week(it.date)}.distinct(),customStart=c.start(source),customEnd=c.end(source)),"分享文件")
            }
            incoming=null;b.open(Preview(t,drafts,"分享文件"))
        }){Text("合并预览")}})
    }
    backup?.let{ saved->
        if(!confirm)Confirm("恢复预览","备份含 ${saved.terms.size} 张课表、${saved.terms.sumOf{it.courses.size}} 个时段、${saved.agenda.size} 条日程。当前课表为「${saved.active().name}」。恢复后请重新核对提醒权限。","继续",{backup=null}){backup=saved;confirm=true}
        else Confirm("替换本机数据？","本机 ${book.terms.size} 张课表及 ${book.agenda.size} 条日程将被替换。建议先保存个人备份。","确认恢复",{backup=null;confirm=false}){
            b.commit("已恢复，请检查通知权限",{b.home(it.active())}){saved}
        }
    }
}
