package app.qingke.timetable.core

import java.time.LocalDate

const val PREVIEW_MINUTES = 10
const val SHORT_BREAK = 30

fun Course.visibleRoom(t:Term) = if(t.style.showRoom) room.trim() else ""

enum class PhaseOfDay { ACTIVE, BREAK, REST, BEFORE, LATER, EMPTY }

/** A single snapshot used by the timetable, agenda, notification and launcher.
 * rows come from Term.lessons() after all adjustments. All intervals are half open.
 */
data class CourseMoment(
    val item:Lesson?,
    val active:List<Lesson>,
    val choices:List<Lesson>,
    val phase:PhaseOfDay,
    val pinned:Boolean,
    val preview:String?,
    val place:String?,
    val nextChange:Int?,
    val justEnded:Boolean,
    val following:List<Lesson>
){
    val conflict get()=choices.size>1 && !pinned
    val resting get()=phase==PhaseOfDay.REST
    val conflictTitle get()=if(active.isEmpty())"下一时段有 ${choices.size} 门" else "同时上课 ${choices.size} 门"
}

private fun Term.atEarliestTime(rows:List<Lesson>):List<Lesson>{
    val first=rows.firstOrNull()?:return emptyList()
    return rows.takeWhile{it.date==first.date && it.course.start(this)==first.course.start(this)}
}

fun Term.moment(rows:List<Lesson>,day:LocalDate,minute:Int,tracked:String?,lead:Int=20):CourseMoment {
    val today=rows.filter{it.date==day}
    val active=inProgress(today,day,minute)
    val selected=active.find{it.trackingKey(this)==tracked}
    val upcoming=rows.filter{it.date>day || it.date==day && it.course.start(this)>minute}
    val choices=active.ifEmpty{atEarliestTime(upcoming)}
    val focus=selected?:choices.firstOrNull()
    val past=today.filter{it.course.end(this)<=minute}
    val lastEnd=past.maxOfOrNull{it.course.end(this)}
    val previous=past.filter{it.course.end(this)==lastEnd}.singleOrNull()
    val start=focus?.course?.start(this)?:0
    val end=focus?.course?.end(this)?:0
    val phase=when{
        focus==null -> PhaseOfDay.EMPTY
        focus.date!=day -> PhaseOfDay.LATER
        active.isNotEmpty() -> PhaseOfDay.ACTIVE
        lastEnd==null -> PhaseOfDay.BEFORE
        start-lastEnd<=SHORT_BREAK -> PhaseOfDay.BREAK
        start-minute>lead -> PhaseOfDay.REST
        else -> PhaseOfDay.BEFORE
    }
    val place=if(phase==PhaseOfDay.BREAK && focus!=null && choices.size==1){
        val room=focus.course.visibleRoom(this)
        when{
            room.isBlank()->null
            room==previous?.course?.visibleRoom(this)->"原教室 · $room"
            else->"下一间 · $room"
        }
    }else null
    val following=when{
        focus==null -> emptyList()
        active.isEmpty() -> atEarliestTime(upcoming.drop(choices.size))
        else -> atEarliestTime(upcoming.filter{it.date>day || it.course.start(this)>=end})
    }
    val next=following.firstOrNull()
    val hasOther=active.any{it!=focus && it.course.end(this)>end} ||
        upcoming.any{it.date==day && it.course.start(this)<end && it.course.end(this)>end}
    val near=active.isNotEmpty() && (selected!=null || active.size==1) &&
        (hasOther || next!=null && next.date==day && next.course.start(this)-end in 0..SHORT_BREAK)
    val preview=when{
        !near || end-minute>PREVIEW_MINUTES -> null
        hasOther -> "下课后另有课程进行中"
        following.size>1 -> "下一时段有 ${following.size} 门"
        next!=null && focus!=null -> {
            val room=next.course.visibleRoom(this)
            val dest=if(room.isNotBlank() && room==focus.course.visibleRoom(this))"原教室" else room
            listOf("下一堂 ${timeText(next.course.start(this))}",dest,next.course.name).filter{it.isNotBlank()}.joinToString(" · ")
        }
        else -> null
    }
    val refresh=buildList {
        active.forEach{add(it.course.end(this@moment))}
        upcoming.firstOrNull()?.takeIf{it.date==day}?.let{add(it.course.start(this@moment))}
        if(near)add(end-PREVIEW_MINUTES)
        if(phase==PhaseOfDay.REST)add(start-lead)
    }.filter{it>minute}.minOrNull()
    return CourseMoment(focus,active,choices,phase,selected!=null,preview,place,refresh,
        active.isEmpty() && lastEnd==minute && focus?.date!=day,following)
}
