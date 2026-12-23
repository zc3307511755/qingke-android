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

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlin.math.*

@Composable fun Timetable(b:Board,t:Term,entries:List<Lesson>) {
    val w=b.week.coerceIn(1,t.weekCount)
    val current=t.week(b.today)
    val start=t.date(w,t.firstDay)
    val end=start.plusDays(6)
    val rows=remember(w,entries,t) { entries.filter { it.date in start..end } }
    val days=t.visibleDays(w,rows,b.expanded)
    val hidden=rows.count { it.date.dayOfWeek.value !in days }
    val scroll=rememberScrollState()
    val swipe=Modifier.pointerInput(w,t.id) {
        var dx=0f
        detectHorizontalDragGestures(onDragStart={dx=0f},onDragEnd={
            when {
                dx< -48.dp.toPx() -> if(w<t.weekCount)b.goWeek(t,w+1) else b.say("已到学期最后一周")
                dx>48.dp.toPx() -> if(w>1)b.goWeek(t,w-1) else b.say("已到学期第一周")
            }
        }) { change,amount -> change.consume();dx+=amount }
    }
    Column(Modifier.fillMaxSize().background(colors.surface)) {
        Row(Modifier.fillMaxWidth().padding(start=15.dp,end=5.dp,top=6.dp,bottom=5.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { b.chooseWeek=true }.padding(5.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("第 $w 周",fontSize=25.sp,lineHeight=31.sp,fontWeight=FontWeight.Bold,maxLines=1)
                    Spacer(Modifier.width(4.dp));Glyph(Mark.Down,tint=muted,size=16)
                }
                val dateLabel=when {
                    current==w -> b.today.pretty()
                    current<1 && w==1 -> "${t.startDate.asDate().monthValue}月${t.startDate.asDate().dayOfMonth}日开学"
                    current>t.weekCount && w==t.weekCount -> "本学期已结束"
                    else -> "${start.monthValue}月${start.dayOfMonth}日 – ${end.monthValue}月${end.dayOfMonth}日"
                }
                Text(dateLabel,color=muted,fontSize=13.sp,lineHeight=20.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            if(current in 1..t.weekCount && current!=w) TextButton(onClick={b.goWeek(t,current)},contentPadding=PaddingValues(horizontal=6.dp)) {Text("本周")}
            Action(Mark.Plus,"添加课程"){ b.open(EditCourse(t.newCourse())) }
            Action(Mark.Import,"导入课程"){ b.open(Section.IMPORT) }
            Action(Mark.Share,"分享与备份"){ b.open(Section.FILES) }
        }
        if(t.courses.isEmpty())Welcome(b,t)
        if(hidden>0 || b.expanded) {
            Row(Modifier.fillMaxWidth().background(colors.primaryContainer).clickable { b.expanded=!b.expanded }.padding(horizontal=18.dp,vertical=8.dp)) {
                Text(if(hidden>0)"有 $hidden 次周末课被隐藏" else "正在显示完整一周",Modifier.weight(1f),fontSize=13.sp,color=colors.onPrimaryContainer)
                Text(if(b.expanded)"恢复默认" else "展开",color=brand,fontWeight=FontWeight.Bold,fontSize=13.sp)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().then(swipe).padding(end=6.dp)) {
            val left=if(t.style.showTime)46.dp else 32.dp
            Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("${start.monthValue}月",Modifier.width(left),textAlign=TextAlign.Center,fontSize=12.sp,color=muted,maxLines=1)
                days.forEach { day->
                    val date=t.date(w,day)
                    val today=b.today==date
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).clickable { b.date=date;b.tab=0 },
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        Text(weekdays[day-1],fontSize=13.sp,lineHeight=19.sp,color=if(today)brand else muted,fontWeight=FontWeight.Medium)
                        Box(Modifier.size(29.dp).clip(CircleShape).background(if(today)brand else Color.Transparent),contentAlignment=Alignment.Center){
                            Text(date.dayOfMonth.toString(),fontSize=15.sp,lineHeight=18.sp,fontWeight=FontWeight.Bold,color=if(today)colors.onPrimary else colors.onSurface)
                        }
                    }
                }
            }
            val cell=t.style.cellHeight.dp
            val total=cell*t.periods.size
            Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)) {
                Box(Modifier.fillMaxWidth().height(total)){ Wallpaper(t.style.wallpaper) }
                Row(Modifier.fillMaxWidth().height(total)) {
                    Column(Modifier.width(left)) {
                        t.periods.forEachIndexed { i,p->
                            Column(Modifier.fillMaxWidth().height(cell).clip(RoundedCornerShape(6.dp)).clickable { b.open(Section.TIMES) },
                                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                                Text((i+1).toString(),fontWeight=FontWeight.SemiBold,fontSize=14.sp,lineHeight=17.sp,maxLines=1)
                                if(t.style.showTime)Text(timeText(p.start),color=muted,fontSize=10.sp,lineHeight=14.sp,maxLines=1)
                                if(t.style.showTime && t.style.cellHeight>=65)Text(timeText(p.end),color=muted,fontSize=10.sp,lineHeight=14.sp,maxLines=1)
                            }
                        }
                    }
                    days.forEach { day ->
                        val date=t.date(w,day)
                        val items=rows.filter { it.date==date }
                        Box(Modifier.weight(1f).fillMaxHeight()) { DayColumn(b,t,date,items,cell) }
                    }
                }
            }
        }
    }
}

