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
                // Some launchers put consecutive cells directly against one another.
                // Keep a paper edge even there, without stealing space from a single small row.
                val nextCard=kind==WidgetKind.NEXT
                val hostHeight=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,if(nextCard)120 else 190)
                val gap=when{hostHeight>=108->5;hostHeight>=85->3;else->0}
                val edge=(gap*c.resources.displayMetrics.density+.5f).toInt()
                val height=hostHeight-2*gap
                if(nextCard){
                    val locked=options.getInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY)==AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD
                    val (next,target)=NextWidget.renderClock(c,id,term,locked,now,c.exactOK(),
                        height,book.prefs.advance,
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,260),edge)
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
                val h=height.coerceIn(80,610)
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
                    views.setViewPadding(view,0,edge,0,edge)
                    views.setImageViewBitmap(view,if(view==R.id.schedule)bitmap else night)
                    views.setContentDescription(view,term?.let{kind.title+" · "+it.name} ?: "重新绑定课表")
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
            val colors=WidgetInk(dark)
            return WidgetArt.surface(width,height,scale,colors){
                ScheduleCard(this,width.toFloat(),height.toFloat(),colors,local).draw(t,week,tracked)
            }
        }
    }
}
