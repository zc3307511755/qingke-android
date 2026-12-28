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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo

@Composable fun Timetable(b:Board,t:Term,entries:List<Lesson>) {
    val w=b.week.coerceIn(1,t.weekCount)
    val current=t.week(b.today)
    val start=t.date(w,t.firstDay)
    val end=start.plusDays(6)
    val rows=remember(w,entries,t) { entries.filter { it.date in start..end } }
    val days=t.visibleDays(w,rows,b.expanded)
    val hidden=rows.count { it.date.dayOfWeek.value !in days }
    val hints=remember(t,w,entries){
        t.weekHints(w,entries,rows).mapValues{(day,choices)->
            val occupied=rows.filter{it.date.dayOfWeek.value==day}.toMutableList()
            choices.filter{candidate->
                val c=candidate.course
                val free=occupied.none{it.course.start(t)<c.end(t) && c.start(t)<it.course.end(t)}
                if(free)occupied.add(candidate)
                free
            }
        }
    }
    val window=LocalWindowInfo.current.containerSize
    val density=LocalDensity.current
    val small=window.width<360*density.density || density.fontScale>1.18f
    val minimumHeight=if(density.fontScale>1.38f)575 else 510
    val short=window.height < minimumHeight*density.density
    val travel=remember { Animatable(0f) }
    var previous by remember { mutableIntStateOf(w) }
    LaunchedEffect(w){
        if(previous!=w){
            travel.snapTo(if(w>previous)1f else -1f)
            previous=w
            travel.animateTo(0f,tween(180))
        }
    }
    val swipe=Modifier.pointerInput(w,t.id) {
        var dx=0f
        detectHorizontalDragGestures(onDragStart={dx=0f},onDragEnd={
            when {
                dx< -48.dp.toPx() -> if(w<t.weekCount)b.goWeek(t,w+1) else b.say("已到学期最后一周")
                dx>48.dp.toPx() -> if(w>1)b.goWeek(t,w-1) else b.say("已到学期第一周")
            }
        }) { change,amount -> change.consume();dx+=amount }
    }
    val inset=if(small)8.dp else 13.dp
    Column(Modifier.fillMaxSize().padding(horizontal=inset)) {
        Row(Modifier.fillMaxWidth().padding(horizontal=4.dp,vertical=if(short)0.dp else 4.dp),
            horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
            val huge=density.fontScale>1.45f || (small && density.fontScale>1.18f)
            Row(Modifier.clip(CircleShape).clickable { b.chooseWeek=true }.heightIn(min=48.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.border(1.dp,brand.copy(alpha=.27f),CircleShape)
                    .background(colors.surface.copy(alpha=.42f),CircleShape)
                    .padding(horizontal=if(small)10.dp else 14.dp,vertical=9.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    if(!huge)Glyph(Mark.Calendar,tint=brand,size=18)
                    Text("第 $w 周",fontSize=15.sp,lineHeight=20.sp,fontWeight=FontWeight.SemiBold,maxLines=1)
                    Glyph(Mark.Arrows,tint=brand,size=16)
                }
            }
            if(current in 1..t.weekCount && current!=w && !huge){
                TextButton(onClick={b.goWeek(t,current)},contentPadding=PaddingValues(2.dp)){Text("本周")}
            }
            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd){
                Row(Modifier.clip(CircleShape).clickable { b.open(Section.TABLES) }.heightIn(min=48.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Row(Modifier.background(colors.surfaceVariant.copy(alpha=.93f),CircleShape)
                        .padding(horizontal=if(small)10.dp else 14.dp,vertical=9.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        if(!huge)Glyph(Mark.Layers,tint=brand,size=18)
                        Text(t.name,Modifier.weight(1f,fill=false),fontSize=15.sp,lineHeight=20.sp,
                            fontWeight=FontWeight.Medium,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Glyph(Mark.Down,tint=brand,size=16)
                    }
                }
            }
            if(short){
                Action(Mark.Import,"导入课程"){b.open(Section.IMPORT)}
                Action(Mark.Image,"自定义背景"){b.editPaper(t)}
            }
        }
        if(t.courses.isEmpty()){
            if(short)TextButton(onClick={b.open(Section.WELCOME)}){Text("新学期引导")} else Welcome(b,t)
        }else if(current !in 1..t.weekCount){
            Text(if(current<1)"${t.startDate} 开学" else "本学期已结束",
                Modifier.padding(start=6.dp,bottom=4.dp),fontSize=13.sp,color=muted)
        }
        if(hidden>0 || b.expanded) {
            Row(Modifier.fillMaxWidth().background(colors.primaryContainer).clickable { b.expanded=!b.expanded }.padding(horizontal=18.dp,vertical=8.dp)) {
                Text(if(hidden>0)"有 $hidden 次周末课被隐藏" else "正在显示完整一周",Modifier.weight(1f),fontSize=13.sp,color=colors.onPrimaryContainer)
                Text(if(b.expanded)"恢复默认" else "展开",color=brand,fontWeight=FontWeight.Bold,fontSize=13.sp)
            }
        }
        val wideText=density.fontScale>1.16f
        val leftWidth=if(density.fontScale>1.65f)72 else if(wideText)60 else if(t.style.showTime)41 else 31
        val minGrid=leftWidth+6+(if(density.fontScale>1.65f)82 else if(wideText)62 else 43)*days.size
        val pan=window.width/density.density - 2*inset.value < minGrid
        val drag=remember(t,w,days,window,b.fullHours){WeekDrag(t,density.density)}
        val horizontal=rememberScrollState()
        val move=if(pan)Modifier.horizontalScroll(horizontal).width(minGrid.dp) else swipe
        val frame=RoundedCornerShape(17.dp)
        val veil=if(t.style.photoVisible).60f else if(LocalDim.current).35f else .18f
        Column(Modifier.weight(1f).fillMaxWidth().padding(top=3.dp).clip(frame)
            .background(colors.surface.copy(alpha=veil)).border(.8.dp,brand.copy(alpha=.13f),frame)
            .onGloballyPositioned{drag.viewport=it}.then(move).graphicsLayer{
            translationX=travel.value*22.dp.toPx()
            alpha=1f-.3f*kotlin.math.abs(travel.value)
        }) {
            val left=leftWidth.dp
            Row(Modifier.fillMaxWidth().background(colors.surface.copy(alpha=.78f)).padding(end=5.dp).padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("${start.monthValue}月",Modifier.width(left),textAlign=TextAlign.Center,fontSize=12.sp,color=muted,maxLines=1)
                days.forEach { day->
                    val date=t.date(w,day)
                    val today=b.today==date
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).clickable { b.date=date;b.tab=0 },
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        Text(dayName(day),fontSize=12.sp,lineHeight=19.sp,color=if(today)brand else muted,fontWeight=FontWeight.Medium)
                        Box(Modifier.sizeIn(minWidth=29.dp,minHeight=29.dp).size(with(density){24.sp.toDp()}).clip(CircleShape).background(if(today)brand else Color.Transparent),contentAlignment=Alignment.Center){
                            Text(date.dayOfMonth.toString(),maxLines=1,fontSize=15.sp,lineHeight=18.sp,fontWeight=FontWeight.Bold,color=if(today)colors.onPrimary else colors.onSurface)
                        }
                    }
                }
            }
            HorizontalDivider(thickness=.6.dp,color=brand.copy(alpha=.09f))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val height=maxHeight.value
                val axis=remember(t,rows,hints,days,height,density.fontScale,b.fullHours){
                    val visible=rows.filter{it.date.dayOfWeek.value in days}+days.flatMap{hints[it].orEmpty()}
                    TimeAxis.week(t,visible,height,density.fontScale,b.fullHours)
                }
                val scroll=key(t.id,w,b.fullHours,axis.start,axis.end){rememberScrollState()}
                Box(Modifier.fillMaxSize().onGloballyPositioned{drag.vertical=it}.verticalScroll(scroll)) {
                    Row(Modifier.fillMaxWidth().height(axis.height.dp).padding(end=5.dp)) {
                        Box(Modifier.width(left).fillMaxHeight().background(colors.surface.copy(alpha=.72f))) {
                            axis.ticks.forEach{p->
                                val size=axis.span(p.start,p.end)
                                val gap=p.number==0
                                if(!gap || t.style.showTime && size>=32*density.fontScale){
                                    val active=current==w && b.minute in p.start until p.end
                                    Column(Modifier.offset(y=axis.y(p.start).dp).fillMaxWidth().height(size.dp)
                                        .clip(RoundedCornerShape(6.dp)).clickable { b.open(Section.TIMES) },
                                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                                        if(!gap)Text(p.number.toString(),color=if(active)brand else colors.onSurface,
                                            fontWeight=if(active)FontWeight.Bold else FontWeight.SemiBold,fontSize=13.sp,lineHeight=17.sp,maxLines=1)
                                        val between=gap && p.start>axis.start && p.end<axis.end
                                        if(t.style.showTime){
                                            val label=when{
                                                !between -> timeText(p.start)
                                                p.start<=720 && p.end>=780 -> "午休"
                                                else -> "课间"
                                            }
                                            Text(label,color=muted,fontSize=11.sp,lineHeight=14.sp,maxLines=1)
                                        }
                                        if(t.style.showTime && !between && (gap || size>=58*density.fontScale))
                                            Text(timeText(p.end),color=muted,fontSize=11.sp,lineHeight=14.sp,maxLines=1)
                                        if(active && !gap && size>=52*density.fontScale)Box(Modifier.padding(top=2.dp).size(13.dp,2.dp).background(brand,CircleShape))
                                    }
                                }
                            }
                        }
                        days.forEach { day ->
                            val date=t.date(w,day)
                            val items=rows.filter { it.date==date }
                            Box(Modifier.weight(1f).fillMaxHeight()) { DayColumn(b,t,date,items,hints[day].orEmpty(),axis,drag) }
                        }
                    }
                }
                drag.Feedback(b,t,axis,if(pan)horizontal else null,scroll)
            }
        }
        if(!short && t.courses.isNotEmpty()){
            if(current==w){
                val focus=focusLesson(b,t,entries)
                if(focus==null)EndOfDay(b,t,rows)
                focus?.let{
                    Box(Modifier.padding(horizontal=3.dp).padding(top=9.dp)){FocusRow(b,t,it,entries)}
                }
            }else if(current in 1..t.weekCount){
                Row(Modifier.fillMaxWidth().padding(top=9.dp).clip(RoundedCornerShape(18.dp))
                    .background(colors.surface.copy(alpha=.93f)).clickable{b.goWeek(t,current)}
                    .heightIn(min=48.dp).padding(horizontal=15.dp),verticalAlignment=Alignment.CenterVertically){
                    Glyph(Mark.Calendar,tint=brand,size=19)
                    Text("返回本周",Modifier.weight(1f).padding(start=10.dp),fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                    Text("第 $current 周",color=muted,fontSize=14.sp)
                    Glyph(Mark.Right,tint=muted,size=15)
                }
            }
        }
    }
}

@Composable private fun Welcome(b:Board,t:Term) {
    Column(Modifier.fillMaxWidth().padding(bottom=6.dp).clip(RoundedCornerShape(20.dp))
        .background(colors.surface.copy(alpha=.91f)).padding(horizontal=16.dp,vertical=10.dp),
        verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Glyph(Mark.Calendar,tint=brand,size=30)
            Column(Modifier.weight(1f)){
                Row(Modifier.clickable{b.open(Section.WELCOME)}.heightIn(min=40.dp),verticalAlignment=Alignment.CenterVertically){
                        Text("新学期引导",fontSize=20.sp,fontWeight=FontWeight.Bold)
                        Spacer(Modifier.width(6.dp));Glyph(Mark.Right,size=18)
                    }
                Row(Modifier.clickable{b.open(EditTerm(t))}.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("${t.startDate} 开学  ·  ${t.weekCount} 周",Modifier.weight(1f,fill=false),fontSize=13.sp,color=muted)
                    Spacer(Modifier.width(6.dp));Glyph(Mark.Edit,tint=muted,size=16)
                }
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Button(onClick={b.open(Section.WELCOME)},modifier=Modifier.weight(1f),
                contentPadding=PaddingValues(6.dp)){Text("设置作息与导入",textAlign=TextAlign.Center)}
            TextButton(onClick=b::example,modifier=Modifier.weight(1f),
                contentPadding=PaddingValues(4.dp)){Text("体验示例课表",textAlign=TextAlign.Center)}
        }
    }
}

@Composable private fun DayColumn(b:Board,t:Term,date:LocalDate,items:List<Lesson>,hints:List<Lesson>,axis:TimeAxis,drag:WeekDrag) {
    val day=date.dayOfWeek.value
    val grid=brand.copy(alpha=.078f)
    val todayFill=colors.primaryContainer.copy(alpha=.09f)
    val isToday=date==b.today
    val showNow=isToday && t.style.nowLine && b.minute in axis.start until axis.end
    var selection by remember(date,axis) {mutableStateOf<Course?>(null)}
    val blocks=remember(t,items){t.timeBlocks(items)}
    Box(Modifier.fillMaxSize().onGloballyPositioned{drag.columns[date]=it}.drawGrid(axis,grid,t.style.line,if(isToday)todayFill else Color.Transparent)
        // An accessible full-size overlay hides every lesson below it from TalkBack.
        .then(if(showNow)Modifier.semantics{contentDescription="当前时间 ${timeText(b.minute)}"} else Modifier)
        .pointerInput(drag,date,items,axis) {
            var anchor=0f
            detectDragGesturesAfterLongPress(onDragStart={
                anchor=it.y/density
                val minute=axis.minuteAt(anchor)
                val group=blocks.find{g->g.any{l->minute in l.course.start(t) until l.course.end(t)}}
                if(group!=null)drag.begin(group,it)
                else if(hints.none{h->minute in h.course.start(t) until h.course.end(t)})selection=axis.tapped(t,day,anchor)
            },onDragCancel={selection=null;drag.reset()},onDragEnd={
                selection?.let { b.open(EditCourse(it)) }
                selection=null
                drag.drop(b,axis)
            }) { change,_->
                change.consume()
                if(selection!=null)selection=axis.dragged(t,day,anchor,change.position.y/density)
                else drag.update(axis,change.position)
            }
        }
        .pointerInput(t,date,axis){
            detectTapGestures { spot ->
                b.open(EditCourse(axis.tapped(t,day,spot.y/density)))
            }
        }) {
        hints.forEach{ item->
            val c=item.course
            Column(Modifier.offset(y=axis.y(c.start(t)).dp).height(axis.span(c.start(t),c.end(t)).dp).fillMaxWidth().padding(2.dp)
                .clip(RoundedCornerShape(t.style.radius.dp)).background(colors.surfaceVariant.copy(alpha=.84f))
                .clickable{b.goWeek(t,item.sourceWeek)}.padding(2.dp),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.Center){
                Text("非本周",color=muted,fontSize=10.sp,lineHeight=12.sp,maxLines=1)
                Text(c.name,color=muted,fontSize=11.sp,lineHeight=14.sp,textAlign=TextAlign.Center,
                    maxLines=if(c.first==c.last)1 else 3,overflow=TextOverflow.Ellipsis)
            }
        }
        selection?.let {
            val start=it.start(t)
            Box(Modifier.offset(y=axis.y(start).dp).height(axis.span(start,it.end(t)).dp).fillMaxWidth().background(brand.copy(alpha=.33f))) }
        blocks.forEach { group ->
            val moving=drag.source==group
            val annotated=group.any{it.instanceNote.isNotEmpty()}
            val first=group.minOf { it.course.start(t) }
            val last=group.maxOf { it.course.end(t) }
            val c=group.first().course
            val style=t.style
            val height=axis.span(first,last).dp
            val active=group.any{it.ongoing(t,b.today,b.minute)}
            val paint=courseInk(c.color,style,active)
            val past=style.dimPast && isToday && group.all{it.course.end(t)<=b.minute}
            val shape=RoundedCornerShape(style.radius.dp)
            val short=height<76.dp
            val title=if(group.size>1)group.joinToString(" / "){it.course.name} else c.name
            val titleText=if(!short && title.length==4 && title.all{it in '一'..'鿿'})title.take(2)+"\n"+title.takeLast(2) else title
            val detail=listOfNotNull(c.room.takeIf{style.showRoom && it.isNotBlank()},c.teacher.takeIf{style.showTeacher && it.isNotBlank()}).joinToString(" ")
            val tag=when { group.size>1 -> "${group.size} 门"; group.first().moved -> "调课"; else -> "" }
            val font=style.font
            val scale=LocalDensity.current.fontScale
            val lines=((height.value-7f)/(scale*(font+4))).toInt().coerceAtLeast(1)
            val available=lines-if(tag.isNotEmpty() && lines>1)1 else 0
            val details=when{
                lines<=2 && title.length>=3 -> 0
                detail.isBlank() || group.size>1 || available<2 -> 0
                available>=5 -> 2
                else -> 1
            }
            Column(Modifier.offset(y=axis.y(first).dp).height(height).fillMaxWidth().padding(horizontal=2.4.dp,vertical=if(short)1.5.dp else 3.dp)
                .border(if(moving)2.dp else 0.dp,if(moving)brand else Color.Transparent,shape)
                .alpha(if(moving).34f else if(past).71f else 1f).clip(shape)
                .background(paint.fill.copy(alpha=if(active && style.paper.monochrome)1f else style.opacity/100f))
                .border(if(active)1.7.dp else .65.dp,if(active)brand else brand.copy(alpha=.105f),shape)
                .drawWithContent {
                    drawContent()
                    if(annotated)drawCircle(paint.text,2.8.dp.toPx(),Offset(size.width-8.dp.toPx(),8.dp.toPx()))
                    if(active && height>=94.dp && lines>=5 && title.length<=4 && tag.isBlank() && !style.showTeacher){
                        drawRoundRect(paint.text,Offset(size.width/2-8.dp.toPx(),7.dp.toPx()),
                            Size(16.dp.toPx(),3.dp.toPx()),CornerRadius(1.5.dp.toPx()))
                    }
                }
                .semantics{contentDescription=group.joinToString("，"){it.course.name+" "+it.course.timeRange(t)+" "+it.course.visibleRoom(t)+if(it.instanceNote.isNotBlank())" 有本次备注" else ""}}
                .clickable { b.details=group }.padding(horizontal=2.dp,vertical=2.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Text(titleText,fontWeight=FontWeight.Bold,fontSize=font.sp,lineHeight=(font+4).sp,textAlign=TextAlign.Center,color=paint.text,
                    maxLines=(available-details).coerceIn(1,4),overflow=TextOverflow.Ellipsis)
                if(details>0) {
                    if(!short)Spacer(Modifier.height(6.dp))
                    Text(detail,fontSize=(font-2).coerceAtLeast(10).sp,lineHeight=(font+1).sp,color=paint.text,textAlign=TextAlign.Center,
                        maxLines=details,overflow=TextOverflow.Ellipsis)
                }
                if(tag.isNotBlank() && lines>=2) {
                    if(!short)Spacer(Modifier.height(3.dp))
                    Text(tag,fontSize=10.sp,lineHeight=13.sp,maxLines=1,color=paint.fill,fontWeight=FontWeight.Bold,
                        modifier=Modifier.clip(RoundedCornerShape(4.dp)).background(paint.text).padding(horizontal=4.dp,vertical=1.dp))
                }
            }
        }
        drag.target?.takeIf{it.date==date}?.course?.let{target->
            val start=target.start(t)
            val shape=RoundedCornerShape(t.style.radius.dp)
            Box(Modifier.offset(y=axis.y(start).dp).height(axis.span(start,target.end(t)).dp).fillMaxWidth().padding(1.dp)
                .background(brand.copy(alpha=.2f),shape).border(2.dp,brand,shape))
        }
        if(showNow){
            val tint=if(t.style.paper.monochrome)brand else if(LocalDim.current)Color(0xFFFFB798) else Color(0xFFC14B35)
            val onCard=(items+hints).any{b.minute in it.course.start(t) until it.course.end(t)}
            Canvas(Modifier.fillMaxSize()){
                val y=axis.y(b.minute).dp.toPx()
                if(onCard){
                    drawCircle(tint,3.dp.toPx(),Offset(size.width-3.dp.toPx(),y))
                }else drawLine(tint,Offset(2.dp.toPx(),y),Offset(size.width,y),1.5.dp.toPx())
                drawCircle(tint,3.dp.toPx(),Offset(3.dp.toPx(),y))
            }
        }
    }
}

private fun Modifier.drawGrid(axis:TimeAxis,grid:Color,show:Boolean,fill:Color)=this.then(Modifier.drawBehind {
    drawRect(fill)
    if(show) {
        drawRect(grid,style=Stroke(width=.65.dp.toPx()))
        for(tick in axis.ticks){
            if(tick.number==0 && tick.end-tick.start>=30){
                drawRect(grid.copy(alpha=.045f),Offset(0f,axis.y(tick.start).dp.toPx()),
                    Size(size.width,axis.span(tick.start,tick.end).dp.toPx()))
            }
            if(tick.start>axis.start && (tick.number>0 || tick.end-tick.start>=30)){
                val y=axis.y(tick.start).dp.toPx()
                drawLine(grid,Offset(0f,y),Offset(size.width,y),.55.dp.toPx())
            }
        }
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
            Hint("第 ${b.week} 周共有 $count 次课。点周数切周，点击日期查看日程，长按课程拖动调课，松手后预览。长按空白可选择连续节次。")
            NumberGrid(t.weekCount,listOf(b.week)){ b.goWeek(t,it) }
            if(current in 1..t.weekCount)Button(onClick={ b.goWeek(t,current) },Modifier.fillMaxWidth()){Text("回到本周 · 第 $current 周")}
            if(t.style.fitsScreen)Toggle("显示全天作息",b.fullHours,"临时展开早晚空课，切周后恢复自适应"){b.fullHours=it;b.chooseWeek=false}
            Toggle("临时显示周六、周日",b.expanded,"切周后恢复课表设置"){b.expanded=it;b.chooseWeek=false}
            Menu(Mark.Calendar,"学期设置","开学日 ${t.startDate}  ·  共 ${t.weekCount} 周"){b.open(EditTerm(t))}
        }
    }
}
