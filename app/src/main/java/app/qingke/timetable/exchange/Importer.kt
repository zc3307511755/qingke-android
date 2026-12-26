package app.qingke.timetable.exchange

import app.qingke.timetable.core.*
import java.nio.ByteBuffer
import java.nio.charset.Charset

data class Draft(val course:Course,val source:String,val issue:String="",val review:String="")
data class ImportRow(val draft:Draft,val problem:String="",val duplicate:Int=0,val collision:Boolean=false,val fresh:Course?=null,val conflictWith:String="")
data class Report(val rows:List<ImportRow>,val result:Term) {
    val errors get()=rows.count{it.problem.isNotEmpty()}
    val added get()=rows.count{it.fresh!=null}
    val duplicates get()=rows.sumOf{it.duplicate}
    val conflicts get()=rows.count{it.collision}
    fun confirmed():Term {
        require(errors==0 && added>0){"请先修正错误或添加有效课程"}
        return result
    }
}
fun review(t:Term,drafts:List<Draft>,replace:Boolean):Report {
    require(drafts.size<=1500){"一次最多 1500 个时段"}
    val target=if(replace)t.copy(courses=emptyList(),shifts=emptyList()) else t
    val courses=target.courses.toMutableList()
    val ids=courses.mapTo(hashSetOf()){it.id}
    val processed=drafts.map{draft->
        val c=draft.course
        val error=draft.issue.ifBlank{c.invalid(t).orEmpty()}
        if(error!="")return@map ImportRow(draft,error)
        val seen=courses.asSequence().filter{it.name==c.name && it.teacher==c.teacher && it.room==c.room &&
            it.weekday==c.weekday && it.start(t)==c.start(t) && it.end(t)==c.end(t)}.flatMap{it.weeks}.toSet()
        val weeks=c.weeks.filterNot{it in seen}
        val fresh=if(weeks.isNotEmpty())c.copy(id=if(ids.add(c.id))c.id else newId(),weeks=weeks,instanceNotes=emptyMap(),
            group=courses.firstOrNull{it.name==c.name && it.teacher==c.teacher}?.group?:c.group) else null
        if(fresh!=null)courses+=fresh
        ImportRow(draft,duplicate=c.weeks.size-weeks.size,fresh=fresh)
    }
    require(courses.size<=1500 && courses.sumOf{it.weeks.size}<=16000){"课程过多，请分课表导入"}
    val result=target.copy(courses=courses)
    val conflicts=mutableMapOf<String,String>()
    var last:Lesson?=null
    for(item in result.lessons()){
        val previous=last
        if(previous!=null && previous.overlaps(item,t)){
            val date="${item.date.monthValue}月${item.date.dayOfMonth}日"
            conflicts.putIfAbsent(previous.course.id,"$date · ${item.course.name}")
            conflicts.putIfAbsent(item.course.id,"$date · ${previous.course.name}")
        }
        if(previous==null || previous.date!=item.date || item.course.end(t)>previous.course.end(t))last=item
    }
    return Report(processed.map{it.copy(collision=it.fresh?.id in conflicts,conflictWith=conflicts[it.fresh?.id].orEmpty())},result)
}

fun parseDay(value:String):Int {
    val day=value.trim().removePrefix("礼拜").removePrefix("星期").removePrefix("周").replace("天","日")
    return day.toIntOrNull()?: (weekdays.indexOf(day)+1)
}

fun parseWeeks(raw:String,max:Int):List<Int>{
    var text=raw.trim().replace(Regex("[\\s第周()（）{}\\[\\]]"),"").replace(Regex("[~至到—–－～]"),"-")
        .replace(Regex("[、，;；/]"),",")
    if(text in listOf("全","全部","每","单双"))return (1..max).toList()
    if(text=="单" || text=="双")text="1-$max$text"
    val result=sortedSetOf<Int>()
    for(segment in text.split(",")){
        val m=Regex("""(\d{1,2})(?:-(\d{1,2}))?([单双]?)""").matchEntire(segment)?:return emptyList()
        val first=m.groupValues[1].toInt()
        val last=m.groupValues[2].toIntOrNull()?:first
        if(first !in 1..max || last !in first..max)return emptyList()
        result+=(first..last).filter{when(m.groupValues[3]){"单"->it%2==1;"双"->it%2==0;else->true}}
    }
    return result.toList()
}
fun decode(bytes:ByteArray):String {
    require(bytes.size in 1..5_000_000){"请选择 5 MB 以内的非空文本"}
    val raw=runCatching { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString() }
        .getOrElse{Charset.forName("GB18030").newDecoder().decode(ByteBuffer.wrap(bytes)).toString()}
    return raw.removePrefix("\uFEFF").replace("\r\n","\n").replace('\r','\n')
}

