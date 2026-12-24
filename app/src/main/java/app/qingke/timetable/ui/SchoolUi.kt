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


import android.annotation.SuppressLint
import android.webkit.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.viewinterop.AndroidView
import app.qingke.timetable.exchange.*
import app.qingke.timetable.data.json
import kotlinx.coroutines.*
import com.google.gson.reflect.TypeToken

class SchoolPage(val t:Term):Page
@Composable fun SchoolUi(b:Board,page:SchoolPage){
    val ctx=LocalContext.current
    var vendor by remember { mutableStateOf(Campus.ZF) }
    var url by remember{mutableStateOf(vendor.address)}
    var query by remember{mutableStateOf("")}
    var opened by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    fun parse(read:()->List<GridTable>){
        if(busy)return
        busy=true
        val system=vendor
        error=""
        scope.launch{
            runCatching{withContext(Dispatchers.IO){schoolDrafts(page.t,system,read())}}.onSuccess{
                if(!isActive)return@launch
                opened=false
                b.open(Preview(page.t,it,system.title))
            }.onFailure{error="无法识别完整学期课表。请核对登录状态、星期列及周次，或返回改用截图和 CSV。"}
            busy=false
        }
    }
    val html=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) parse {fromHtml(decode(readFile(ctx,uri,2_000_000)))}
    }
    if(opened){
        Browser(url,{opened=false},{parse{it}})
        if(error.isNotBlank())AlertDialog(onDismissRequest={error=""},text={Text(error)},confirmButton={TextButton(onClick={error=""}){Text("知道了")}})
        return
    }
    Form("教务系统",b::back){
        Panel("查找学校"){
            Field("校名、简称或域名",query){query=it.take(80)}
            Options(Campus.entries.map{it.title},vendor.ordinal){
                vendor=Campus.entries[it];query="";url=vendor.address;error=""
            }
            val matches=remember(query,vendor){searchSchools(query,vendor)}
            if(matches.isEmpty())Hint("暂无匹配学校。请先选择教务类型，再填写学校公布的网址。")
            else if(query.isNotBlank())Hint("点选学校后核对登录入口。")
            matches.forEach{school->
                Row(Modifier.fillMaxWidth().clickable{
                    vendor=school.system;url=school.url;query=school.name;error=""
                }.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(school.name,fontWeight=FontWeight.SemiBold)
                        Hint("${school.system.title} · ${school.host}")
                    }
                    if(school.url==url && school.system==vendor)Glyph(Mark.Check,"已选择",brand)
                }
            }
            if(query.isNotEmpty())TextButton(onClick={query=""}){Text("清除搜索")}
        }
        Panel("登录入口"){
            val chosen=schools.firstOrNull{it.url==url && it.system==vendor}
            Text("${chosen?.name?:"自填地址"} · ${vendor.title}",fontWeight=FontWeight.Medium)
            Hint("请核对下方学校和域名，仅在学校允许时登录。已收录的公开入口尚未完成账号实测，部分需校园网。")
            Field("教务网址",url){url=it.trim()}
            Button(onClick={
                runCatching{schoolUrl(url)}.onSuccess{opened=true;error=""}.onFailure{error="请填写学校官方 https:// 地址，域名需以 .edu.cn 结尾。"}
            },enabled=!busy && (query.isBlank() || chosen==null || chosen.name==query),modifier=Modifier.fillMaxWidth()){Text("进入学校网站")}
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error!="")Hint(error,true)
        }
        Panel("操作说明"){
            Hint("在校方页面自行登录，选择学年和学期，打开完整个人周课表。点击「读取课表」仅提取当前同域页面中可见的星期表格。学校网页可能使用本机 WebView 登录存储，使用结束请在校方页面退出。晴课不读取密码。")
            Menu(Mark.File,"打开本地 HTML 课表","仅解析已保存的静态表格，不执行网页脚本"){html.launch(arrayOf("*/*"))}
            ImageEntry(b,page.t)
            Menu(Mark.Back,"Excel、CSV 或粘贴表格"){if(b.pages.getOrNull(b.pages.lastIndex-1)==Section.IMPORT)b.back() else b.open(Section.IMPORT)}
        }
    }
}
// On explicit request, serialize visible table cells only. No bridge or form access.
private val visibleGrid="""
(function(){
 if(location.origin!==ORIGIN || document.querySelector('input[type=password]'))return [];
 const output=[];
 const visit=(doc)=>{
 if(doc.querySelector('input[type=password]'))return;
 for(const table of Array.from(doc.querySelectorAll('table')).slice(0,60)){
 if(!table.offsetWidth || table.querySelector('table, input,textarea,select,button,[contenteditable]'))continue;
 const head=Array.from(table.rows).slice(0,6).map(r=>r.innerText).join(' ');
 if((head.match(/(?:星期|周|礼拜)\s*[一二三四五六日天1-7]/g)||[]).length<3 &&
    !(/课程名/.test(head)&&/星期|周几/.test(head)&&/节次/.test(head)))continue;
 const extract=c=>{
   if(!c.offsetWidth)return '';
   const blocks=Array.from(c.querySelectorAll('.kbcontent,.timetable_con,.kbcon')).filter(el=>el.offsetWidth&&el.innerText.trim());
   return (blocks.length>1?blocks.map(el=>el.innerText).join('\n-----\n'):c.innerText).slice(0,1200);
 };
 const rows=Array.from(table.rows).slice(0,120).filter(r=>r.offsetHeight).map(r=>
 Array.from(r.cells).slice(0,15).map(c=>({text:extract(c),span:c.colSpan,height:c.rowSpan})));
 output.push(rows);
 if(output.length>=5) break;
 }
 };
 visit(document);
 for(const f of Array.from(document.querySelectorAll('iframe')).slice(0,8)){
 if(f.offsetWidth && f.contentDocument && f.contentDocument.location.origin===location.origin)visit(f.contentDocument);
 }
 return output;
})()
"""
@SuppressLint("SetJavaScriptEnabled")
@Composable private fun Browser(url:String,exit:()->Unit,read:(List<GridTable>)->Unit){
    val start=remember{schoolUrl(url)}
    var view by remember{mutableStateOf<WebView?>(null)}
    var host by remember{mutableStateOf(start.host)}
    var status by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    androidx.activity.compose.BackHandler{if(view?.canGoBack()==true)view?.goBack() else exit()}
    Column(Modifier.fillMaxSize()){
        Header(host,"核对域名与所选学期",exit){
            TextButton(onClick={confirm=true},enabled=host==start.host){Text("读取课表")}
        }
        if(status!="")Hint(status,true)
        AndroidView(factory={ctx->
            WebView(ctx).apply{
                view=this
                settings.apply {
                    javaScriptEnabled=true;domStorageEnabled=true
                    allowFileAccess=false;allowContentAccess=false
                    mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    setSupportMultipleWindows(false);javaScriptCanOpenWindowsAutomatically=false
                    useWideViewPort=true;loadWithOverviewMode=true;builtInZoomControls=true;displayZoomControls=false
                }
                webViewClient=object:WebViewClient(){
                    override fun shouldOverrideUrlLoading(v:WebView,r:WebResourceRequest):Boolean{
                        val valid=runCatching{schoolUrl(r.url.toString())}.isSuccess
                        if(!valid)status="该跳转不支持，请返回使用导出文件。"
                        return !valid
                    }
                    override fun onPageStarted(v:WebView,u:String,icon:android.graphics.Bitmap?){
                        host=android.net.Uri.parse(u).host.orEmpty()
                        status=if(host!=start.host)"当前为其他域名，返回教务站点后才可读取。" else ""
                    }
                    override fun onReceivedError(v:WebView,r:WebResourceRequest,e:WebResourceError){
                        if(r.isForMainFrame)status="网页无法打开，请检查网络、网址或校园网限制。"
                    }
                }
                loadUrl(url)
            }
        },modifier=Modifier.fillMaxWidth().weight(1f),onRelease={it.stopLoading();it.destroy()},update={})
    }
    if(confirm)Confirm("确认已打开目标学期？","仅在学校允许的情况下读取 $host 页面中显示的课表，并在本机预览。","读取",{confirm=false}){
        val web=view
        if(web!=null && runCatching{schoolUrl(web.url.orEmpty()).host==start.host}.getOrDefault(false)){
            web.evaluateJavascript(visibleGrid.replace("ORIGIN",json.toJson("https://"+start.host))){raw->
                val parsed=runCatching{
                    require(raw.length<=2_000_000)
                    json.fromJson<List<GridTable>>(raw,object:TypeToken<List<GridTable>>(){}.type)
                }.getOrNull()
                read(parsed.orEmpty())
            }
        }
    }
}
