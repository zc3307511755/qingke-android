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


import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.BitmapFactory
import java.io.File
import kotlinx.coroutines.*

@Composable fun Changes(b:Board,t:Term,row:Lesson?) {
    val origin=row?.date ?: b.today.takeIf { t.inTerm(it) } ?: t.anchor()
    var from by remember { mutableStateOf(origin) }
    var to by remember { mutableStateOf(origin) }
    var choice by remember { mutableIntStateOf(0) }
    var room by remember { mutableStateOf(row?.course?.room.orEmpty()) }
    var start by remember { mutableIntStateOf(row?.course?.first?:1) }
    var end by remember { mutableIntStateOf(row?.course?.last?:1) }
    var undo by remember {mutableStateOf(false)}
    val kind=if(row!=null) listOf(ShiftKind.SINGLE,ShiftKind.CANCEL_ONE)[choice] else
        listOf(ShiftKind.DAY,ShiftKind.SWAP,ShiftKind.CANCEL_DAY)[choice]
    val cancel=kind==ShiftKind.CANCEL_DAY || kind==ShiftKind.CANCEL_ONE
    val dest=if(cancel)from else to
    val keep=row!=null && start==row.course.first && end==row.course.last
    val edit=Shift(kind,from.toString(),dest.toString(),row?.course?.id.orEmpty(),row?.sourceWeek?:0,
        if(keep||row==null)0 else start,if(keep||row==null)0 else end,if(row==null)null else room)
    val items=remember(t){t.lessons()}
    val affected=items.filter { it.date==from && (row==null || it.key==row.key) }
    val error=when {
        !t.inTerm(from)||!t.inTerm(dest)->"日期应在本学期内"
        affected.isEmpty() && !(kind==ShiftKind.SWAP && items.any {it.date==dest})->"原日期没有课"
        !cancel && dest==from && (row==null || keep && room==row.course.room)->"请选择新日期或修改上课安排"
        else->null
    }
    val next=t.copy(shifts=t.shifts+edit)
    Form(row?.course?.name?:"调休与撤销",b::back) {
        Panel {
            Options(if(row!=null)listOf("单次调课","停课一次") else listOf("整天移动","整天互换","全天停课"),choice){choice=it}
            if(row==null)DateField("原日期",from){from=it} else Text("原安排  ${from.pretty()}  ${row.course.periodText()}")
            if(!cancel)DateField("目标日期",to){to=it}
            if(row!=null && !cancel) {
                PeriodRange(t,start,end){a,z->start=a;end=z}
                Field("新教室",room){room=it.take(180)}
            }
            if(error!=null)Hint(error) else {
                Hint("涉及 ${affected.size} 次原课。个人日程保持不变。")
                val arrivals=next.lessons().filter{it.date==dest}
                if(arrivals.any{a->arrivals.any{it.key!=a.key && it.overlaps(a,t)}})Hint("目标日期有撞课，保存后将同时保留。",true)
            }
            Button(onClick={b.save(next,"已调整"){b.home(next,next.week(dest))}},enabled=error==null,modifier=Modifier.fillMaxWidth()){Text("确认调整")}
        }
        if(t.shifts.isNotEmpty())Panel("调课记录") {
            OutlinedButton(onClick={undo=true}){Text("撤销最近一次")}
            t.shifts.asReversed().forEach { s->
                Text(listOfNotNull(t.courses.find{it.id==s.slot}?.name,s.label()).joinToString("  "),fontSize=14.sp)
            }
        }
    }
    if(undo)Confirm("撤销最近一次调整？",t.shifts.last().label(),"撤销",{undo=false}){
        b.save(t.copy(shifts=t.shifts.dropLast(1)),"已撤销"){}
    }
}

