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


import app.qingke.timetable.system.*
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable fun Daily(b:Board,book:Book,entries:List<Lesson>,t:Term){
    val date=b.date
    val week=date.weekBase(t.firstDay)
    val events=book.agenda.filter{it.on(date)}
    val courses=entries.filter{it.date==date}
    val large=androidx.compose.ui.platform.LocalDensity.current.fontScale>1.5f
    val focus=if(date==b.today && t.style.showCountdown)focusLesson(b,t,courses) else null
    val times=(events.map{if(it.allDay)-1 else it.start}+courses.map{it.course.start(t)}).distinct().sorted()
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().padding(horizontal=17.dp).heightIn(min=53.dp),
            verticalAlignment=Alignment.CenterVertically){
            Text("日程",Modifier.weight(1f),fontSize=23.sp,fontWeight=FontWeight.Bold)
            FilledTonalButton(onClick={b.date=b.today}){Text("今天")}
        }
        Column(Modifier.padding(horizontal=14.dp).clip(RoundedCornerShape(19.dp))
            .background(colors.surface.copy(alpha=.92f))
            .border(.7.dp,brand.copy(alpha=.09f),RoundedCornerShape(19.dp))){
            Row(Modifier.fillMaxWidth().padding(horizontal=2.dp),verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.width(30.dp)){Action(Mark.Left,"上周"){ b.date=date.minusWeeks(1) }}
                repeat(7){i->
                    val d=week.plusDays(i.toLong())
                    val selected=d==date
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(15.dp))
                        .clickable { b.date=d }.padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Text(if(large)weekdays[d.dayOfWeek.value-1] else dayName(d.dayOfWeek.value),
                            color=if(selected)brand else muted,fontSize=12.sp,maxLines=1)
                        Box(Modifier.size(if(large)36.dp else 29.dp)
                            .background(if(selected)brand else Color.Transparent,CircleShape),contentAlignment=Alignment.Center){
                            Text(d.dayOfMonth.toString(),fontSize=if(large)12.sp else 16.sp,fontWeight=FontWeight.Bold,
                                maxLines=1,color=if(selected)colors.onPrimary else colors.onSurface)
                        }
                        val active=entries.any{it.date==d}||book.agenda.any{it.on(d)}
                        Box(Modifier.padding(top=2.dp).size(4.dp).background(if(active)brand else Color.Transparent,CircleShape))
                    }
                }
                Box(Modifier.width(30.dp)){Action(Mark.Right,"下周"){b.date=date.plusWeeks(1)}}
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()){
            val listed=courses.filter{it!=focus}
            val minutes=listed.sumOf{it.course.end(t)-it.course.start(t)}
            val room=maxHeight.value-94f-(if(focus==null)0f else 72f)-events.size*86f-listed.size*10f
            val spacing=if(events.isEmpty())listed.zipWithNext{a,z->
                z.key to (z.course.start(t)-a.course.end(t)).coerceIn(0,90)
            }.toMap() else emptyMap()
            val rate=(room/(minutes+spacing.values.sum()).coerceAtLeast(1)).coerceAtLeast(0f)
            val dayScroll=key(date){rememberScrollState()}
            Column(Modifier.verticalScroll(dayScroll).padding(horizontal=16.dp,vertical=13.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Column{
                    focus?.let{FocusRow(b,t,it,courses)}
                    if(date==b.today && focus==null)EndOfDay(b,t,courses)
                    val waiting=courses.count{it.course.start(t)>b.minute}
                    val count=listOfNotNull("${courses.size} 次课",
                        if(date==b.today && waiting>0)"待上 $waiting 堂" else null,
                        if(events.isNotEmpty())"${events.size} 件事" else null).joinToString(" · ")
                    Box(Modifier.background(colors.surface.copy(alpha=if(t.style.photoVisible).9f else .48f),RoundedCornerShape(14.dp)).padding(horizontal=7.dp)){
                        DateField(count,date,agenda=true){b.date=it}
                    }
                }
                if(times.isEmpty())Panel{
                    Text("这一天还没有安排",fontWeight=FontWeight.Bold)
                    Hint("切换日期查看课程，或记录一件想做的事。")
                    Chip("添加日程",true){b.open(EditAgenda(Agenda(date=date.toString()),true))}
                }
                times.forEach { time->
                    listed.filter{it.course.start(t)==time}.forEach{row->
                        val c=row.course
                        val palette=courseInk(c.color,t.style)
                        val rest=(spacing[row.key]?:0)*rate
                        val cardHeight=if(t.style.fitsScreen)((c.end(t)-time)*rate).coerceIn(74f,210f) else 74f
                        Row(Modifier.fillMaxWidth().padding(top=if(t.style.fitsScreen)rest.coerceAtMost(96f).dp else 0.dp)
                            .heightIn(min=cardHeight.dp).clip(RoundedCornerShape(18.dp)).background(colors.surface.copy(alpha=.93f)).clickable { b.details=listOf(row) }.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(timeText(time),color=colors.onSurface,fontWeight=FontWeight.Bold)
                            Box(Modifier.padding(start=12.dp).size(4.dp,42.dp).background(palette.text,CircleShape))
                            Column(Modifier.weight(1f).padding(start=16.dp)){
                                Text(c.name+(if(row.ongoing(t,b.today,b.minute))" · "+(t.segment(c,b.minute)?.label?:"上课中") else "")+(if(row.moved)" · 调课" else "")+(if(row.instanceNote.isNotBlank())" · 备注" else ""),color=colors.onSurface,fontSize=17.sp,fontWeight=FontWeight.Bold)
                                Text("至 ${timeText(c.end(t))}  ${c.visibleRoom(t)}  ${c.teacher}",color=muted,fontSize=13.sp)
                            }
                            Glyph(Mark.Right,tint=palette.text,size=18)
                        }
                    }
                    events.filter{(if(it.allDay)-1 else it.start)==time}.forEach{a->
                        val done=date.toString() in a.done
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.surface.copy(alpha=.93f)).clickable{b.open(EditAgenda(a))}.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                            Checkbox(done,{b.commit(after={}){old->old.copy(agenda=old.agenda.map{if(it.id==a.id)it.checkDate(date) else it})}})
                            Column(Modifier.weight(1f)){
                                Text(a.title,fontWeight=FontWeight.Bold,color=if(done)muted else colors.onSurface,textDecoration=if(done)androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                                Hint((if(a.allDay)"全天" else "${timeText(a.start)}–${timeText(a.end)}")+"  "+a.repeat.title+"  "+a.place)
                                if(a.note.isNotBlank())Hint(a.note)
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable fun EventEditor(b:Board,page:EditAgenda){
    var a by remember{mutableStateOf(page.item)}
    var advance by remember{mutableStateOf(a.advance.coerceAtLeast(0).toString())}
    var delete by remember{mutableStateOf(false)}
    Form(if(page.fresh)"添加日程" else "编辑日程",b::back,{
        val lead=if(a.advance<0)-1 else advance.toIntOrNull()?:-2
        val result=a.copy(title=a.title.trim(),advance=lead)
        b.commit(if(lead>=0)"已保存，请在「我的」检查通知权限" else "日程已保存",{
            if(page.fresh||page.item.date!=a.date)b.date=a.date.asDate()
            b.back()
        }){old->old.copy(agenda=if(page.fresh)old.agenda+result else old.agenda.map{if(it.id==a.id)result else it})}
    }) {
        Panel {
            Field("日程名称",a.title){a=a.copy(title=it.take(120))}
            Field("地点",a.place){a=a.copy(place=it.take(180))}
            DateField("开始日期",a.date.asDate()){a=a.copy(date=it.toString())}
            Toggle("全天",a.allDay){a=a.copy(allDay=it)}
            if(!a.allDay)Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                TimeChip(a.start,"开始 ",Modifier.weight(1f)){a=a.copy(start=it)}
                TimeChip(a.end,"结束 ",Modifier.weight(1f)){a=a.copy(end=it)}
            }
            Options(Cycle.entries.map{it.title},a.repeat.ordinal){a=a.copy(repeat=Cycle.entries[it])}
            if(!page.fresh && page.item.repeat!=Cycle.ONCE)Hint("编辑或删除会影响整个重复系列，勾选完成只作用于当天。")
        }
        Panel{
            Toggle("日程提醒",a.advance>=0,if(a.allDay)"全天事项以 08:00 为基准" else ""){a=a.copy(advance=if(it)0 else -1)}
            if(a.advance>=0)Field("提前分钟（0–1440）",advance,number=true){advance=it.take(4)}
            Field("备注",a.note,multi=true){a=a.copy(note=it.take(4096))}
        }
        if(!page.fresh)TextButton(onClick={delete=true}){Text("删除日程",color=colors.error)}
    }
    if(delete)Confirm("删除日程？","将移除「${a.title}」及其全部重复日期。",dismiss={delete=false}){
        b.remove("已删除日程"){it.copy(agenda=it.agenda.filterNot{event->event.id==a.id})}
    }
}
@Composable fun Notifications(b:Board,book:Book){
    val ctx=LocalContext.current
    var granted by remember {mutableStateOf(ctx.notificationsOK())}
    var exact by remember{mutableStateOf(ctx.exactOK())}
    var widgets by remember{mutableStateOf(Widgets.all(ctx))}
    LifecycleResumeEffect(Unit){
        granted=ctx.notificationsOK();exact=ctx.exactOK();widgets=Widgets.all(ctx)
        onPauseOrDispose{}
    }
    val ask=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted=ctx.notificationsOK();ReminderReceiver.reload(ctx)}
    var p by remember { mutableStateOf(book.prefs) }
    var minutes by remember{mutableStateOf(p.advance.toString())}
    var day by remember {mutableStateOf(b.today)}
    Form("提醒与桌面组件",b::back,{
        val n=minutes.toIntOrNull()
        if(n==null||n !in 0..1440)b.say("请填写 0 到 1440 分钟")
        else b.commit("设置已保存"){it.copy(prefs=p.copy(advance=n))}
    }){
        Panel("系统权限"){
            if(!granted) {
                Hint("通知未开启，系统无法显示课程与日程提醒。",true)
                if(android.os.Build.VERSION.SDK_INT>=33)Chip("申请通知权限",true){ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)}
            }else Hint("已允许通知")
            Chip("系统通知设置"){
                runCatching{ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName))}.onFailure{b.say("请在系统设置中打开通知")}
            }
            if(!exact && android.os.Build.VERSION.SDK_INT>=31){
                Hint("未开启精确闹钟，系统可能延迟提醒。")
                Chip("允许精确闹钟"){runCatching{ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+ctx.packageName)))}.onFailure{b.say("请在系统特殊应用权限中开启")}}
            } else Hint("系统允许精确提醒。请保持应用后台可运行。")
        }
        ReminderDiagnostics(b,book,granted,exact)
        Panel("当前课表"){
            Toggle("课前提醒",p.remind,book.active().name){p=p.copy(remind=it)}
            Field("提前分钟（0–1440）",minutes,number=true){minutes=it.take(4)}
            if(p.remind){
                Toggle("下课提醒",p.endReminder,"按实际结束时间提醒，和课前提醒共用免打扰日期。"){p=p.copy(endReminder=it)}
                Toggle("锁屏倒计时",p.countdown,"课前通知显示距上课时间，开课后自动消失。锁屏内容受系统隐私设置控制。"){p=p.copy(countdown=it)}
                if(p.countdown && minutes.toIntOrNull()==0)Hint("提前时间为 0 时只发送普通提醒。",true)
            }
            DateField("免打扰日期",day){day=it}
            Chip("这一天不提醒课程"){p=p.copy(muteDates=(p.muteDates+day.toString()).distinct())}
            p.muteDates.sorted().forEach {d->TextButton(onClick={p=p.copy(muteDates=p.muteDates-d)}){Text("$d   ·   恢复提醒")}}
        }
        Panel("桌面组件"){
            Hint("长按桌面空白处，从小组件中添加「晴课」的下一节课、今日课程或周课表。在此为每个组件选择课表，选择后立即生效。")
            Hint("下一节课组件会在上下课时切换。未允许精确闹钟时显示目标时刻，刷新可能延迟。")
            if(android.appwidget.AppWidgetManager.getInstance(ctx).isRequestPinAppWidgetSupported){
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    for(option in listOf(WidgetKind.NEXT,WidgetKind.TODAY,WidgetKind.WEEK)){
                        Chip("添加${option.title}组件",option==WidgetKind.NEXT){
                            val manager=android.appwidget.AppWidgetManager.getInstance(ctx)
                            val provider=android.content.ComponentName(ctx,option.provider)
                            if(!runCatching{manager.requestPinAppWidget(provider,null,null)}.getOrDefault(false))b.say("请从桌面组件列表添加")
                        }
                    }
                }
            }
            widgets.forEach{(id,kind)->
                var bound by remember(id){mutableStateOf(Widgets.binding(ctx,id))}
                Text("${kind.title} #$id")
                var mode by remember(id){mutableIntStateOf(Widgets.theme(ctx,id))}
                Options(listOf("跟随系统","浅纸","深墨"),mode){mode=it;Widgets.setTheme(ctx,id,it)}
                if(bound!=""&&book.terms.none{it.id==bound})Hint("绑定课表已删除，请重选。",true)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    Chip("跟随当前",bound==""){Widgets.bind(ctx,id,"");bound=""}
                    book.terms.forEach{t->Chip(t.name,t.id==bound){Widgets.bind(ctx,id,t.id);bound=t.id}}
                }
            }
        }
    }
}
