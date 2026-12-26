package app.qingke.timetable.core

import java.time.LocalDate
import kotlin.math.abs

fun Term.needsExtendedFormat()=shifts.any{it.customStart!=null} || courses.any{it.instanceNotes.isNotEmpty()}

/** Always write to the original slot, never copy a relocated lesson back over its series. */
fun Term.withNote(row:Lesson, text:String, common:Boolean=false):Term {
    val value=text.trim()
    require(courses.any{it.id==row.course.id && row.sourceWeek in it.weeks}){"原课程已变化"}
    return copy(courses=courses.map { c->
        when {
            c.id!=row.course.id -> c
            common -> c.copy(note=value)
            value.isEmpty() -> c.copy(instanceNotes=c.instanceNotes-row.sourceWeek)
            else -> c.copy(instanceNotes=c.instanceNotes+(row.sourceWeek to value))
        }
    })
}

fun Term.duplicate():Term {
    val ids=courses.associate{it.id to newId()}
    val groups=courses.associate{it.group to (ids[it.group]?:newId())}
    return copy(id=newId(),name=name.take(55)+" 副本",
        courses=courses.map{it.copy(id=ids.getValue(it.id),group=groups.getValue(it.group))},
        shifts=shifts.map{it.copy(slot=ids[it.slot].orEmpty())})
}

data class Destination(val date:LocalDate,val course:Course) {
    fun change(row:Lesson):Shift {
        val same=course.first==row.course.first && course.last==row.course.last &&
            course.customStart==row.course.customStart && course.customEnd==row.course.customEnd
        return Shift(ShiftKind.SINGLE,row.date.toString(),date.toString(),row.course.id,row.sourceWeek,
            if(same)0 else course.first,if(same)0 else course.last,course.room,
            course.customStart.takeIf{!same && it>=0},course.customEnd.takeIf{!same && it>=0})
    }
    fun conflicts(t:Term,row:Lesson,items:List<Lesson>):List<Lesson>{
        val target=row.copy(date=date,course=course)
        return items.filter{it.key!=row.key && it.overlaps(target,t)}
    }
}

/** dy is the movement of the card's top edge in the frozen week grid, including scroll. */
fun TimeAxis.destination(t:Term,row:Lesson,date:LocalDate,dy:Float):Destination? {
    if(!t.inTerm(date) || t.week(date)!=t.week(row.date))return null
    val c=row.course
    if(abs(dy)<9f)return Destination(date,c)
    val y=y(c.start(t))+dy
    if(y< -5f || y>=height)return null
    val minute=minuteAt(y.coerceAtLeast(0f))
    val first=nearest(t.periods,minute)
    val p=t.periods[first-1]
    val onGrid=minute in p.start until p.end || abs(minute-p.start)<=6 || abs(minute-p.end)<=5
    val target=if(c.customStart<0 && onGrid){
        val last=first+c.last-c.first
        if(last>t.periods.size)return null
        c.copy(first=first,last=last)
    }else{
        val start=(minute+2)/5*5
        val end=start+c.end(t)-c.start(t)
        if(end>1439)return null
        c.copy(first=first,last=nearest(t.periods,end-1).coerceAtLeast(first),customStart=start,customEnd=end)
    }
    return Destination(date,target)
}
