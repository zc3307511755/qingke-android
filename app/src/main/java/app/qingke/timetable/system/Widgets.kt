package app.qingke.timetable.system

import android.app.*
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
        ids.forEach{c.getSharedPreferences("widgets",0).edit().remove(it.toString()).apply()}
    }
    companion object {
        fun all(c:Context):List<Pair<Int,WidgetKind>> {
            val m=AppWidgetManager.getInstance(c)
            return WidgetKind.entries.flatMap { kind->
                m.getAppWidgetIds(ComponentName(c,kind.provider)).map{ it to kind }
            }
        }
        fun bind(c:Context,id:Int,term:String){
            c.getSharedPreferences("widgets",0).edit().putString(id.toString(),term).apply()
            ReminderReceiver.reload(c)
        }
        fun binding(c:Context,id:Int)=c.getSharedPreferences("widgets",0).getString(id.toString(),"").orEmpty()
        fun drawAll(c:Context,book:Book) {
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
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,120))
                    if(target!=null)at=minOf(at,target)
                    manager.updateAppWidget(id,next)
                    continue
                }
                val w=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,300).coerceIn(130,650)
                val h=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,190).coerceIn(80,610)
                val views=RemoteViews(c.packageName,R.layout.widget)
                val bitmap=render(term,weekly,w,h)
                views.setImageViewBitmap(R.id.schedule,bitmap)
                views.setContentDescription(R.id.schedule,term?.name ?: "重新绑定课表")
                views.setOnClickPendingIntent(R.id.schedule,openApp(c,id,if(term==null)2 else if(weekly)1 else 0,term?.id.orEmpty()))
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
        fun render(t:Term?,week:Boolean,width:Int,height:Int):Bitmap {
            val bmp=Bitmap.createBitmap(width*2,height*2,Bitmap.Config.ARGB_8888)
            val c=Canvas(bmp)
            c.scale(2f,2f)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            val today=LocalDate.now()
            fun label(s:String,x:Float,y:Float,size:Float,limit:Float,color:Int=0xff1a1a18.toInt(),bold:Boolean=false){
                paint.color=color;paint.textSize=size;paint.isFakeBoldText=bold
                val n=paint.breakText(s,true,limit.coerceAtLeast(1f),null)
                c.drawText(if(n<s.length)s.take((n-1).coerceAtLeast(0))+"…" else s,x,y,paint)
            }
            paint.color=Color.rgb(248,247,243)
            c.drawRoundRect(0f,0f,width.toFloat(),height.toFloat(),18f,18f,paint)
            if(t==null){label("课表已删除，请重新绑定",10f,30f,14f,width-20f);return bmp}
            val w=t.week(today)
            val rows=t.lessons().filter{if(week)t.week(it.date)==w else it.date==today}
            val desc=if(week && w in 1..t.weekCount)"第 $w 周" else today.pretty()
            label("$desc  ·  ${t.name}",12f,24f,14f,width-22f,bold=true)
            if(rows.isEmpty())label(if(week)"本周没有课" else "今天没有课",12f,56f,14f,width-20f)
            else if(!week) {
                val limit=((height-32)/29).coerceAtLeast(1)
                rows.take(limit).forEachIndexed { i,row->
                    val y=53f+i*29
                    val r=row.course
                    label(timeText(r.start(t)),12f,y,12f,46f,bold=true)
                    label(if(i==limit-1 && rows.size>limit)"另有 ${rows.size-i} 次课" else "${r.name}  ${r.room}",63f,y,13f,width-70f,paintFor(r.color,t.style.palette,false,t.style.paper.monochrome).text.toArgb(),true)
                }
            } else {
                val days=t.visibleDays(w,rows).plus(rows.map{it.date.dayOfWeek.value}).distinct().sortedBy{(it-t.firstDay+7)%7}
                val left=if(width>=280)32f else 15f
                val dx=(width-left-6)/days.size
                val dy=(height-55f)/rows.maxOf{it.course.last}
                val textColor=Color.rgb(85,85,78)
                for(k in 1..rows.maxOf{it.course.last}){
                    val y=48+dy*(k-1)
                    if(dy>=10)label(k.toString(),if(left>16)12f else 3f,y+dy/2+if(dy>=24 && left>16)-1f else 3f,9f,12f,textColor,true)
                    if(dy>=24 && left>16)label(timeText(t.periods[k-1].start),4f,y+dy/2+10,8f,27f,textColor)
                    paint.color=Color.rgb(225,224,219)
                    paint.strokeWidth=.55f
                    c.drawLine(left,y,width-6f,y,paint)
                }
                days.forEachIndexed { i,d ->
                    val x=left+i*dx
                    val active=d==today.dayOfWeek.value
                    if(active){
                        paint.color=Color.rgb(224,222,214)
                        c.drawRoundRect(x,29f,x+dx-2,46f,7f,7f,paint)
                    }
                    label(if(dx>23)dayName(d) else weekdays[d-1],x+(dx-(if(dx>23)20 else 10))/2,41.5f,10f,dx-1,bold=active)
                    val lessons=rows.filter{it.date.dayOfWeek.value==d}.sortedBy{it.course.first}
                    var j=0
                    while(j<lessons.size){
                        val r=lessons[j].course
                        val group=mutableListOf(r)
                        var end=r.last
                        j++
                        while(j<lessons.size && lessons[j].course.first<=end) {
                            group+=lessons[j].course
                            end=maxOf(end,lessons[j].course.last)
                            j++
                        }
                        val top=48+(r.first-1)*dy
                        val bottom=48+end*dy-1.5f
                        val available=bottom-top
                        val ink=paintFor(r.color,t.style.palette,false,t.style.paper.monochrome)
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
                            if(lines.size<lineCount && r.room.isNotBlank())lines+=r.room to false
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
