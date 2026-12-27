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


import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.delay
import app.qingke.timetable.system.*

@Composable private fun Seconds(target:Long,size:TextUnit){
    val owner=LocalLifecycleOwner.current
    var now by remember(target){mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(owner,target){
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED){
            while(true){
                now=System.currentTimeMillis()
                if(now>=target)break
                delay(1000L-now%1000L)
            }
        }
    }
    Text(clockText(target,now),color=brand,fontSize=size,
        fontWeight=FontWeight.Bold,maxLines=1)
}

@Composable internal fun trackedKey():String? {
    val ctx=LocalContext.current
    val prefs=remember(ctx){ctx.getSharedPreferences("alarms",0)}
    var key by remember(prefs){mutableStateOf(prefs.getString("tracking",null))}
    DisposableEffect(prefs){
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,name->
            if(name=="tracking")key=prefs.getString("tracking",null)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        key=prefs.getString("tracking",null)
        onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    return key
}

@Composable internal fun focusLesson(b:Board,t:Term,items:List<Lesson>):Lesson?{
    val key=trackedKey()
    val state=remember(t,items,b.today,b.minute,key){t.moment(items,b.today,b.minute,key)}
    var finishing by remember(state.justEnded,b.today,b.minute){mutableStateOf(state.justEnded)}
    LaunchedEffect(finishing){if(finishing){delay(5000);finishing=false}}
    return state.item?.takeUnless{finishing}
}

@Composable internal fun EndOfDay(b:Board,t:Term,rows:List<Lesson>){
    if(!t.style.showCountdown || !t.moment(rows,b.today,b.minute,null).justEnded)return
    var visible by remember(b.today,b.minute){mutableStateOf(true)}
    LaunchedEffect(b.today,b.minute){delay(5000);visible=false}
    if(visible)Text("今日课程已结束",Modifier.fillMaxWidth().padding(vertical=10.dp),
        color=brand,textAlign=TextAlign.Center,fontWeight=FontWeight.Bold)
}

@Composable fun FocusRow(b:Board,t:Term,item:Lesson,rows:List<Lesson>){
    val ctx=LocalContext.current
    val clock=remember(t,item,b.today,b.minute,rows){ t.clockFor(item,b.today,b.minute,rows) }
    val c=item.course
    val sameDay=item.date==b.today
    val book=b.data.value?:return
    val key=trackedKey()
    val moment=remember(t,rows,b.today,b.minute,key,book.prefs.advance){
        t.moment(rows,b.today,b.minute,key,book.prefs.advance)
    }
    val active=moment.active
    val conflict=moment.conflict
    val pinned=moment.pinned
    val nextLabel=moment.place
    val live=t.style.showCountdown && sameDay && !moment.resting && !(clock.active && conflict)
    val room=c.visibleRoom(t)
    val heading=when{
        conflict -> if(clock.active)"选择后同步进度" else "点开查看课程"
        moment.segment?.resume!=null -> moment.segment.label
        moment.segment!=null -> (if(pinned)"追踪中 · " else "")+moment.segment.label
        pinned -> "追踪中"
        clock.active -> "上课中"
        nextLabel!=null -> c.name
        moment.phase==PhaseOfDay.BREAK -> "课间"
        moment.resting -> c.name
        sameDay -> "下一节"
        else -> clock.caption
    }
    val title=when{
        conflict->moment.conflictTitle
        nextLabel!=null->nextLabel
        moment.resting->listOf(timeText(c.start(t)),c.name,room).filter{it.isNotBlank()}.joinToString(" · ")
        else->listOf(c.name,room).filter{it.isNotBlank()}.joinToString(" · ")
    }
    val remaining=if(conflict)moment.conflictTitle else if(clock.remaining>0)"待上 ${clock.remaining} 堂" else "今日最后一堂"
    val shape=RoundedCornerShape(if(live)24.dp else 18.dp)
    val mutedDay=item.date.toString() in book.prefs.muteDates
    var choosing by remember(active){mutableStateOf(false)}
    fun track(l:Lesson){
        if(!ctx.notificationsOK()){b.open(Section.NOTIFY);return}
        if(!LessonNotice.pin(ctx,book,l))b.say("课程已变化，请检查时间和通知设置")
    }
    if(choosing)AlertDialog(onDismissRequest={choosing=false},title={Text("选择要追踪的课程")},
        text={androidx.compose.foundation.lazy.LazyColumn{
            items(active.size){i->
                val option=active[i]
                TextButton(onClick={choosing=false;track(option)},modifier=Modifier.fillMaxWidth()){
                    Text("${option.course.name}  ${option.course.visibleRoom(t)}\n${option.course.timeRange(t)}  ${option.course.teacher}",Modifier.weight(1f))
                }
            }
        }},confirmButton={TextButton(onClick={choosing=false}){Text("取消")}})
    BoxWithConstraints(Modifier.fillMaxWidth().clip(shape)
        .background(colors.surface.copy(alpha=.95f))
        .border(.7.dp,brand.copy(alpha=.14f),shape)
        .semantics{if(sameDay)stateDescription=remaining}
        .clickable{b.details=if(moment.choices.size>1)moment.choices else listOf(item)}
        .padding(start=12.dp,end=9.dp,top=7.dp,bottom=7.dp)){
        val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
        val compact=maxWidth<315.dp || scale>1.16f
        val canTrack=t.style.showCountdown && clock.active && !mutedDay
        val showRing=!conflict && !compact && moment.preview==null && (!canTrack || maxWidth>=358.dp)
        val stack=live && (scale>1.25f || maxWidth<278.dp || (canTrack && compact))
        val needHours=clock.at-System.currentTimeMillis()>3_599_000L
        @Composable fun countdown(){
            if(canTrack && !stack)Column(horizontalAlignment=Alignment.End){
                Text(clock.caption,fontSize=11.sp,lineHeight=14.sp,color=muted)
                Seconds(clock.at,if(needHours)16.sp else 19.sp)
            }else Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                Text(clock.caption,fontSize=12.sp,color=muted)
                Seconds(clock.at,if(compact || needHours)16.sp else 21.sp)
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(showRing)Box(contentAlignment=Alignment.Center){
                val elapsed=if(clock.active)(b.minute-c.start(t)).toFloat()/(c.end(t)-c.start(t)) else 0f
                CircularProgressIndicator(progress={elapsed.coerceIn(0f,1f)},modifier=Modifier.size(32.dp),
                    color=brand,strokeWidth=3.dp,trackColor=colors.outlineVariant)
                Glyph(if(sameDay)Mark.Clock else Mark.Calendar,tint=brand,size=16)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(title,fontSize=15.sp,lineHeight=20.sp,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
                val detail=when{
                    conflict -> heading
                    moment.resting -> "长课间 · ${c.timeRange(t)}"
                    else -> "$heading  ${c.timeRange(t)}"
                }
                BoxWithConstraints(Modifier.fillMaxWidth()){
                    val textStyle=LocalTextStyle.current.copy(fontSize=12.sp,lineHeight=16.sp)
                    val measure=rememberTextMeasurer()
                    fun fits(value:String)=measure.measure(value,style=textStyle,maxLines=1,softWrap=false).size.width<=constraints.maxWidth
                    val extended="$detail  ·  $remaining"
                    val label=when {
                        moment.segment?.resume!=null -> moment.segment.label
                        moment.preview!=null -> moment.preview
                        nextLabel!=null -> heading
                        conflict -> detail
                        sameDay && fits(extended) -> extended
                        live && !fits(detail) -> heading
                        else -> detail
                    }
                    Text(label,style=textStyle,color=if(moment.preview!=null)brand else muted,maxLines=if(moment.preview!=null)3 else 2,overflow=TextOverflow.Ellipsis)
                }
                if(stack)countdown()
            }
            if(live && !stack)countdown()
            if(canTrack){
                val action=if(pinned)"停止" else if(conflict)"选择" else "追踪"
                // Give each action a distinct accessibility node when switching rapidly.
                androidx.compose.runtime.key(action){
                    FilledTonalButton(onClick={
                        when{
                            pinned->LessonNotice.stop(ctx)
                            conflict->choosing=true
                            else->track(item)
                        }
                    },contentPadding=PaddingValues(horizontal=10.dp,vertical=5.dp),
                        modifier=Modifier.heightIn(min=48.dp).defaultMinSize(minWidth=48.dp)){
                        Text(action,fontSize=14.sp,maxLines=1)
                    }
                }
            }else if(!compact || !live)Glyph(Mark.Right,tint=muted,size=15)
        }
    }
}

@Composable fun LessonTracking(b:Board,t:Term,l:Lesson){
    val ctx=LocalContext.current
    val clock=t.clockFor(l,b.today,b.minute,listOf(l))
    val course=l.course
    val pinned=trackedKey()==l.trackingKey(t) && clock.active
    var allowed by remember{mutableStateOf(ctx.notificationsOK())}
    androidx.lifecycle.compose.LifecycleResumeEffect(l){
        allowed=ctx.notificationsOK()
        onPauseOrDispose{}
    }
    val book=b.data.value?:return
    val mutedDay=l.date.toString() in book.prefs.muteDates
    val start=course.start(t)
    val duration=if(clock.active)course.end(t)-start else book.prefs.advance.coerceAtLeast(1)
    val left=(if(clock.active)course.end(t) else start)-b.minute
    Column(Modifier.fillMaxWidth().background(colors.surfaceVariant,RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement=Arrangement.spacedBy(9.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(clock.caption,Modifier.weight(1f),fontWeight=FontWeight.Bold)
            Seconds(clock.at,20.sp)
        }
        LinearProgressIndicator(progress={(1f-left.toFloat()/duration).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
        if(clock.active)t.segment(course,b.minute)?.let{Hint(it.label+"  ·  "+timeText(course.end(t))+" 下课")}
        if(!clock.active)Hint("课前 $duration 分钟显示准备进度。开课后可追踪本次课程。")
        else if(mutedDay)Hint("今天已设为免打扰，仅在应用内显示进度。")
        else if(!allowed){
            Hint("通知未开启，仍可在晴课中查看倒计时。")
            Chip("提醒设置"){b.open(Section.NOTIFY)}
        }else{
            if(pinned){
                val moment=remember(t,l,b.minute){t.moment(t.lessons(),b.today,b.minute,l.trackingKey(t))}
                moment.preview?.let{Text(it,fontWeight=FontWeight.Medium)}
                TrackingStatus()
            }else Hint("仅追踪本次课程，下课自动结束。可在系统通知中查看倒计时。")
            Chip(if(pinned)"停止追踪" else "追踪本次课程",true){
                if(pinned)LessonNotice.stop(ctx)
                else{
                    if(!LessonNotice.pin(ctx,book,l))b.say("未开启追踪，请检查课程时间和通知权限")
                }
            }
        }
    }
}

@Composable fun ReminderDiagnostics(b:Board,book:Book,granted:Boolean,exact:Boolean){
    val ctx=LocalContext.current
    var show by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    Panel("提醒诊断"){
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Chip(if(show)"收起诊断" else "查看诊断",show){show=!show}
            Chip("发送测试通知"){
                status=if(LessonNotice.test(ctx))"已请求发送 60 秒测试通知，请查看通知栏。"
                    else "未能发送，请开启系统通知及「课前与日程提醒」通知类别。"
            }
        }
        if(status.isNotBlank())Hint(status)
        if(show){
            val pm=ctx.getSystemService(android.os.PowerManager::class.java)
            val am=ctx.getSystemService(android.app.ActivityManager::class.java)
            val restricted=android.os.Build.VERSION.SDK_INT>=28 && am.isBackgroundRestricted
            val storage=ctx.getSharedPreferences("alarms",0)
            var due by remember{mutableLongStateOf(storage.getLong("due",0))}
            DisposableEffect(storage){
                val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,_->due=storage.getLong("due",0)}
                storage.registerOnSharedPreferenceChangeListener(listener)
                onDispose{storage.unregisterOnSharedPreferenceChangeListener(listener)}
            }
            val fmt=java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm")
            val next=remember(book,b.minute,b.today){book.alerts(java.time.LocalDateTime.now()).firstOrNull()}
            Hint("通知及类别 · "+(if(granted)"可用" else "关闭")+"    闹钟 · "+(if(exact)"精确" else "可能延迟"))
            Hint("省电模式 · "+(if(pm.isPowerSaveMode)"开启" else "关闭")+"    后台限制 · "+(if(restricted)"受限" else "未检测到"))
            Hint(if(next==null)"已保存设置中暂无待提醒事项" else "下次计划  ${next.at.format(fmt)}  ${next.title}")
            Hint(if(due==0L)"尚未安排闹钟" else "最近排定  "+java.time.Instant.ofEpochMilli(due)
                .atZone(java.time.ZoneId.systemDefault()).format(fmt))
            Hint("诊断基于已保存设置。强行停止、关闭精确闹钟或厂商省电限制可能中断提醒，返回晴课可重新安排。")
            TrackingDiagnostics(granted)
            Chip("重新安排提醒"){ReminderReceiver.reload(ctx);status="已请求按保存的设置重新安排"}
        }
    }
}
