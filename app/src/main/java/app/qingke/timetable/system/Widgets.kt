package app.qingke.timetable.system

import android.app.*
import androidx.core.content.edit
import android.appwidget.*
import android.content.*
import android.os.Bundle
import android.graphics.*
import android.widget.RemoteViews
import app.qingke.timetable.R
import app.qingke.timetable.core.*
import app.qingke.timetable.ui.paintFor
import androidx.compose.ui.graphics.toArgb
import java.time.LocalDate
import kotlinx.coroutines.*

class TodayWidget:Widgets()
class WeekWidget:Widgets()
open class Widgets:AppWidgetProvider(){
    override fun onUpdate(c:Context,m:AppWidgetManager,ids:IntArray){refresh(c)}
    override fun onAppWidgetOptionsChanged(c:Context,m:AppWidgetManager,id:Int,opts:Bundle){refresh(c)}
    private fun refresh(c:Context){
        val pending=goAsync()
        CoroutineScope(Dispatchers.IO).launch { try{ReminderReceiver.refresh(c)}finally{pending.finish()} }
    }
    override fun onDeleted(c:Context,ids:IntArray){
        ReminderReceiver.reload(c)
        c.getSharedPreferences("widgets",0).edit{ ids.forEach{remove(it.toString());remove("theme:$it")} }
    }
    companion object {
        fun all(c:Context):List<Pair<Int,WidgetKind>> {
            val m=AppWidgetManager.getInstance(c)
            return WidgetKind.entries.flatMap { kind->
                m.getAppWidgetIds(ComponentName(c,kind.provider)).map{ it to kind }
            }
        }
        fun bind(c:Context,id:Int,term:String){
            c.getSharedPreferences("widgets",0).edit{putString(id.toString(),term)}
            ReminderReceiver.reload(c)
        }
        fun theme(c:Context,id:Int)=c.getSharedPreferences("widgets",0).getInt("theme:$id",0).coerceIn(0,2)
        fun setTheme(c:Context,id:Int,theme:Int){
            c.getSharedPreferences("widgets",0).edit{putInt("theme:$id",theme.coerceIn(0,2))}
            ReminderReceiver.reload(c)
        }
        fun binding(c:Context,id:Int)=c.getSharedPreferences("widgets",0).getString(id.toString(),"").orEmpty()
        @Synchronized fun drawAll(c:Context,book:Book) {
            val manager=AppWidgetManager.getInstance(c)
            val widgets=all(c)
            var at=LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val now=System.currentTimeMillis()
            for((id,kind) in widgets) {
                val weekly=kind==WidgetKind.WEEK
                val selected=binding(c,id)
                val term=if(selected.isBlank())book.active() else book.terms.find{it.id==selected}
                val options=manager.getAppWidgetOptions(id)
                if(kind==WidgetKind.NEXT){
                    val locked=options.getInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY)==AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD
                    val (next,target)=NextWidget.renderClock(c,id,term,locked,now,c.exactOK(),
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,120),book.prefs.advance,
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,260))
                    if(target!=null)at=minOf(at,target)
                    manager.updateAppWidget(id,next)
                    continue
                }
                if(term!=null){
                    val zone=java.time.ZoneId.systemDefault()
                    val local=java.time.Instant.ofEpochMilli(now).atZone(zone)
                    term.todayRedraw(local.toLocalDate(),local.hour*60+local.minute)?.let{minute->
                        at=minOf(at,local.toLocalDate().atStartOfDay().plusMinutes(minute.toLong()).atZone(zone).toInstant().toEpochMilli())
                    }
                }
                val w=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,300).coerceIn(130,650)
                val h=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,190).coerceIn(80,610)
                val views=RemoteViews(c.packageName,R.layout.widget)
                val mode=theme(c,id)
                val scale=if(w*h>160000)1 else 2
                val local=java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now),java.time.ZoneId.systemDefault())
                val tracked=if(weekly)null else c.getSharedPreferences("alarms",0).getString("tracking",null)
                val bitmap=render(term,weekly,w,h,mode==2,scale,local,tracked)
                val night=if(mode==0)render(term,weekly,w,h,true,scale,local,tracked) else bitmap
                val launch=openApp(c,id,if(term==null)2 else if(weekly)1 else 0,term?.id.orEmpty(),
                    focusNow=!weekly && term!=null && term.id==book.active().id)
                for(view in listOf(R.id.schedule,R.id.schedule_night)){
                    views.setImageViewBitmap(view,if(view==R.id.schedule)bitmap else night)
                    views.setContentDescription(view,term?.name ?: "重新绑定课表")
                    views.setOnClickPendingIntent(view,launch)
                }
                manager.updateAppWidget(id,views)
            }
            val am=c.getSystemService(AlarmManager::class.java)
            val midnight=PendingIntent.getBroadcast(c,13,Intent(c,ReminderReceiver::class.java).setAction("qingke.rollover"),PendingIntent.FLAG_IMMUTABLE)
            am.cancel(midnight)
            if(widgets.isNotEmpty()){
                // Do not wake a sleeping device just to redraw the launcher.
                if(c.exactOK()) {
                    try {
                        am.setExact(AlarmManager.RTC,at,midnight)
                        return
                    } catch (_:SecurityException) {
                        // The user can revoke special access between the check and scheduling.
                    }
                }
                am.setWindow(AlarmManager.RTC,at,10*60*1000L,midnight)
            }
        }
        fun render(t:Term?,week:Boolean,width:Int,height:Int,dark:Boolean=false,scale:Int=2,
                   local:java.time.LocalDateTime=java.time.LocalDateTime.now(),tracked:String?=null):Bitmap {
            val bmp=Bitmap.createBitmap(width*scale,height*scale,Bitmap.Config.ARGB_8888)
            val c=Canvas(bmp)
            c.scale(scale.toFloat(),scale.toFloat())
            val foreground=if(dark)Color.rgb(244,242,235) else Color.rgb(26,26,24)
            val muted=if(dark)Color.rgb(194,193,186) else Color.rgb(85,85,78)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            val today=local.toLocalDate()
            val minute=local.hour*60+local.minute
            val accent=if(dark)Color.rgb(155,211,197) else Color.rgb(35,100,85)
            val activeBg=if(dark)Color.rgb(48,67,59) else Color.rgb(222,237,228)
            val faint=if(dark)Color.rgb(62,64,60) else Color.rgb(229,227,220)
            fun label(s:String,x:Float,y:Float,size:Float,limit:Float,color:Int=foreground,bold:Boolean=false){
                paint.color=color;paint.textSize=size;paint.isFakeBoldText=bold
                if(limit<=0)return
                val text=android.text.TextUtils.ellipsize(s,android.text.TextPaint(paint),limit,android.text.TextUtils.TruncateAt.END)
                c.drawText(text.toString(),x,y,paint)
            }
            paint.color=if(dark)Color.rgb(32,33,32) else Color.rgb(249,248,244)
            c.drawRoundRect(0f,0f,width.toFloat(),height.toFloat(),22f,22f,paint)
            paint.style=Paint.Style.STROKE
            paint.strokeWidth=.85f
            paint.color=faint
            c.drawRoundRect(.5f,.5f,width-.5f,height-.5f,22f,22f,paint)
            paint.style=Paint.Style.FILL
            if(t==null){label("课表已删除，请重新绑定",10f,30f,14f,width-20f);return bmp}
            val w=t.week(today)
            val rows=t.lessons().filter{if(week)t.week(it.date)==w else it.date==today}
            val focus=if(week)null else t.moment(rows,today,minute,tracked)
            val selected=focus?.takeIf{it.pinned}?.item
            val simultaneous=focus?.active?.size?:0
            val desc=if(week && w in 1..t.weekCount)"第 $w 周" else today.pretty()
            fun heading(extra:Int=0){
                val badge=when{
                    simultaneous>1 && selected!=null -> "另有 ${simultaneous-1} 门"
                    simultaneous>1 -> "撞课"
                    extra>0 -> "另 $extra 堂"
                    else -> "${rows.size} 堂"
                }
                paint.textSize=11f
                paint.isFakeBoldText=true
                val bw=paint.measureText(badge)+16f
                val title=when {
                    width>245 -> "$desc   ·   ${t.name}"
                    width<190 && !week -> "${today.monthValue}/${today.dayOfMonth}  ${dayName(today.dayOfWeek.value)}"
                    else -> desc
                }
                label(title,14f,22f,13.5f,width-bw-30,foreground,true)
                paint.color=activeBg
                c.drawRoundRect(width-bw-11f,7f,width-11f,27f,10f,10f,paint)
                label(badge,width-bw-3f,21f,11f,bw-14f,accent,true)
            }
            if(rows.isEmpty()){
                heading()
                label(if(week)"本周没有课" else "今天没有课",12f,56f,14f,width-20f)
            }
            else {
                val days=t.visibleDays(w,rows).plus(rows.map{it.date.dayOfWeek.value}).distinct().sortedBy{(it-t.firstDay+7)%7}
                val left=if(width>=280)32f else 15f
                val dx=(width-left-6)/days.size
                val axis by lazy { TimeAxis.week(t,rows,(height-55f)*2f,1f) }
                fun y(minute:Int)=48f+axis.y(minute)*(height-55f)/axis.height
                val blocks by lazy { rows.groupBy{it.date.dayOfWeek.value}.mapValues{t.timeBlocks(it.value)} }
                val compact=!week || dx<23 || blocks.values.flatten().any{group->
                    y(group.maxOf{it.course.end(t)})-y(group.first().course.start(t))<13
                }
                if(compact) {
                    val limit=((height-37)/(if(week)31 else 37)).coerceAtLeast(1)
                    val index=rows.indexOfFirst{it.date>today || it.date==today && it.course.end(t)>minute}
                    val first=if(rows.size<=limit)0 else if(index<0)rows.size-limit else minOf(index,rows.size-limit)
                    if(limit==1 && simultaneous>1 && selected==null){
                        heading()
                        label("同时上课 $simultaneous 门",13f,60f,14f,width-26f,accent,true)
                        if(width>=200)label("点击选择",width-66f,60f,11f,56f,muted)
                        return bmp
                    }
                    val window=rows.drop(first).take(limit)
                    val shown=if(selected!=null && simultaneous>1 && window.firstOrNull()!=selected){
                        listOf(selected)+window.filterNot{it==selected}.take(limit-1)
                    }else window
                    heading(rows.size-shown.size)
                    val step=((height-39f)/shown.size).coerceIn(26f,61f)
                    shown.forEachIndexed { i,row->
                        val r=row.course
                        val current=row.ongoing(t,today,minute) && (selected==null || row==selected)
                        val past=row.date<today || row.date==today && r.end(t)<=minute
                        val top=33f+i*step
                        val cy=top+step*.5f
                        val twoLines=step>=43f
                        val time=if(week)weekdays[row.date.dayOfWeek.value-1]+" "+timeText(r.start(t)) else timeText(r.start(t))
                        val left=if(week)75f else 61f
                        if(current){
                            paint.color=activeBg
                            c.drawRoundRect(7f,top,width-7f,top+step-2,11f,11f,paint)
                        }else if(i>0 && !shown[i-1].ongoing(t,today,minute)){
                            paint.color=faint;paint.strokeWidth=.7f
                            c.drawLine(15f,top-1,width-15f,top-1,paint)
                        }
                        val recess=if(current)t.segment(r,minute)?.takeIf{it.resume!=null} else null
                        val ink=if(current)accent else if(past)muted else foreground
                        val base=cy+if(twoLines)-3f else 4f
                        label(time,14f,base,11.5f,left-21f,ink,true)
                        if(twoLines)label(timeText(r.end(t)),14f,cy+12f,10.5f,left-20f,muted)
                        paint.color=if(current)accent else faint
                        c.drawRoundRect(left-6f,cy-10,left-3.5f,cy+9,2f,2f,paint)
                        val room=r.visibleRoom(t)
                        val right=when{
                            width<203->""
                            recess!=null && !twoLines -> timeText(recess.resume!!)+" 继续"
                            twoLines && current -> if(recess!=null)"课间" else if(row==selected)"追踪中" else "上课中"
                            twoLines -> ""
                            else -> room
                        }
                        paint.textSize=11f;paint.isFakeBoldText=true
                        val reserved=if(right.isEmpty())0f else minOf(width*.32f,paint.measureText(right)+10f)
                        label(r.name,left+3f,base,if(width>214)14f else 12.5f,width-left-18f-reserved,ink,true)
                        if(twoLines){
                            val subtitle=when{
                                width<210 && recess!=null -> timeText(recess.resume!!)+" 继续"
                                width<210 -> room.ifBlank{if(r.customStart>=0)"自定义" else r.periodText()}
                                recess!=null -> listOf(timeText(recess.resume!!)+" 继续",room).filter{it.isNotBlank()}.joinToString(" · ")
                                else -> room.ifBlank{if(r.customStart>=0)"自定义时段" else r.periodText()}
                            }
                            label(subtitle,left+3f,cy+12f,11f,width-left-19f,muted)
                        }
                        if(reserved>0)label(right,width-6f-reserved,cy+4f,11f,reserved-7f,ink,true)
                    }
                    return bmp
                }
                heading()
                for(tick in axis.ticks){
                    val top=y(tick.start)
                    val dy=y(tick.end)-top
                    if(tick.number>0 && dy>=10)label(tick.number.toString(),if(left>16)12f else 3f,top+dy/2+if(dy>=24 && left>16)-1f else 3f,9f,12f,muted,true)
                    if(dy>=24 && left>16)label(timeText(tick.start),4f,top+dy/2+10,8f,27f,muted)
                    paint.color=if(dark)Color.rgb(70,71,68) else Color.rgb(225,224,219)
                    paint.strokeWidth=.55f
                    c.drawLine(left,top,width-6f,top,paint)
                }
                days.forEachIndexed { i,d ->
                    val x=left+i*dx
                    val active=d==today.dayOfWeek.value
                    if(active){
                        paint.color=activeBg
                        c.drawRoundRect(x,29f,x+dx-2,46f,7f,7f,paint)
                    }
                    label(if(dx>23)dayName(d) else weekdays[d-1],x+(dx-(if(dx>23)20 else 10))/2,41.5f,10f,dx-1,if(active)accent else muted,bold=active)
                    for(block in blocks[d].orEmpty()){
                        val group=block.map{it.course}
                        val r=group.first()
                        val top=y(r.start(t))
                        val bottom=y(group.maxOf{it.end(t)})-1.5f
                        val available=bottom-top
                        val ink=paintFor(r.color,t.style.palette,dark,t.style.paper.monochrome)
                        val nowBlock=active && block.any{it.ongoing(t,today,minute)}
                        paint.color=if(nowBlock)activeBg else ink.fill.toArgb()
                        c.drawRoundRect(x,top,x+dx-2,bottom,6f,6f,paint)
                        if(nowBlock){
                            paint.style=Paint.Style.STROKE;paint.strokeWidth=1.1f;paint.color=accent
                            c.drawRoundRect(x+.55f,top+.55f,x+dx-2.55f,bottom-.55f,6f,6f,paint)
                            paint.style=Paint.Style.FILL
                        }
                        if(available<7f)continue
                        val font=minOf(11.5f,available-1,((dx-6)/4).coerceAtLeast(9.5f))
                        val step=font+2f
                        val lineCount=((available+1)/step).toInt().coerceIn(1,5)
                        val lines=mutableListOf<Pair<String,Boolean>>()
                        if(group.size>1){
                            lines+="${group.size} 门" to true
                            group.take(lineCount-1).forEach{lines+=it.name to false}
                        }else{
                            paint.isFakeBoldText=true;paint.textSize=font
                            var text=r.name
                            while(lines.size<lineCount && text.isNotEmpty()){
                                val n=paint.breakText(text,true,dx-5f,null).coerceAtLeast(1)
                                if(lines.size==lineCount-1 || n>=text.length){lines+=text to true;break}
                                lines+=text.take(n) to true
                                text=text.drop(n)
                            }
                            if(lines.size<lineCount && t.style.showRoom && r.room.isNotBlank())lines+=r.room to false
                        }
                        c.save()
                        c.clipRect(x,top,x+dx-2,bottom)
                        lines.forEachIndexed{index,(text,bold)->
                            val size=if(bold)font else font*.86f
                            paint.textSize=size; paint.isFakeBoldText=bold
                            val widthText=paint.measureText(text).coerceAtMost(dx-5)
                            label(text,x+(dx-2-widthText)/2,(top+bottom)/2+(index-(lines.size-1)/2f)*step+size*.36f,size,dx-4,if(nowBlock)accent else ink.text.toArgb(),bold)
                        }
                        c.restore()
                    }
                }
            }
            return bmp
        }
    }
}