@Composable fun Manage(b:Board,t:Term){
    var selected by remember {mutableStateOf(setOf<String>())}
    var filter by remember {mutableStateOf("")}
    var order by remember {mutableIntStateOf(0)}
    var group by remember {mutableStateOf("")}
    var delete by remember {mutableStateOf(false)}
    val list=t.courses.filter { listOf(it.name,it.category,it.room,it.teacher).any { x->x.contains(filter,true) } }
    val sorted=when(order){1->list.sortedBy{it.name};2->list.sortedWith(compareBy({it.weekday},{it.first}));else->list.sortedBy{it.category}}
    Column(Modifier.fillMaxSize().background(colors.background).padding(horizontal=12.dp)) {
        Header("课程管理",back=b::back){Action(Mark.Plus,"添加课程"){b.open(EditCourse(t.newCourse()))}}
        Field("查找课程、教室、教师或分组",filter){filter=it}
        Options(listOf("按分组","按名称","按时间"),order,Modifier.padding(vertical=8.dp)){order=it}
        Row(verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={selected=if(selected.isEmpty())list.map{it.id}.toSet() else emptySet()}){Text(if(selected.isEmpty())"选择全部" else "取消选择")}
            Text("${selected.size} / ${list.size} 个时段",Modifier.weight(1f),fontSize=13.sp)
            if(selected.isNotEmpty())Action(Mark.Delete,"批量删除",colors.error){delete=true}
        }
        if(selected.isNotEmpty())Row(verticalAlignment=Alignment.CenterVertically){
            Field("分组名称",group,Modifier.weight(1f)){group=it.take(60)}
            TextButton(onClick={b.save(t.copy(courses=t.courses.map{if(it.id in selected)it.copy(category=group) else it}),"分组已更新"){ selected=emptySet() }}){ Text("应用分组") }
        }
        if(sorted.isEmpty())Hint("未找到时段，可用右上角加号添加。")
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
            items(sorted.size){i->
                val c=sorted[i]
                Row(Modifier.fillMaxWidth().background(colors.surface,RoundedCornerShape(14.dp)).clickable {b.open(EditCourse(c,c))}.padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(c.id in selected,{selected=if(it)selected+c.id else selected-c.id})
                    Column(Modifier.weight(1f)){
                        Text(c.name,fontWeight=FontWeight.Bold)
                        Hint("${dayName(c.weekday)} ${c.periodText()}  ${weekLabel(c.weeks)}")
                        if(c.category.isNotBlank())Text(c.category,color=brand,fontSize=12.sp)
                    }
                    Action(Mark.Plus,"增加上课时段"){b.open(EditCourse(c.copy(id=newId())))}
                }
            }
        }
    }
    if(delete)Confirm("删除 ${selected.size} 个时段？","相关单次调课也将删除。",dismiss={delete=false}){
        val deleting=selected
        b.remove("已删除 ${deleting.size} 个上课时段",{selected=emptySet()}){it.withTerm(t.dropCourses(deleting))}
    }
}

