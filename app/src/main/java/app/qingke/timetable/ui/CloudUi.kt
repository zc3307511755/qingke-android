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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*

@Composable fun CloudConfig(b:Board){
    val ctx=LocalContext.current
    val settings=remember{CloudSettings(ctx)}
    val old=remember{settings.config()}
    var url by remember {mutableStateOf(old.url)}
    var model by remember {mutableStateOf(old.model)}
    var token by remember {mutableStateOf("")}
    var msg by remember{mutableStateOf("")}
    Form("云端 AI 设置",b::back,{
        val config=Config(url.trim(),model.trim())
        if(runCatching{endpoint(config.url)}.isFailure)msg="请使用 HTTPS 地址，不带参数或用户名。"
        else if(model.isBlank()||token.isBlank())msg="请填写视觉模型并重新输入密钥。"
        else runCatching{settings.save(config,token.trim())}.onSuccess{token="";b.say("配置已保存到本机");b.back()}.onFailure{msg="保存失败，请检查密钥或系统密钥库。"}
    }){
        Panel("可选的图片识别服务"){
            Hint("使用支持图片输入的 Chat Completions 兼容服务。按服务提供方的规则计费。离线识别无需配置。")
            Field("接口地址（含 /v1 或完整路径）",url){url=it.trim();token=""}
            Field("视觉模型名称",model){model=it}
            OutlinedTextField(token,{token=it},Modifier.fillMaxWidth(),label={Text("API 密钥")},singleLine=true,
                visualTransformation=PasswordVisualTransformation(),keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Password))
            Hint("更改地址会清空输入中的密钥。每次保存需重新填写，已保存密钥不会回显或进入备份。")
            if(msg!="")Hint(msg,true)
        }
        if(old.url.isNotEmpty())Panel {
            Text("当前服务  ${old.model}")
            Hint(old.url)
            TextButton(onClick={settings.clear();token="";b.say("已清除配置");b.back()}){Text("移除本机配置",color=colors.error)}
        }
    }
}
class CloudSession {
    var job by mutableStateOf<Job?>(null)
    var confirm by mutableStateOf(false)
    var suggestions by mutableStateOf(emptyList<Draft>())
    var message by mutableStateOf("")
    var generation by mutableIntStateOf(0)
    fun cancel(){
        generation++
        job?.cancel();job=null;message="已取消等待，保留本地结果。"
    }
}
@Composable fun CloudBar(b:Board,page:Preview,session:CloudSession,rows:List<Draft>,apply:(List<Draft>)->Unit){
    val bitmap=page.crop?:return
    val ctx=LocalContext.current
    val cfg=remember{CloudSettings(ctx).config()}
    val scope=rememberCoroutineScope()
    var review by remember{mutableStateOf(false)}
    Row(verticalAlignment=Alignment.CenterVertically) {
        if(session.job!=null){
            Text("正在询问模型…",Modifier.weight(1f))
            TextButton(onClick=session::cancel){Text("取消")}
        }else{
            TextButton(onClick={if(cfg.url=="")b.open(Section.CLOUD) else session.confirm=true}){Text(if(cfg.url=="")"配置云端 AI" else "云端辅助")}
            if(session.suggestions.isNotEmpty())Chip("核对 ${session.suggestions.size} 条建议",true){review=true}
            else Text(session.message,color=muted,fontSize=12.sp,lineHeight=16.sp)
        }
    }
    if(session.confirm)AlertDialog(onDismissRequest={session.confirm=false},title={Text("发送这张裁剪图？")},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            Image(bitmap.asImageBitmap(),"将发送的图片",Modifier.fillMaxWidth().heightIn(max=280.dp))
            Text(cfg.url);Text("模型  ${cfg.model}")
            Hint("这会发送图中所有可见内容和识别指令，可能产生费用。若有隐私信息，请返回重新裁剪。取消等待无法撤回已发出的数据。")
        }
    },dismissButton={TextButton(onClick={session.confirm=false}){Text("取消")}},confirmButton={TextButton(onClick={
        session.confirm=false
        val generation=++session.generation
        session.message=""
        session.job=page.scope.launch {
            try{
                val result=askCloud(ctx.applicationContext,cfg,bitmap,page.target)
                if(session.generation==generation)session.suggestions=result
            }catch(_:CancellationException){}catch(e:Exception){
                if(session.generation==generation)session.message=if(e is CloudIssue)e.message.orEmpty() else "网络或密钥不可用，保留本地结果"
            }finally{if(session.generation==generation)session.job=null}
        }
    }){Text("同意并发送")}})
    if(review)AlertDialog(onDismissRequest={review=false},title={Text("逐项采用建议")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            session.suggestions.forEach{d->
                val c=d.course
                val idx=rows.indexOfFirst{it.course.weekday==c.weekday && it.course.first==c.first && it.course.name==c.name}
                    .takeIf{it>=0}?:rows.indexOfFirst{it.course.name==c.name || it.course.weekday==c.weekday && it.course.first==c.first}
                Text("${c.name} · ${dayName(c.weekday)} ${c.periodText()}",fontWeight=FontWeight.Bold)
                Hint("${c.teacher}  ${c.room}  ${weekLabel(c.weeks)}")
                if(idx>=0){
                    val local=rows[idx].course
                    fun values(v:Course)=listOf(v.name,v.teacher,v.room,dayName(v.weekday),v.periodText(),weekLabel(v.weeks))
                    Hint("匹配本地第 ${idx+1} 行 · ${local.name}")
                    values(c).forEachIndexed{i,value->
                        val before=values(local)[i]
                        if(before!=value)TextButton(onClick={
                            val merged=mergeField(local,c,i)
                            apply(rows.toMutableList().apply{set(idx,Draft(merged,rows[idx].source,merged.invalid(page.target).orEmpty(),"已采用部分建议，请复核"))})
                        }){Text("${listOf("课程","教师","地点","星期","节次","周次")[i]}  $before → $value")}
                    }
                }
                Row{TextButton(onClick={apply(rows+d);session.suggestions=session.suggestions-d}){Text("补为新课程")};TextButton(onClick={session.suggestions=session.suggestions-d}){Text("忽略")}}
                HorizontalDivider()
            }
        }
    },confirmButton={TextButton(onClick={review=false}){Text("完成")}})
}
