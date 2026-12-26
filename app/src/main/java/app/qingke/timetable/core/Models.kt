package app.qingke.timetable.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

fun newId() = UUID.randomUUID().toString()
val weekdays = listOf("一","二","三","四","五","六","日")
fun dayName(day: Int) = "周" + weekdays[(day - 1).coerceIn(0, 6)]
fun timeText(minutes: Int) = "%02d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)
fun parseClock(value: String): Int? {
    val bits = value.trim().replace('：', ':').split(':')
    if (bits.size != 2) return null
    val hour = bits[0].toIntOrNull() ?: return null
    val minute = bits[1].toIntOrNull() ?: return null
    return if (hour in 0..23 && minute in 0..59) hour * 60 + minute else null
}
fun LocalDate.weekBase(first: Int = 1): LocalDate = minusDays(((dayOfWeek.value - first + 7) % 7).toLong())
fun LocalDate.pretty() = "${monthValue}月${dayOfMonth}日  ${dayName(dayOfWeek.value)}"
fun String.asDate() = LocalDate.parse(this)
fun parseDate(value: String) = runCatching { value.trim().asDate() }.getOrNull()?.takeIf { it.year in 1900..2200 }

data class Period(val start: Int = 480, val end: Int = 525)
fun standardTimes() = listOf(490, 540, 605, 655, 840, 890, 955, 1005, 1140, 1190, 1240, 1290).map { Period(it, it + 45) }

data class Style(
    val palette: Int = 0,
    val cellHeight: Int = 57,
    val font: Int = 14,
    val radius: Int = 12,
    val line: Boolean = true,
    val showTime: Boolean = true,
    val showTeacher: Boolean = false,
    val showRoom: Boolean = true,
    val otherWeeks: Boolean = false,
    val sat: Int = 0, // 0 自动 1 显示 2 隐藏
    val sun: Int = 0,
    val wallpaper: String = "",
    val opacity: Int = 88,
    val showCountdown: Boolean = true,
    val nowLine: Boolean = true,
    val dimPast: Boolean = true,
    val paper: Paper = Paper(),
    val adaptiveHeight: Boolean? = null
){
    val fitsScreen get()=adaptiveHeight ?: (cellHeight==57)
}