@Composable fun Wallpaper(name:String) {
    val context=LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(null,name){
        value=withContext(Dispatchers.IO){if(name.isEmpty())null else BitmapFactory.decodeFile(File(context.filesDir,"wall-$name").path)}
    }
    bitmap?.let { Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,alpha=.33f) }
}
@Composable fun Appearance(b:Board,t:Term) {
    var s by remember { mutableStateOf(t.style) }
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
        if(uri!=null)scope.launch {
            runCatching {
                val key=newId()
                withContext(Dispatchers.IO){
                    val bitmap=readBitmap(context,uri,1600)
                    File(context.filesDir,"wall-$key").outputStream().use {check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,86,it))}
                }
                s=s.copy(wallpaper=key)
            }.onFailure{b.say("图片读取失败")}
        }
    }
    Form("课表外观",b::back,{b.save(t.copy(style=s),"外观已更新")}) {
        Box(Modifier.fillMaxWidth().height((s.cellHeight*2).dp).clip(RoundedCornerShape(15.dp)).background(colors.surface)){
            Wallpaper(s.wallpaper)
            Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                listOf("高数","英语","美术","体育","管理学").forEachIndexed { i,label->
                    val p=ink(i,s.palette)
                    Box(Modifier.weight(1f).fillMaxHeight().background(p.fill.copy(alpha=s.opacity/100f),RoundedCornerShape(s.radius.dp)),contentAlignment=Alignment.Center){
                        Text(label,color=p.text,fontWeight=FontWeight.Bold,fontSize=s.font.sp)
                    }
                }
            }
        }
        Panel("周末列") {
            Text("周六");Options(listOf("按需","常显","隐藏"),s.sat){s=s.copy(sat=it)}
            Text("周日");Options(listOf("按需","常显","隐藏"),s.sun){s=s.copy(sun=it)}
            Hint("按需模式根据每周调课后的结果分别展开周六、周日。")
        }
        Panel("卡片") {
            Options(listOf("清新","柔和","浓彩","青绿"),s.palette){s=s.copy(palette=it)}
            fun range(x:Int,y:Int)=x.toFloat()..y.toFloat()
            Text("字号  ${s.font}");Slider(s.font.toFloat(),{s=s.copy(font=it.toInt())},valueRange=range(10,20))
            Text("行高  ${s.cellHeight}");Slider(s.cellHeight.toFloat(),{s=s.copy(cellHeight=it.toInt())},valueRange=range(36,128))
            Text("圆角  ${s.radius}");Slider(s.radius.toFloat(),{s=s.copy(radius=it.toInt())},valueRange=range(0,32))
            Text("不透明度  ${s.opacity}%");Slider(s.opacity.toFloat(),{s=s.copy(opacity=it.toInt())},valueRange=range(35,100))
            Row {Chip("选择背景图"){picker.launch("image/*")};TextButton(onClick={s=s.copy(wallpaper="")}){Text("清除背景")}}
        }
        Panel("显示内容"){
            Toggle("上下课倒计时",s.showCountdown,"本周和今日日程显示剩余时间与课次"){s=s.copy(showCountdown=it)}
            Toggle("显示当前时间线",s.nowLine,"仅在今天的作息范围内显示"){s=s.copy(nowLine=it)}
            Toggle("淡化今日已结束的课",s.dimPast){s=s.copy(dimPast=it)}
            Toggle("显示非本周课程",s.otherWeeks,"仅标记空闲格，点击可跳到实际开课周"){s=s.copy(otherWeeks=it)}
            Toggle("网格线",s.line){s=s.copy(line=it)}
            Toggle("节次时间",s.showTime){s=s.copy(showTime=it)}
            Toggle("教室",s.showRoom){s=s.copy(showRoom=it)}
            Toggle("教师",s.showTeacher){s=s.copy(showTeacher=it)}
        }
    }
}

fun readBitmap(ctx:android.content.Context,uri:android.net.Uri,limit:Int):android.graphics.Bitmap {
    require(uri.scheme=="content")
    fun stream()=checkNotNull(ctx.contentResolver.openInputStream(uri))
    val options=BitmapFactory.Options().apply{ inJustDecodeBounds=true }
    stream().use { BitmapFactory.decodeStream(it,null,options) }
    require(options.outWidth>0 && options.outHeight>0)
    options.inJustDecodeBounds=false
    while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize.coerceAtLeast(1)>limit)options.inSampleSize=options.inSampleSize.coerceAtLeast(1)*2
    val bitmap=stream().use { checkNotNull(BitmapFactory.decodeStream(it,null,options)) }
    val orientation=runCatching{stream().use {androidx.exifinterface.media.ExifInterface(it).getAttributeInt("Orientation",1)}}.getOrDefault(1)
    val transformation=android.graphics.Matrix().apply {
        when(orientation){
            2->setScale(-1f,1f)
            3->setRotate(180f)
            4->setScale(1f,-1f)
            5->{setRotate(90f);postScale(-1f,1f)}
            6->setRotate(90f)
            7->{setRotate(270f);postScale(-1f,1f)}
            8->setRotate(270f)
        }
    }
    return if(transformation.isIdentity)bitmap else android.graphics.Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,transformation,true)
}
