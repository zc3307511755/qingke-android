package app.qingke.timetable.core

import java.time.LocalDate

/** A break has no row, so the clock rests on the boundary until class begins. */
fun Term.clockRow(minute:Int):Float? {
    if(minute<periods.first().start || minute>=periods.last().end)return null
    periods.forEachIndexed { index,p ->
        if(minute<p.start)return index.toFloat()
        if(minute<p.end)return index+(minute-p.start).toFloat()/(p.end-p.start)
    }
    return null
}

fun Lesson.ongoing(t:Term,today:LocalDate,minute:Int)=
    date==today && minute in course.start(t) until course.end(t)

fun Term.nextLesson(sorted:List<Lesson>,today:LocalDate,minute:Int)=
    sorted.firstOrNull{it.date>today || it.date==today && it.course.end(this)>minute}

/** Hint at other weeks only in unoccupied cells. Never add a class to a cancelled or moved slot. */
fun Term.weekHints(week:Int,all:List<Lesson>,actual:List<Lesson>):Map<Int,List<Lesson>> {
    if(!style.otherWeeks)return emptyMap()
    val busy=Array(8){BooleanArray(periods.size+1)}
    fun occupy(item:Lesson){
        val col=busy[item.date.dayOfWeek.value]
        for(i in item.course.first..item.course.last)col[i]=true
    }
    actual.forEach(::occupy)
    val hints=mutableListOf<Lesson>()
    val eligible=courses.filter{week !in it.weeks}.mapTo(hashSetOf()){it.id}
    val choices=all.filter{!it.moved && it.course.id in eligible}
        .sortedWith(compareBy({kotlin.math.abs(it.sourceWeek-week)},{-it.sourceWeek}))
        .distinctBy{it.course.id}
    for(row in choices){
        val col=busy[row.date.dayOfWeek.value]
        if((row.course.first..row.course.last).any{col[it]})continue
        occupy(row)
        hints+=row
    }
    return hints.groupBy{it.date.dayOfWeek.value}
}
