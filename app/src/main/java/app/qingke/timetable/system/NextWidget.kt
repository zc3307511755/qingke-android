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
        fun renderClock(ctx:Context,id:Int,t:Term?,locked:Boolean,now:Long,exact:Boolean,height:Int=120,lead:Int=20,width:Int=260):Pair<RemoteViews,Long?>{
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
            val recess=moment?.segment?.takeIf{it.resume!=null}
            val label=when{
                locked || clock==null -> "晴课"
                moment?.resting==true -> "下次上课 · "+timeText(item!!.course.start(t!!))
                moment?.conflict==true && clock.active -> "点开课表选择课程"
                recess!=null -> if(ticking)"距下课" else "课间休息"
                moment?.pinned==true -> if(ticking)"追踪中 · 距下课" else "追踪中"
                ticking -> clock.caption
                clock.active -> "上课中"
                item?.date==date -> "下一节课"
                else -> clock.caption
            }
            val scale=ctx.resources.configuration.fontScale.coerceAtLeast(1f)
            val tall=height>=178 && t!=null && !locked
            val mini=height<92 || width<190
            val small=height<78
            val mode=theme(ctx,id)
            val dark=mode==2 || mode==0 && (ctx.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES
            val ink=if(dark)0xfff5f3eb.toInt() else 0xff1a1b1a.toInt()
            val muted=if(dark)0xffc9c8bf.toInt() else 0xff585951.toInt()
            val accent=if(dark)0xff9bd3c5.toInt() else 0xff236455.toInt()
            views.setInt(R.id.clock_card,"setBackgroundResource",if(dark)R.drawable.widget_ink else R.drawable.widget_mint)
            views.setTextColor(R.id.clock_top,muted)
            views.setTextColor(R.id.clock_label,if(locked)muted else accent)
            views.setTextColor(R.id.clock_dot,if(locked)muted else accent)
            views.setTextColor(R.id.clock_title,ink)
            views.setTextColor(R.id.clock_detail,muted)
            views.setTextColor(R.id.clock_timer,ink)
            views.setTextColor(R.id.clock_follow,accent)
            val title=when{
                t==null -> "请重新绑定课表"
                locked -> "解锁查看课程"
                item==null -> "暂无后续课程"
                moment?.conflict==true -> moment.conflictTitle
                !tall && moment?.preview!=null -> listOf(item.course.name,item.course.visibleRoom(t)).filter{it.isNotBlank()}.joinToString(" · ")
                else -> item.course.name
            }
            val detail=when{
                t==null || locked -> "晴课"
                item==null -> t.name
                moment?.conflict==true -> if(clock?.active==true)"选择后同步本堂进度" else timeText(item.course.start(t))
                recess!=null -> listOf(recess.label,item.course.visibleRoom(t)).filter{it.isNotBlank()}.joinToString(" · ")
                !tall && moment?.preview!=null -> moment.preview
                moment?.place!=null -> moment.place+"  ·  "+item.course.timeRange(t)
                else -> listOf(item.course.visibleRoom(t),item.course.timeRange(t)).filter{it.isNotBlank()}.joinToString("  ·  ")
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
                        listOf(day,timeText(following.course.start(t)),following.course.name,following.course.visibleRoom(t)).filter{it.isNotBlank()}.joinToString("  ")
                    }
                }
                views.setTextViewText(R.id.clock_follow,summary)
            }
            // Bound text at the host height so the third line also survives large system fonts.
            val size=android.util.TypedValue.COMPLEX_UNIT_DIP
            val factor=minOf(scale,when{small->1f;mini->1.08f;tall->1.16f;else->1.18f})
            val pad=ctx.resources.displayMetrics.density
            val x=((if(mini)10 else 16)*pad).toInt()
            val y=((if(small)2 else 5)*pad).toInt()
            views.setViewPadding(R.id.clock_card,x,y,x,y)
            views.setTextViewTextSize(R.id.clock_label,size,(if(mini)11f else 13f)*factor)
            views.setTextViewTextSize(R.id.clock_follow,size,13f*factor)
            views.setTextViewTextSize(R.id.clock_top,size,12f*factor)
            views.setViewVisibility(R.id.clock_top,if(tall)View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.clock_follow,if(tall)View.VISIBLE else View.GONE)
            views.setTextViewTextSize(R.id.clock_timer,size,(if(mini)15f else if(tall)24f else 19f)*factor)
            views.setTextViewTextSize(R.id.clock_title,size,(if(mini)15f else if(tall)23f else 19f)*factor)
            views.setTextViewTextSize(R.id.clock_detail,size,(if(mini)11f else 13f)*factor)
            views.setTextViewText(R.id.clock_label,if(ticking && width<230 && moment?.pinned==true)"距下课" else label)
            views.setTextViewText(R.id.clock_title,title)
            views.setTextViewText(R.id.clock_detail,detail)
            views.setViewVisibility(R.id.clock_timer,if(ticking)View.VISIBLE else View.GONE)
            views.setChronometerCountDown(R.id.clock_timer,true)
            views.setChronometer(R.id.clock_timer,SystemClock.elapsedRealtime()+((target?:now)-now),null,ticking)
            views.setOnClickPendingIntent(R.id.clock_card,openApp(ctx,id,if(t==null)2 else 1,t?.id.orEmpty(),focusNow=!locked && moment?.active?.isNotEmpty()==true))
            return views to (refresh?:target)
        }
    }
}
