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
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,120),book.prefs.advance)
                    if(target!=null)at=minOf(at,target)
                    manager.updateAppWidget(id,next)
                    continue
                }
                val w=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,300).coerceIn(130,650)
                val h=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,190).coerceIn(80,610)
                val views=RemoteViews(c.packageName,R.layout.widget)
                val mode=theme(c,id)
                val scale=if(w*h>160000)1 else 2
                val bitmap=render(term,weekly,w,h,mode==2,scale)
                val night=if(mode==0)render(term,weekly,w,h,true,scale) else bitmap
                val launch=openApp(c,id,if(term==null)2 else if(weekly)1 else 0,term?.id.orEmpty())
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
        fun render(t:Term?,week:Boolean,width:Int,height:Int,dark:Boolean=false,scale:Int=2):Bitmap {
            val bmp=Bitmap.createBitmap(width*scale,height*scale,Bitmap.Config.ARGB_8888)
            val c=Canvas(bmp)
            c.scale(scale.toFloat(),scale.toFloat())
            val foreground=if(dark)Color.rgb(244,242,235) else Color.rgb(26,26,24)
            val muted=if(dark)Color.rgb(194,193,186) else Color.rgb(85,85,78)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            val today=LocalDate.now()
            fun label(s:String,x:Float,y:Float,size:Float,limit:Float,color:Int=foreground,bold:Boolean=false){
                paint.color=color;paint.textSize=size;paint.isFakeBoldText=bold
                val n=paint.breakText(s,true,limit.coerceAtLeast(1f),null)
                c.drawText(if(n<s.length)s.take((n-1).coerceAtLeast(0))+"…" else s,x,y,paint)
            }
            paint.color=if(dark)Color.rgb(32,33,31) else Color.rgb(248,247,243)
            c.drawRoundRect(0f,0f,width.toFloat(),height.toFloat(),18f,18f,paint)
            if(t==null){label("课表已删除，请重新绑定",10f,30f,14f,width-20f);return bmp}
            val w=t.week(today)
            val rows=t.lessons().filter{if(week)t.week(it.date)==w else it.date==today}
            val desc=if(week && w in 1..t.weekCount)"第 $w 周" else today.pretty()
            fun heading(extra:Int=0){
                val title=if(extra==0)"$desc  ·  ${t.name}" else desc
                label(title,12f,24f,14f,width-if(extra==0)22f else 72f,bold=true)
                if(extra>0)label("+$extra 课",width-53f,23f,11f,50f,muted,true)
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
                    val limit=((height-32)/29).coerceAtLeast(1)
                    val minute=java.time.LocalTime.now().toSecondOfDay()/60
                    val index=rows.indexOfFirst{it.date>today || it.date==today && it.course.end(t)>minute}
                    val first=if(rows.size<=limit)0 else if(index<0)rows.size-limit else minOf(index,rows.size-limit)
                    val shown=rows.drop(first).take(limit)
                    heading(rows.size-shown.size)
                    shown.forEachIndexed { i,row->
                        val baseline=53f+i*29
                        val r=row.course
                        val start=if(week)65f else 54f
                        val time=if(week)weekdays[row.date.dayOfWeek.value-1]+" "+timeText(r.start(t)) else timeText(r.start(t))
                        label(time,9f,baseline,11f,start-10,muted,true)
                        label(if(width<200 || !t.style.showRoom)r.name else "${r.name}  ${r.room}",start,baseline,13f,width-start-7f,
                            paintFor(r.color,t.style.palette,dark,t.style.paper.monochrome).text.toArgb(),true)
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
                        paint.color=if(dark)Color.rgb(82,82,78) else Color.rgb(224,222,214)
                        c.drawRoundRect(x,29f,x+dx-2,46f,7f,7f,paint)
                    }
                    label(if(dx>23)dayName(d) else weekdays[d-1],x+(dx-(if(dx>23)20 else 10))/2,41.5f,10f,dx-1,bold=active)
                    for(block in blocks[d].orEmpty()){
                        val group=block.map{it.course}
                        val r=group.first()
                        val top=y(r.start(t))
                        val bottom=y(group.maxOf{it.end(t)})-1.5f
                        val available=bottom-top
                        val ink=paintFor(r.color,t.style.palette,dark,t.style.paper.monochrome)
                        paint.color=ink.fill.toArgb()
                        c.drawRoundRect(x,top,x+dx-2,bottom,5f,5f,paint)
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
                            label(text,x+(dx-2-widthText)/2,(top+bottom)/2+(index-(lines.size-1)/2f)*step+size*.36f,size,dx-4,ink.text.toArgb(),bold)
                        }
                        c.restore()
                    }
                }
            }
            return bmp
        }
    }
}
