package app.qingke.timetable.core

import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

data class CourseClock(val active:Boolean,val remaining:Int,val at:Long,val caption:String)

fun Term.clockFor(item:Lesson,today:LocalDate,minute:Int,rows:List<Lesson>,zone:ZoneId=ZoneId.systemDefault()):CourseClock {
    val active=item.ongoing(this,today,minute)
    val target=if(active)item.end(this) else item.start(this)
    val remaining=rows.count{it.date==today && it.course.start(this)>minute}
    val label=when{
        active -> "距下课"
        item.date==today -> "距上课"
        item.date==today.plusDays(1) -> "明天"
        else -> "${item.date.monthValue}月${item.date.dayOfMonth}日"
    }
    return CourseClock(active,remaining,target.atZone(zone).toInstant().toEpochMilli(),label)
}

fun clockText(target:Long,now:Long):String{
    val seconds=((target-now).coerceAtLeast(0)+999)/1000
    return if(seconds>=3600)"%02d:%02d:%02d".format(Locale.ROOT,seconds/3600,seconds/60%60,seconds%60)
        else "%02d:%02d".format(Locale.ROOT,seconds/60,seconds%60)
}