@Composable private fun Welcome(b:Board,t:Term) {
    Column(Modifier.fillMaxWidth().padding(horizontal=15.dp,vertical=6.dp).clip(RoundedCornerShape(21.dp))
        .background(colors.primaryContainer).padding(17.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("开始新学期",fontSize=21.sp,lineHeight=29.sp,fontWeight=FontWeight.Bold,color=colors.onPrimaryContainer)
                Row(Modifier.clickable { b.open(EditTerm(t)) }.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text("${t.startDate} 开学  ·  ${t.weekCount} 周",fontSize=13.sp,color=colors.onPrimaryContainer)
                    Spacer(Modifier.width(6.dp));Glyph(Mark.Edit,tint=colors.onPrimaryContainer,size=15)
                }
            }
            MiniCalendar()
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Button(onClick={b.open(EditCourse(t.newCourse()))},contentPadding=PaddingValues(horizontal=17.dp,vertical=10.dp)) {Text("添加第一门课")}
            TextButton(onClick=b::example,contentPadding=PaddingValues(horizontal=5.dp)){ Text("体验示例课表",color=colors.onPrimaryContainer) }
        }
    }
}
@Composable private fun MiniCalendar() {
    Canvas(Modifier.size(73.dp,60.dp)) {
        val green=Color(0xFF00765F)
        fun rect(x:Int,y:Int,w:Int,h:Int,r:Int,color:Color) {
            drawRoundRect(color,Offset(x.dp.toPx(),y.dp.toPx()),androidx.compose.ui.geometry.Size(w.dp.toPx(),h.dp.toPx()),
                androidx.compose.ui.geometry.CornerRadius(r.dp.toPx()))
        }
        rect(8,10,58,48,9,Color(0x6646967C))
        rect(4,6,58,48,9,Color.White)
        rect(4,6,58,12,6,green)
        rect(4,12,58,7,0,green)
        rect(17,1,4,11,2,Color(0xFF54CEA9));rect(45,1,4,11,2,Color(0xFF54CEA9))
        rect(10,24,11,18,3,Color(0xFFC0B4FA));rect(25,32,12,16,3,Color(0xFF8CDCC2))
        rect(41,24,13,8,3,Color(0xFF93C4FD))
        drawCircle(Color(0xFFFFBD4F),10.dp.toPx(),Offset(59.dp.toPx(),44.dp.toPx()))
        drawLine(Color.White,Offset(55.dp.toPx(),44.dp.toPx()),Offset(58.dp.toPx(),47.dp.toPx()),2.dp.toPx())
        drawLine(Color.White,Offset(58.dp.toPx(),47.dp.toPx()),Offset(64.dp.toPx(),40.dp.toPx()),2.dp.toPx())
    }
}

