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
        fun renderClock(ctx:Context,id:Int,t:Term?,locked:Boolean,now:Long,exact:Boolean,height:Int=120,lead:Int=20,width:Int=260,edge:Int=0):Pair<RemoteViews,Long?>{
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
                recess!=null -> if(ticking && width>=290)"课间 · 距下课" else if(ticking)"距下课" else "课间休息"
                moment?.pinned==true -> if(ticking)"追踪中 · 距下课" else "追踪中"
                ticking -> clock.caption
                clock.active -> "上课中"
                item?.date==date -> "下一节课"
                else -> clock.caption
            }
            val tall=height>=163 && width>=213 && t!=null && !locked && item!=null
            val mini=height<88 || width<198
            val small=height<78
            val mode=theme(ctx,id)
            val title=when{
                t==null -> "请重新绑定课表"
                locked -> "解锁查看课程"
                item==null -> "暂无后续课程"
                moment?.conflict==true -> moment.conflictTitle
                !tall && moment?.preview!=null -> listOf(item.course.name,item.course.visibleRoom(t)).filter{it.isNotBlank()}.joinToString(" · ")
                else -> item.course.name
            }
            val detail=when{
                t==null || locked -> ""
                item==null -> t.name
                moment?.conflict==true -> if(clock?.active==true)"选择后同步本堂进度" else timeText(item.course.start(t))
                recess!=null -> listOf(timeText(recess.resume!!)+" 继续",item.course.visibleRoom(t)).filter{it.isNotBlank()}.joinToString("  ·  ")
                !tall && moment?.preview!=null -> moment.preview
                width<183 && item.course.visibleRoom(t).isNotBlank() -> {
                    val time=if(clock?.active==true)item.course.end(t) else item.course.start(t)
                    timeText(time)+(if(clock?.active==true)" 下课" else " 上课")+" · "+item.course.visibleRoom(t)
                }
                moment?.place!=null -> moment.place+"  ·  "+item.course.timeRange(t)
                else -> listOf(item.course.visibleRoom(t),item.course.timeRange(t)).filter{it.isNotBlank()}.joinToString("  ·  ")
            }
            fun face(dark:Boolean):RemoteViews{
                val views=RemoteViews(ctx.packageName,R.layout.widget_next)
                val colors=WidgetInk(dark)
                views.setViewPadding(R.id.clock_card,0,edge,0,edge)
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
                // Keep the clock native: only the art is a bitmap. No per-second redraw or alarm.
                val w=width.coerceIn(130,650)
                val h=height.coerceIn(58,610)
                val compact=w<208
                val quiet=compact || title.length>8 || detail.length>20 || w<244 && (detail.length>14 || title.length>5)
                views.setImageViewBitmap(R.id.clock_scene,WidgetArt.landscape(ctx,w,h,colors,quiet))
                val density=ctx.resources.displayMetrics.density
                val factor=ctx.resources.configuration.fontScale.coerceIn(1f,when {
                    small->1f
                    mini->1.06f
                    tall->minOf(1.16f,h/161f)
                    else->(h/89f).coerceIn(1f,1.18f)
                })
                val inset=when{compact->12;mini->15;tall->21;else->18}
                fun px(dp:Int)=(dp*density+.5f).toInt()
                val gutter=(w*(if(quiet).135f else .27f)).toInt().coerceAtMost(125)
                views.setViewPadding(R.id.clock_content,px(inset),0,px(gutter),0)
                val spacing=when{small->1;mini->3;tall->9;else->5}
                views.setViewPadding(R.id.clock_title,0,px(spacing),0,px(if(small)0 else spacing/2))
                views.setViewPadding(R.id.clock_top,0,0,0,px(13))
                views.setViewPadding(R.id.clock_follow,0,px(13),0,0)
                fun style(view:Int,size:Float,color:Int){
                    views.setTextViewTextSize(view,android.util.TypedValue.COMPLEX_UNIT_DIP,size*factor)
                    views.setTextColor(view,color)
                }
                style(R.id.clock_label,if(mini)11f else 13f,colors.accent)
                style(R.id.clock_timer,when{compact->13f;mini->16f;tall->20f;else->18f},colors.accent)
                val font=when{small->16f;mini->18f;tall->26f;else->22f}
                val titleBudget=(w-inset-gutter-1)/(factor*title.length.coerceAtLeast(1))
                style(R.id.clock_title,titleBudget.coerceIn(font*.84f,font),colors.ink)
                style(R.id.clock_detail,if(mini)11f else 13f,colors.secondary)
                style(R.id.clock_top,12f,colors.secondary)
                style(R.id.clock_follow,12.5f,colors.accent)
                views.setInt(R.id.clock_symbol,"setColorFilter",colors.accent)
                val longTime=ticking && target!!-now>=3600000
                views.setViewVisibility(R.id.clock_symbol,if(ticking && (compact || longTime && w<245))View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.clock_top,if(tall)View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.clock_follow,if(tall)View.VISIBLE else View.GONE)
                val shortLabel=when{
                    ticking && (w<290 || longTime && w<350) && (moment?.pinned==true || recess!=null) -> "距下课"
                    moment?.conflict==true && clock?.active==true -> "点击选择"
                    else -> label
                }
                views.setTextViewText(R.id.clock_label,shortLabel)
                views.setTextViewText(R.id.clock_title,title)
                views.setViewVisibility(R.id.clock_detail,if(detail.isBlank())View.GONE else View.VISIBLE)
                views.setTextViewText(R.id.clock_detail,detail)
                views.setViewVisibility(R.id.clock_timer,if(ticking)View.VISIBLE else View.GONE)
                views.setChronometerCountDown(R.id.clock_timer,true)
                views.setChronometer(R.id.clock_timer,SystemClock.elapsedRealtime()+((target?:now)-now),null,ticking)
                views.setOnClickPendingIntent(R.id.clock_card,openApp(ctx,id,if(t==null)2 else 1,t?.id.orEmpty(),focusNow=!locked && moment?.active?.isNotEmpty()==true))
                return views
            }

            // Let the launcher resolve layout-night on a theme switch, even when our process is asleep.
            // The two faces share one lesson snapshot and one scheduled boundary.
            val result=if(mode!=0)face(mode==2) else RemoteViews(ctx.packageName,R.layout.widget_clock_auto).apply{
                removeAllViews(R.id.day_face)
                removeAllViews(R.id.night_face)
                addView(R.id.day_face,face(false))
                addView(R.id.night_face,face(true))
            }
            return result to (refresh?:target)
        }
    }
}
