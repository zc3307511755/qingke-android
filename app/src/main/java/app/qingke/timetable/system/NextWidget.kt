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
        fun renderClock(ctx:Context,id:Int,t:Term?,locked:Boolean,now:Long,exact:Boolean,height:Int=120,lead:Int=20):Pair<RemoteViews,Long?>{
            val views=RemoteViews(ctx.packageName,R.layout.widget_next)
            val zone=ZoneId.systemDefault()
            val local=Instant.ofEpochMilli(now).atZone(zone)
            val date=local.toLocalDate()
            val minute=local.hour*60+local.minute
            val rows=t?.lessons().orEmpty()
            val tracked=ctx.getSharedPreferences("alarms",0).getString("tracking",null)
            val moment=t?.moment(rows,date,minute,tracked,lead)
            val item=moment?.item
            val clock=if(t!=null && item!=null)t.clockFor(item,date,minute,rows,zone) else null
            val target=clock?.at?.takeIf{item?.date==date && it>now}
            val ticking=!locked && target!=null && exact && moment?.resting!=true &&
                !(moment?.conflict==true && clock?.active==true) && t?.style?.showCountdown==true
            val refresh=moment?.nextChange?.let{date.atStartOfDay().plusMinutes(it.toLong()).atZone(zone).toInstant().toEpochMilli()}
            val label=when{
                locked || clock==null -> "晴课"
                moment?.resting==true -> "下次上课 · "+timeText(item!!.course.start(t!!))
                moment?.conflict==true && clock.active -> "点开课表选择课程"
                moment?.pinned==true -> if(ticking)"追踪中 · 距下课" else "追踪中"
                ticking -> clock.caption
                clock.active -> "上课中"
                item?.date==date -> "下一节课"
                else -> clock.caption
            }
            val tall=height>=178 && t!=null && !locked
            val title=when{
                t==null -> "请重新绑定课表"
                item==null -> "暂无后续课程"
                locked -> "解锁查看课程"
                moment?.conflict==true -> moment.conflictTitle
                !tall && moment?.preview!=null -> listOf(item.course.name,item.course.visibleRoom(t)).filter{it.isNotBlank()}.joinToString(" · ")
                else -> item.course.name
            }
            val detail=when{
                t==null || locked -> "晴课"
                item==null -> t.name
                moment?.conflict==true -> if(clock?.active==true)"选择后同步本堂进度" else timeText(item.course.start(t))
                !tall && moment?.preview!=null -> moment.preview
                moment?.place!=null -> moment.place+"  ·  "+item.course.timeRange(t)
                else -> listOf(item.course.timeRange(t),item.course.visibleRoom(t)).filter{it.isNotBlank()}.joinToString("  ·  ")
            }
            if(tall){
                val following=moment?.following?.firstOrNull()
                views.setTextViewText(R.id.clock_top,"${date.pretty()}  ·  ${t.name}")
                val summary=when{
                    moment?.preview!=null -> moment.preview
                    moment?.conflict==true -> "点击进入课表"
                    following==null -> "暂无后续安排"
                    moment.following.size>1 -> "下一时段有 ${moment.following.size} 门"
                    else -> {
                        val day=if(following.date==date)"随后" else following.date.pretty()
                        "$day  ${timeText(following.course.start(t))}  ${following.course.name}"
                    }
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
            return views to (refresh?:target)
        }
    }
}