@Composable private fun DayColumn(b:Board,t:Term,date:LocalDate,items:List<Lesson>,cell:Dp) {
    val day=date.dayOfWeek.value
    val grid=colors.outlineVariant
    val todayFill=colors.primaryContainer.copy(alpha=.3f)
    val n=t.periods.size
    val isToday=date==b.today
    var selection by remember(date) {mutableStateOf<IntRange?>(null)}
    Box(Modifier.fillMaxSize().drawGrid(cell,n,grid,t.style.line,if(isToday)todayFill else Color.Transparent)
        .pointerInput(t,date,items) {
            var anchor=1
            var y=0f
            fun period()=(y/cell.toPx()).toInt().coerceIn(0,n-1)+1
            detectDragGesturesAfterLongPress(onDragStart={
                y=it.y;anchor=period();selection=anchor..anchor
            },onDragCancel={selection=null},onDragEnd={
                selection?.let { b.open(EditCourse(t.newCourse(day,it.first,it.last))) }
                selection=null
            }) { change,delta->
                change.consume();y+=delta.y;selection=minOf(period(),anchor)..maxOf(period(),anchor)
            }
        }
        .pointerInput(t,date){
            detectTapGestures { spot ->
                val p=(spot.y/cell.toPx()).toInt().coerceIn(0,n-1)+1
                b.open(EditCourse(t.newCourse(day,p,p)))
            }
        }) {
        selection?.let { Box(Modifier.offset(y=cell*(it.first-1)).height(cell*it.count()).fillMaxWidth().background(brand.copy(alpha=.33f))) }
        blocks(items).forEach { group ->
            val first=group.minOf { it.course.first }
            val last=group.maxOf { it.course.last }
            val c=group.first().course
            val style=t.style
            val paint=ink(c.color,style.palette)
            val height=cell*(last-first+1)
            val short=height<76.dp
            val title=if(group.size>1)group.joinToString(" / "){it.course.name} else c.name
            val detail=listOfNotNull(c.room.takeIf{style.showRoom && it.isNotBlank()},c.teacher.takeIf{style.showTeacher && it.isNotBlank()}).joinToString(" ")
            val tag=when { group.size>1 -> "${group.size} 门"; group.first().moved -> "调课"; else -> "" }
            val font=style.font
            val scale=LocalDensity.current.fontScale
            val lines=((height.value-8f)/(scale*(font+4))).toInt().coerceAtLeast(1)
            Column(Modifier.offset(y=cell*(first-1)).height(height).fillMaxWidth().padding(1.5.dp)
                .clip(RoundedCornerShape(style.radius.dp)).background(paint.fill.copy(alpha=style.opacity/100f))
                .clickable { b.details=group }.padding(horizontal=2.dp,vertical=2.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Text(title,fontWeight=FontWeight.Bold,fontSize=font.sp,lineHeight=(font+4).sp,textAlign=TextAlign.Center,color=paint.text,
                    maxLines=(lines-(if(tag!="")1 else 0)-(if(detail!="" && group.size==1)1 else 0)).coerceIn(1,4),overflow=TextOverflow.Ellipsis)
                if(group.size==1 && detail!="" && (lines>2 || tag=="" && lines>=2)) {
                    if(!short)Spacer(Modifier.height(4.dp))
                    Text(detail,fontSize=(font-2).coerceAtLeast(10).sp,lineHeight=(font+1).sp,color=paint.text,textAlign=TextAlign.Center,
                        maxLines=if(lines>=5 && tag=="")2 else 1,overflow=TextOverflow.Ellipsis)
                }
                if(tag.isNotBlank() && lines>=2) {
                    if(!short)Spacer(Modifier.height(3.dp))
                    Text(tag,fontSize=10.sp,lineHeight=13.sp,maxLines=1,color=paint.fill,fontWeight=FontWeight.Bold,
                        modifier=Modifier.clip(RoundedCornerShape(4.dp)).background(paint.text).padding(horizontal=4.dp,vertical=1.dp))
                }
            }
        }
    }
}

private fun blocks(items:List<Lesson>):List<List<Lesson>> {
    val out=mutableListOf<MutableList<Lesson>>()
    var end=0
    for(item in items.sortedBy { it.course.first }) {
        if(item.course.first>end)out.add(mutableListOf())
        out.last().add(item)
        end=maxOf(end,item.course.last)
    }
    return out
}

private fun Modifier.drawGrid(cell:Dp,n:Int,grid:Color,show:Boolean,fill:Color)=this.then(Modifier.drawBehind {
    drawRect(fill)
    if(show) {
        drawRect(grid,style=Stroke(width=1.dp.toPx()))
        repeat(n-1) { val y=(it+1)*cell.toPx();drawLine(grid,Offset(0f,y),Offset(size.width,y),.55.dp.toPx()) }
    }
})

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun WeekSheet(b:Board,t:Term,items:List<Lesson>) {
    val current=t.week(b.today)
    ModalBottomSheet(onDismissRequest={b.chooseWeek=false},containerColor=colors.surface,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(15.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(t.name,Modifier.weight(1f),fontSize=22.sp,fontWeight=FontWeight.Bold)
                TextButton(onClick={ b.open(Section.TABLES) }){ Text("切换课表") }
            }
            val count=items.count { t.week(it.date)==b.week }
            Hint("第 ${b.week} 周共有 $count 次课。左右滑动可切周，点击日期查看日程，长按空格并拖动可选择连续节次。")
            NumberGrid(t.weekCount,listOf(b.week)){ b.goWeek(t,it) }
            if(current in 1..t.weekCount)Button(onClick={ b.goWeek(t,current) },Modifier.fillMaxWidth()){Text("回到本周 · 第 $current 周")}
            Toggle("临时显示周六、周日",b.expanded,"切周后恢复课表设置"){b.expanded=it;b.chooseWeek=false}
            Menu(Mark.Calendar,"学期设置","开学日 ${t.startDate}  ·  共 ${t.weekCount} 周"){b.open(EditTerm(t))}
        }
    }
}
