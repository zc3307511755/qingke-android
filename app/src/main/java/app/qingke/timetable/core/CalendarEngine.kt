package app.qingke.timetable.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

data class Lesson(val course: Course, val sourceWeek: Int, val date: LocalDate, val moved: Boolean = false) {
    val instanceNote get() = course.instanceNotes[sourceWeek].orEmpty()
    val key get() = "${course.id}@$sourceWeek"
    fun start(term: Term) = date.atStartOfDay().plusMinutes(course.start(term).toLong())
    fun end(term: Term) = date.atStartOfDay().plusMinutes(course.end(term).toLong())
    fun overlaps(other: Lesson, term: Term) = date==other.date && course.start(term)<other.course.end(term) && other.course.start(term)<course.end(term)
}

/** Keep the original week even when a make-up class falls in a week of opposite parity. */
fun Term.lessons(): List<Lesson> {
    val base = anchor()
    val rows = LinkedHashMap<String,Lesson>()
    val at = HashMap<LocalDate,MutableSet<String>>()
    fun put(item: Lesson) {
        rows[item.key]=item
        at.getOrPut(item.date) { linkedSetOf() }.add(item.key)
    }
    for (course in courses) {
        val offset=(course.weekday-firstDay+7)%7
        for (w in course.weeks) put(Lesson(course,w,base.plusDays((w-1L)*7+offset)))
    }
    for (edit in shifts) {
        val from=edit.from.asDate()
        val to=edit.to.asDate()
        fun relocate(key: String, dest: LocalDate?, adjust: Boolean=false) {
            val row=rows.remove(key) ?: return
            at[row.date]?.remove(key)
            if (dest==null) return
            var c=row.course
            if (adjust && edit.first>0) c=c.copy(first=edit.first,last=edit.last,customStart=-1,customEnd=-1)
            if (adjust && edit.customStart!=null && edit.customEnd!=null)
                c=c.copy(customStart=edit.customStart,customEnd=edit.customEnd)
            if (adjust && edit.room!=null) c=c.copy(room=edit.room)
            put(row.copy(date=dest,course=c,moved=true))
        }
        val originalKey="${edit.slot}@${edit.originalWeek}"
        when(edit.kind) {
            ShiftKind.SINGLE -> relocate(originalKey,to,true)
            ShiftKind.CANCEL_ONE -> relocate(originalKey,null)
            ShiftKind.DAY,ShiftKind.SWAP,ShiftKind.CANCEL_DAY -> {
                val a=at[from]?.toList().orEmpty()
                val b=if(edit.kind==ShiftKind.SWAP) at[to]?.toList().orEmpty() else emptyList()
                a.forEach { relocate(it,if(edit.kind==ShiftKind.CANCEL_DAY) null else to) }
                b.forEach { relocate(it,from) }
            }
        }
    }
    return rows.values.sortedWith(compareBy({it.date},{it.course.start(this)},{it.course.name}))
}

fun Term.visibleDays(week: Int, items: List<Lesson>, expanded: Boolean=false): List<Int> {
    val active=items.filter { week(it.date)==week }.mapTo(hashSetOf()) { it.date.dayOfWeek.value }
    return (0..6).map { (firstDay-1+it)%7+1 }.filter { day ->
        if (day <= 5 || expanded) true else {
            val setting=if(day==6) style.sat else style.sun
            setting==1 || setting==0 && day in active
        }
    }
}

data class Alert(val key: String, val at: LocalDateTime, val title: String, val message: String, val event: Boolean=false, val starts:LocalDateTime?=null,
                 val lesson:Lesson?=null,val finish:Boolean=false) {
    fun millis(zone: ZoneId = ZoneId.systemDefault()) = at.atZone(zone).toInstant().toEpochMilli()
}

/** The platform holds just the next batch. Subsequent times are computed again after it fires. */
fun Book.alerts(now: LocalDateTime): List<Alert> {
    val table=active()
    val out=mutableListOf<Alert>()
    if(prefs.remind) for (row in table.lessons()) {
        if (row.date.toString() in prefs.muteDates) continue
        val at=row.start(table).minusMinutes(prefs.advance.toLong())
        val end=row.end(table)
        if(at<now && (!prefs.endReminder || end<now))continue
        val info=listOf(row.course.timeRange(table),row.course.visibleRoom(table),row.course.teacher).filter { it.isNotBlank() }.joinToString(" · ")
        if(at>=now)out+=Alert("c-${table.id}-${row.key}",at,row.course.name,info,starts=row.start(table),lesson=row)
        if(prefs.endReminder && end>=now)out+=Alert("end-${table.id}-${row.key}",end,"下课 · ${row.course.name}",info,
            starts=row.start(table),lesson=row,finish=true)
    }
    for (a in agenda) if (a.advance >= 0) {
        val base=a.date.asDate()
        var date=maxOf(now.toLocalDate(),base)
        if(a.repeat==Cycle.ONCE && date>base)continue
        val through=date.plusDays(367)
        while(date<=through) {
            if (a.on(date) && date.toString() !in a.done) {
                val minute=if(a.allDay)480 else a.start
                val at=date.atStartOfDay().plusMinutes(minute.toLong()-a.advance)
                if(at>=now) {
                    val whenText=if(a.allDay)"全天" else timeText(a.start)
                    out+=Alert("a-${a.id}-$date",at,a.title,listOf(whenText,a.place).filter{it.isNotBlank()}.joinToString(" · "),true)
                    break
                }
            }
            if (a.repeat==Cycle.ONCE) break
            date=date.plusDays(1)
        }
    }
    return out.sortedBy { it.at }
}

fun weekLabel(values: List<Int>): String {
    val w=values.distinct().sorted()
    if(w.isEmpty())return "未选择"
    if(w.size>2 && w.zipWithNext().all { it.second-it.first==2 }) return "${w.first()}–${w.last()}周" + if(w.first()%2==0)"（双）" else "（单）"
    val parts=mutableListOf<String>()
    var i=0
    while(i<w.size){
        val first=w[i]
        while(i+1<w.size && w[i+1]==w[i]+1)i++
        parts+=if(first==w[i]) "$first" else "$first–${w[i]}"
        i++
    }
    return parts.joinToString("、")+"周"
}

fun Term.example(): Term {
    fun lesson(title:String,teacher:String,room:String,d:Int,p:Int,color:Int,odd:Int=0):Course {
        return newCourse(d,p,p+1).copy(name=title,teacher=teacher,room=room,color=color,
            weeks=(1..weekCount).filter { odd==0 || (it%2==1)==(odd==1) })
    }
    return copy(courses=listOf(
        lesson("高等数学","周老师","A101",1,1,0),lesson("大学英语","林老师","B203",1,3,1),
        lesson("基础会计","许老师","A305",2,2,2),lesson("体育","陈老师","田径场",2,5,3),
        lesson("大学英语","林老师","B203",3,1,1),lesson("基础会计","许老师","A305",3,5,2),
        lesson("管理学","钱老师","C206",4,3,4),lesson("高等数学","周老师","A101",4,5,0),
        lesson("体育","陈老师","操场",5,1,3),lesson("管理学","钱老师","C206",5,5,4),
        lesson("经济学","杨老师","B301",2,7,5,1),lesson("信息技术","徐老师","机房 2",2,7,6,2)
    ).filter{ it.first<=periods.size && it.weeks.isNotEmpty() })
}