data class Course(
    val id: String = newId(),   // 同一门课程可有多个独立上课时段
    val group: String = id,
    val name: String = "",
    val teacher: String = "",
    val room: String = "",
    val weekday: Int = 1,
    val first: Int = 1,
    val last: Int = 2,
    val weeks: List<Int> = (1..20).toList(),
    val customStart: Int = -1,
    val customEnd: Int = -1,
    val color: Int = 0,
    val credit: String = "",
    val note: String = "",
    val category: String = "",
    val instanceNotes: Map<Int,String> = emptyMap()
) {
    fun start(term: Term) = if (customStart >= 0) customStart else term.periods[first - 1].start
    fun end(term: Term) = if (customEnd >= 0) customEnd else term.periods[last - 1].end
    fun periodText() = if (first == last) "第${first}节" else "第${first}–${last}节"
    fun timeRange(term: Term) = "${timeText(start(term))}–${timeText(end(term))}"
    fun invalid(term: Term): String? = when {
        name.isBlank() || name.length > 120 -> "请填写 1 至 120 字的课程名"
        weekday !in 1..7 -> "星期应在周一至周日之间"
        first !in 1..term.periods.size || last !in first..term.periods.size -> "节次超出当前作息表"
        weeks.isEmpty() || weeks.any { it !in 1..term.weekCount } -> "请选择学期内的周次"
        weeks.distinct().size != weeks.size -> "周次重复"
        (customStart != -1 || customEnd != -1) && (customStart !in 0..1438 || customEnd !in (customStart + 1)..1439) -> "自定义时间不正确"
        teacher.length > 120 || room.length > 180 || note.length > 4096 || category.length > 60 || credit.length > 20 -> "课程字段过长"
        instanceNotes.any { (week,text) -> week !in weeks || text.isBlank() || text.length>1000 } -> "本次备注的周次或内容无效"
        color !in 0..11 -> "未知颜色"
        else -> null
    }
}
enum class ShiftKind { SINGLE, DAY, SWAP, CANCEL_DAY, CANCEL_ONE }
data class Shift(
    val kind: ShiftKind = ShiftKind.DAY,
    val from: String = "",
    val to: String = "",
    val slot: String = "",
    val originalWeek: Int = 0,
    val first: Int = 0,
    val last: Int = 0,
    val room: String? = null,
    val customStart:Int? = null,
    val customEnd:Int? = null
) {
    fun label(): String {
        val source = from.asDate().pretty()
        return when (kind) {
            ShiftKind.CANCEL_ONE -> "停课一次 · $source"
            ShiftKind.CANCEL_DAY -> "全天停课 · $source"
            ShiftKind.SWAP -> "互换 · $source ⇄ ${to.asDate().pretty()}"
            ShiftKind.SINGLE -> "单次 · $source → ${to.asDate().pretty()}"
            ShiftKind.DAY -> "整天 · $source → ${to.asDate().pretty()}"
        }
    }
}
data class Term(
    val id: String = newId(),
    val name: String = "我的课表",
    val startDate: String = LocalDate.now().weekBase().toString(),
    val weekCount: Int = 20,
    val firstDay: Int = 1,
    val periods: List<Period> = standardTimes(),
    val courses: List<Course> = emptyList(),
    val shifts: List<Shift> = emptyList(),
    val style: Style = Style()
) {
    fun anchor() = startDate.asDate().weekBase(firstDay)
    fun week(date: LocalDate) = Math.floorDiv(ChronoUnit.DAYS.between(anchor(), date).toInt(), 7) + 1
    fun date(week: Int, weekday: Int) = anchor().plusDays((week - 1L) * 7 + (weekday - firstDay + 7) % 7)
    fun inTerm(date: LocalDate) = week(date) in 1..weekCount
    fun newCourse(day: Int = 1, first: Int = 1, last: Int = first+1) = Course(
        weekday=day, first=first, last=last.coerceAtMost(periods.size),
        color=courses.map { it.group }.distinct().size % 8, weeks=(1..weekCount).toList()
    )
    fun dropCourses(ids: Set<String>) = copy(
        courses=courses.filterNot { it.id in ids },
        shifts=shifts.filterNot { it.slot in ids }
    )
}
enum class Cycle(val title: String) { ONCE("仅一次"), DAILY("每天"), WEEKLY("每周"), MONTHLY("每月"), YEARLY("每年") }
data class Agenda(
    val id: String = newId(),
    val title: String = "",
    val place: String = "",
    val note: String = "",
    val date: String = LocalDate.now().toString(),
    val allDay: Boolean = false,
    val start: Int = 720,
    val end: Int = 780,
    val repeat: Cycle = Cycle.ONCE,
    val advance: Int = -1,
    val done: List<String> = emptyList()
) {
    fun on(day: LocalDate): Boolean {
        val base = date.asDate()
        if (day < base) return false
        return when (repeat) {
            Cycle.ONCE -> day == base
            Cycle.DAILY -> true
            Cycle.WEEKLY -> day.dayOfWeek == base.dayOfWeek
            Cycle.MONTHLY -> day.dayOfMonth == base.dayOfMonth.coerceAtMost(day.lengthOfMonth())
            Cycle.YEARLY -> base.withYear(day.year) == day
        }
    }
    fun checkDate(day: LocalDate): Agenda {
        val key = day.toString()
        return copy(done=if (key in done) done - key else done + key)
    }
}
data class Preferences(
    val current: String = "",
    val dark: Int = 0,
    val remind: Boolean = false,
    val countdown: Boolean = false,
    val advance: Int = 20,
    val muteDates: List<String> = emptyList(),
    val endReminder: Boolean = false
)
data class Book(
    val terms: List<Term> = listOf(Term()),
    val agenda: List<Agenda> = emptyList(),
    val prefs: Preferences = Preferences(current=terms.first().id)
) {
    fun active() = terms.firstOrNull { it.id == prefs.current } ?: terms.first()
    fun withTerm(term: Term): Book {
        require(terms.any { it.id == term.id }) { "课表已不存在" }
        return copy(terms=terms.map { if (it.id == term.id) term else it })
    }
    fun addTerm(term: Term) = copy(terms=terms + term, prefs=prefs.copy(current=term.id))
    fun select(id: String) = copy(prefs=prefs.copy(current=id))
    fun remove(id: String): Book {
        val rest=terms.filterNot { it.id==id }
        require(rest.isNotEmpty()) { "至少保留一张课表" }
        return copy(terms=rest,prefs=if(prefs.current==id) prefs.copy(current=rest.first().id) else prefs)
    }
}