internal fun records(input:String):List<Pair<Int,List<String>>>{
    val delimiter=if(input.lineSequence().take(20).any{'\t' in it})'\t' else ','
    val result=mutableListOf<Pair<Int,List<String>>>()
    val fields=mutableListOf<String>()
    val value=StringBuilder()
    var quote=false
    var closed=false
    var line=1
    var start=1
    var i=0
    val body=input+"\n"
    while(i<body.length){
        val ch=body[i++]
        if(ch=='\n')line++
        if(ch=='"'){
            when{
                quote && body.getOrNull(i)=='"'->{value.append('"');i++}
                quote->{closed=true;quote=false}
                value.isBlank() && !closed->{value.clear();quote=true}
                else->error("第 $start 行引号格式不正确")
            }
        }else if(!quote && (ch==delimiter || ch=='\n')){
            fields+=value.toString().trim();value.clear();closed=false
            require(fields.size<=100){"第 $start 行列数过多"}
            if(ch=='\n'){
                if(fields.any{it.isNotEmpty()}) result+=start to fields.toList()
                require(result.size<=1501){"一次最多导入 1500 行"}
                fields.clear();start=line
            }
        }else if(!closed)value.append(ch) else require(ch.isWhitespace()){"第 $start 行引号后应为分隔符"}
    }
    require(!quote){"第 $start 行引号未闭合"}
    return result
}
fun csv(input:String,t:Term):List<Draft>{
    return csvRows(records(input.removePrefix("\uFEFF")),t)
}
internal fun csvRows(rows:List<Pair<Int,List<String>>>,t:Term):List<Draft>{
    require(rows.size>=2){"CSV 需要标题和至少一行课程"}
    val headers=rows.first().second.map{it.lowercase().replace(" ","")}
    require(headers.any{it in listOf("课程名称","课程名","课程","名称","name")}){"没有课程名称列，请参照模板"}
    return rows.drop(1).mapIndexed { index,(line,values)->
        fun get(vararg names:String)=values.getOrNull(headers.indexOfFirst{it in names}).orEmpty()
        val name=get("课程名称","课程名","课程","名称","name")
        val day=parseDay(get("星期","星期几","周几","weekday","day"))
        val weeks=parseWeeks(get("周次","周数","上课周次","weeks","周数(用英文逗号隔开)"),t.weekCount)
        val times=get("节次","上课节次").replace("第","").replace("节","").split(Regex("[~–至-]"))
        val begin=get("开始时间","上课时间","starttime")
        val finish=get("结束时间","下课时间","endtime")
        val start=parseClock(begin)?:-1
        val end=parseClock(finish)?:-1
        val firstText=get("开始节数","开始节次","开始节","起始节","first","start").ifBlank{times.first()}
        val lastText=get("结束节数","结束节次","结束节","last","end").ifBlank{times.last()}
        val first=firstText.toIntOrNull()?:if(firstText.isBlank() && start>=0)t.periods.indexOfFirst{it.end>start}+1 else 0
        val last=lastText.toIntOrNull()?:if(lastText.isNotBlank())0 else if(end>start)t.periods.indexOfLast{it.start<end}+1 else first
        val c=Course(name=name,weekday=day,first=first,last=last,weeks=weeks,
            teacher=get("任课教师","老师","教师","教师姓名","teacher"),room=get("地点","上课地点","教室","room","location"),
            credit=get("学分"),note=get("备注","note"),category=get("分组"),customStart=start,customEnd=end,color=index%12)
        val error=when{
            values.size!=headers.size->"列数与标题不符，请核对逗号"
            begin+finish!="" && (start<0 || end<=start)->"起止时刻应为 HH:mm 且结束晚于开始"
            weeks.isEmpty()->"周次无效或超出学期"
            else->c.invalid(t).orEmpty()
        }
        Draft(c,"第 $line 行",error,if(error!="")values.joinToString(" · ").take(300) else "")
    }
}

fun Draft.canFill(t:Term)=course.weeks.isEmpty() &&
    (issue.isBlank() || issue=="周次无效或超出学期" || issue==course.invalid(t))
fun Draft.fillWeeks(t:Term,selection:List<Int>):Draft{
    if(!canFill(t))return this
    require(selection.isNotEmpty() && selection.all{it in 1..t.weekCount})
    val fixed=course.copy(weeks=selection.distinct().sorted())
    return copy(course=fixed,issue=fixed.invalid(t).orEmpty(),review="已手动补填周次 · "+review.removePrefix("未读出周次，请选择 · "))
}
