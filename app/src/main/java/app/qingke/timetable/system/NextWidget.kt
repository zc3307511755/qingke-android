package app.qingke.timetable.system

import android.content.Context
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import app.qingke.timetable.R
import app.qingke.timetable.core.*
import java.time.*

enum class WidgetKind(val title:String,val provider:Class<out Widgets>){
    TODAY("今日课程",TodayWidget::class.java),
    WEEK("周课表",WeekWidget::class.java),
    NEXT("下一节课",NextWidget::class.java)
}

class NextWidget:Widgets(){
    companion object {
        fun renderClock(ctx:Context,id:Int,t:Term?,locked:Boolean,now:Long,exact:Boolean,height:Int=120):Pair<RemoteViews,Long?>{
            val views=RemoteViews(ctx.packageName,R.layout.widget_next)
            val zone=ZoneId.systemDefault()
            val local=Instant.ofEpochMilli(now).atZone(zone)
            val date=local.toLocalDate()
            val minute=local.hour*60+local.minute
            val rows=t?.lessons().orEmpty()
            val item=t?.nextLesson(rows,date,minute)
            val clock=if(t!=null && item!=null)t.clockFor(item,date,minute,rows,zone) else null
            val target=clock?.at?.takeIf{item?.date==date && it>now}
            val ticking=target!=null && exact
            val label=when{
                clock==null -> "晴课"
                ticking -> clock.caption
                clock.active -> "上课中"
                item?.date==date -> "下一节课"
                else -> clock.caption
            }
            val title=when{
                t==null -> "请重新绑定课表"
                item==null -> "暂无后续课程"
                locked -> "解锁查看课程"
                else -> item.course.name
            }
            val detail=when{
                t==null || locked -> "晴课"
                item==null -> t.name
                else -> listOf(item.course.timeRange(t),item.course.room).filter{it.isNotBlank()}.joinToString("  ·  ")
            }
            val tall=height>=178 && t!=null && !locked
            if(tall){
                val following=rows.firstOrNull{it!=item && (it.date>date || it.date==date && it.course.start(t)>minute)}
                views.setTextViewText(R.id.clock_top,"${date.pretty()}  ·  ${t.name}")
                val summary=if(following==null)"暂无后续安排" else {
                    val day=if(following.date==date)"随后" else following.date.pretty()
                    "$day  ${timeText(following.course.start(t))}  ${following.course.name}"
                }
                views.setTextViewText(R.id.clock_follow,summary)
            }
            val size=android.util.TypedValue.COMPLEX_UNIT_SP
            views.setViewVisibility(R.id.clock_top,if(tall)View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.clock_follow,if(tall)View.VISIBLE else View.GONE)
            views.setTextViewTextSize(R.id.clock_timer,size,if(tall)25f else 17f)
            views.setTextViewTextSize(R.id.clock_title,size,if(tall)22f else 16f)
            views.setTextViewTextSize(R.id.clock_detail,size,if(tall)14f else 12f)
            views.setTextViewText(R.id.clock_label,label)
            views.setTextViewText(R.id.clock_title,title)
            views.setTextViewText(R.id.clock_detail,detail)
            views.setViewVisibility(R.id.clock_timer,if(ticking)View.VISIBLE else View.GONE)
            views.setChronometerCountDown(R.id.clock_timer,true)
            views.setChronometer(R.id.clock_timer,SystemClock.elapsedRealtime()+((target?:now)-now),null,ticking)
            views.setOnClickPendingIntent(R.id.clock_card,openApp(ctx,id,if(t==null)2 else 1,t?.id.orEmpty()))
            return views to target
        }
    }
}