fun Book.checked(): Book {
    val safeId = Regex("[a-zA-Z0-9_-]{1,80}")
    require(terms.size in 1..60 && terms.map{it.id}.distinct().size==terms.size && terms.any { it.id == prefs.current }) { "课表标识无效" }
    require(prefs.advance in 0..1440 && prefs.dark in 0..2) { "提醒或显示设置不正确" }
    require(prefs.muteDates.size<=3000 && prefs.muteDates.all { parseDate(it)!=null })
    require(terms.sumOf { it.courses.size.toLong() } <= 6000)
    for (t in terms) {
        require(t.id.matches(safeId) && t.name.isNotBlank() && t.name.length<=60) { "课表名称或标识无效" }
        require(parseDate(t.startDate)!=null && t.firstDay in 1..7 && t.weekCount in 1..60) { "开学日期或周数无效" }
        require(t.periods.size in 1..60 && t.periods.all { it.start in 0..1438 && it.end in (it.start+1)..1439 } &&
            t.periods.zipWithNext().all { it.first.end<=it.second.start }) { "请按先后顺序设置每一节，时间不能重叠" }
        with(t.style) {
            require(paper.valid()) { "背景设置无效" }
            require(palette in 0..3 && cellHeight in 32..128 && font in 10..20 && radius in 0..32 &&
                sat in 0..2 && sun in 0..2 && opacity in 35..100 && wallpaper.matches(Regex("[a-zA-Z0-9_-]{0,80}"))) { "外观设置无效" }
        }
        val ids=t.courses.map{it.id}.toSet()
        require(ids.size==t.courses.size && t.courses.size<=1500 && t.shifts.size <= 600) { "课程重复或超出容量" }
        for(c in t.courses){
            require(c.id.matches(safeId) && c.group.matches(safeId))
            c.invalid(t)?.let { error("${c.name} · $it") }
        }
        require(t.courses.sumOf { it.weeks.size } <= 16000) { "单张课表课次过多" }
        for(s in t.shifts) {
            require(s.kind in ShiftKind.entries && (s.room?.length ?: 0)<=180 && s.slot.length<=80) { "调课数据无效" }
            require(parseDate(s.from)!=null && t.inTerm(s.from.asDate())) { "原日期不在学期内" }
            require(parseDate(s.to)!=null && t.inTerm(s.to.asDate())) { "目标日期不在学期内" }
            require(s.first==0 && s.last==0 || s.first in 1..t.periods.size && s.last in s.first..t.periods.size) { "调课节次已超出作息范围" }
            if(s.customStart!=null || s.customEnd!=null) {
                require(s.kind==ShiftKind.SINGLE && s.customStart!=null && s.customEnd!=null &&
                    s.customStart in 0..1438 && s.customEnd in (s.customStart+1)..1439 &&
                    t.courses.any { it.id==s.slot && s.originalWeek in it.weeks }) { "单次时间或原课无效" }
            }
            if(s.kind==ShiftKind.SINGLE || s.kind==ShiftKind.CANCEL_ONE) require(s.slot in ids && s.originalWeek in 1..t.weekCount) { "调课记录不完整" }
        }
    }
    require(agenda.size<=5000 && agenda.map {it.id}.distinct().size==agenda.size)
    for(a in agenda) {
        require(a.id.matches(safeId) && a.title.isNotBlank() && a.title.length<=120 && a.note.length<=4096 && a.place.length<=180) { "请检查日程名称和内容" }
        require(parseDate(a.date)!=null && a.done.size<=12000 && a.done.all { parseDate(it)!=null } && a.repeat in Cycle.entries) { "日程日期不正确" }
        require(a.start in 0..1438 && a.end in (a.start+1)..1439 && a.advance in -1..1440) { "请检查日程起止时间和提醒" }
    }
    return this
}
