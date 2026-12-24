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

@Composable fun FocusRow(b:Board,t:Term,item:Lesson,rows:List<Lesson>){
    val clock=remember(t,item,b.today,b.minute,rows){ t.clockFor(item,b.today,b.minute,rows) }
    val c=item.course
    val sameDay=item.date==b.today
    val live=t.style.showCountdown && sameDay
    val room=c.room.takeIf{t.style.showRoom && it.isNotBlank()}
    val heading=when{
        clock.active -> "上课中"
        sameDay -> "下一节"
        else -> clock.caption
    }
    val title=listOfNotNull(c.name,room).joinToString(" · ")
    val remaining=if(clock.remaining>0)"待上 ${clock.remaining} 堂" else "今日最后一堂"
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(if(live)28.dp else 18.dp))
        .background(colors.surface.copy(alpha=.95f))
        .border(.7.dp,brand.copy(alpha=.13f),RoundedCornerShape(if(live)28.dp else 18.dp))
        .semantics{if(sameDay)stateDescription=remaining}
        .clickable{b.details=listOf(item)}.padding(horizontal=13.dp,vertical=9.dp)){
        val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
        val compact=maxWidth<310.dp || scale>1.18f
        val stack=scale>1.38f || (live && maxWidth<270.dp && scale>1.12f)
        val needHours=clock.at-System.currentTimeMillis()>3_599_000L
        @Composable fun target(){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                Text(clock.caption,fontSize=12.sp,color=muted)
                Seconds(clock.at,if(compact || needHours)16.sp else 21.sp)
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(if(compact)7.dp else 10.dp)){
            if(!stack && !(compact && needHours && live))Box(contentAlignment=Alignment.Center){
                val elapsed=if(clock.active)(b.minute-c.start(t)).toFloat()/(c.end(t)-c.start(t)) else 0f
                CircularProgressIndicator(progress={elapsed.coerceIn(0f,1f)},modifier=Modifier.size(if(compact)30.dp else 34.dp),
                    color=brand,strokeWidth=3.dp,trackColor=colors.outlineVariant)
                Glyph(if(sameDay)Mark.Clock else Mark.Calendar,tint=brand,size=17)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(title,fontSize=15.sp,lineHeight=20.sp,fontWeight=FontWeight.Bold,maxLines=if(stack)1 else 2,
                    overflow=TextOverflow.Ellipsis)
                val detail="$heading  ${c.timeRange(t)}"
                BoxWithConstraints(Modifier.fillMaxWidth()){
                    val textStyle=LocalTextStyle.current.copy(fontSize=12.sp,lineHeight=16.sp)
                    val measure=rememberTextMeasurer()
                    fun fits(value:String)=measure.measure(value,style=textStyle,maxLines=1,softWrap=false).size.width<=constraints.maxWidth
                    val extended="$detail  ·  $remaining"
                    val label=when {
                        sameDay && fits(extended) -> extended
                        live && !fits(detail) -> c.timeRange(t)
                        else -> detail
                    }
                    Text(label,style=textStyle,color=muted,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
                if(stack && live)target()
            }
            if(live && !stack)target()
            if(!compact || !live)Glyph(Mark.Right,tint=muted,size=15)
        }
    }
}

@Composable fun LessonTracking(b:Board,t:Term,l:Lesson){
    val ctx=LocalContext.current
    val clock=t.clockFor(l,b.today,b.minute,listOf(l))
    val course=l.course
    var pinned by remember(l){mutableStateOf(LessonNotice.pinned(ctx,t,l))}
    var allowed by remember{mutableStateOf(ctx.notificationsOK())}
    DisposableEffect(ctx,t,l){
        val storage=ctx.getSharedPreferences("alarms",0)
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,key->
            if(key=="tracking")pinned=LessonNotice.pinned(ctx,t,l)
        }
        storage.registerOnSharedPreferenceChangeListener(listener)
        onDispose{storage.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(l){
        pinned=LessonNotice.pinned(ctx,t,l)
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
        if(!clock.active)Hint("课前 $duration 分钟显示准备进度。开课后可追踪本次课程。")
        else if(mutedDay)Hint("今天已设为免打扰，仅在应用内显示进度。")
        else if(!allowed){
            Hint("通知未开启，仍可在晴课中查看倒计时。")
            Chip("提醒设置"){b.open(Section.NOTIFY)}
        }else{
            Hint(if(LessonNotice.supportsChip(ctx))"仅追踪本次上课进度。实时通知样式由系统决定。"
                else "用系统通知显示本节课的剩余时间，下课后自动结束。")
            Chip(if(pinned)"停止追踪" else "追踪本次课程",true){
                if(pinned){LessonNotice.stop(ctx);pinned=false}
                else{
                    pinned=LessonNotice.pin(ctx,book,l)
                    if(!pinned)b.say("未开启追踪，请检查课程时间和通知权限")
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
            Hint(if(LessonNotice.supportsChip(ctx))"系统允许申请实时通知，实际展示由系统决定。" else "使用普通系统通知与应用内胶囊。")
            Chip("重新安排提醒"){ReminderReceiver.reload(ctx);status="已请求按保存的设置重新安排"}
        }
    }
}
