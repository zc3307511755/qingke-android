package app.qingke.timetable.core

import java.time.LocalDate
import java.time.ZoneId

/** Identity excludes mutable room, teacher, title and end time. */
fun Lesson.trackingKey(t:Term)="${t.id}/$key/$date"

data class LessonWindow(val start:Long,val end:Long){
    operator fun contains(now:Long)=now>=start && now<end
    fun percent(now:Long)=if(end<=start)0 else ((now-start).coerceIn(0L,end-start)*100/(end-start)).toInt()

    // At most ten updates per lesson. The system chronometer runs independently.
    fun nextTick(now:Long):Long?{
        if(now !in this)return null
        val step=maxOf(300_000L,(end-start+9)/10)
        return (start+((now-start)/step+1)*step).takeIf{it<end-30_000L}
    }
}

fun Lesson.window(t:Term,zone:ZoneId=ZoneId.systemDefault())=LessonWindow(
    start(t).atZone(zone).toInstant().toEpochMilli(),end(t).atZone(zone).toInstant().toEpochMilli())

fun Book.liveTarget(key:String,now:Long,zone:ZoneId=ZoneId.systemDefault()):Lesson?{
    val t=active()
    if(!key.startsWith(t.id+"/"))return null
    return t.lessons().firstOrNull{it.trackingKey(t)==key && it.date.toString() !in prefs.muteDates && now in it.window(t,zone)}
}

fun Term.inProgress(rows:List<Lesson>,day:LocalDate,minute:Int)=rows.filter{it.ongoing(this,day,minute)}

fun Term.breakLabel(next:Lesson,rows:List<Lesson>,day:LocalDate,minute:Int):String? {
    if(next.date!=day || next.course.start(this)<=minute)return null
    val prior=rows.filter{it.date==day && it.course.end(this)<=minute}.maxByOrNull{it.course.end(this)}?:return null
    if(rows.any{it.ongoing(this,day,minute)})return null
    val room=next.course.room
    return if(style.showRoom && room.isNotBlank() && room!=prior.course.room)"转场 · $room" else "课间 · 下一节"
}
