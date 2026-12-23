package app.qingke.timetable.exchange

import app.qingke.timetable.core.*
import kotlin.math.*

data class Word(val text:String,val left:Float,val top:Float,val right:Float,val bottom:Float) {
    val x get()=(left+right)/2
    val y get()=(top+bottom)/2
}
data class Grid(val cols:Int=5,val rows:Int=8,val firstDay:Int=1,val firstPeriod:Int=1)
fun recognizeGrid(words:List<Word>,grid:Grid,t:Term):List<Draft>{
    val drafts=mutableListOf<Draft>()
    val periodRegex=Regex("""(?:第)?(\d{1,2})(?:[-~至一—–](\d{1,2}))?节""")
    val weeksRegex=Regex("""(?:第)?((?:\d{1,2}(?:[-~至一—–]\d{1,2})?[,，、]?)+)周(?:[（(]?([单双])[周）)]*)?""")
    val possible=Regex("""^\d{1,2}[-~至一—–]\d{1,2}[Jj]?$""")
    val teacher=Regex("""(?:老师|教师|任课教师|主讲)[:：]?\s*([^\s,，;；]+)""")
    val room=Regex("""(?:地点|教室|上课地点|场地|@|＠)[:：]?\s*([^\s,，;；]+)""")
    val header=Regex("""^(星期|周)?[一二三四五六日天]$""")
    val location=Regex("""(?:[\p{L}A-Za-z0-9-]*(?:楼|室|场|馆|机房|校区)[\p{L}A-Za-z0-9-]*|[A-Za-z]?-?\d{3,4}[A-Za-z]?)""")
    for(col in 0 until grid.cols){
        val hits=words.filter{(it.x*grid.cols).toInt()==col && !header.matches(it.text.trim()) && it.text.isNotBlank()}.sortedBy{it.y}
        val cells=mutableListOf<MutableList<Word>>()
        for(w in hits){
            val prev=cells.lastOrNull()
            val gap=if(prev==null)0f else (w.top-prev.last().bottom)*grid.rows
            val marker=prev?.any{weeksRegex.containsMatchIn(it.text)||periodRegex.containsMatchIn(it.text)}==true
            val meta=possible.matches(w.text.trim())||teacher.containsMatchIn(w.text)||room.containsMatchIn(w.text)||weeksRegex.containsMatchIn(w.text)||periodRegex.containsMatchIn(w.text)||location.matches(w.text)||w.text.endsWith("老师")
            val newRow=prev!=null && floor(w.y*grid.rows)>floor(prev.first().y*grid.rows)
            if(prev==null || gap>.65f || gap>.23f && newRow && !meta || marker && !meta || newRow && !meta && prev.size>=2)cells.add(mutableListOf())
            cells.last().add(w)
        }
        for(cell in cells){
            val parts=cell.map{it.text.trim().replace('：',':')}
            val text=parts.joinToString(" ")
            val compact=parts.joinToString("|"){it.replace(" ","")}
            val pm=periodRegex.find(compact)
            val wm=weeksRegex.find(compact)
            val guessed=parts.lastOrNull{possible.matches(it)}?.trimEnd('J','j')?.replace('一','-')
            val weeks=if(wm==null)parseWeeks(guessed.orEmpty(),t.weekCount) else parseWeeks(wm.groupValues[1].replace('一','-')+wm.groupValues[2],t.weekCount)
            val d=(grid.firstDay-1+col)%7+1
            val a=pm?.groupValues?.get(1)?.toIntOrNull()?:((cell.first().y*grid.rows).toInt()+grid.firstPeriod)
            val z=pm?.groupValues?.get(2)?.toIntOrNull()?:if(pm!=null)a else max(a,(cell.last().y*grid.rows).toInt()+grid.firstPeriod)
            val where=room.find(text)?.groupValues?.get(1)?:parts.firstOrNull{location.matches(it)}.orEmpty()
            val who=parts.firstOrNull{it.endsWith("老师") && !it.startsWith("老师")}?:teacher.find(text)?.groupValues?.get(1).orEmpty()
            val name=parts.firstOrNull{it!=where && it!=who && !teacher.containsMatchIn(it) && !room.containsMatchIn(it) &&
                !periodRegex.containsMatchIn(it) && !weeksRegex.containsMatchIn(it) && !it.matches(Regex("""[\d:：.-]+"""))}.orEmpty()
            val warnings=buildList{
                if(weeks.isEmpty())add("未读出周次，请选择") else if(wm==null)add("数字范围疑似周次，请核对")
                if(pm==null)add("节次按位置估算")
                if(cell.any{(it.right-it.left)*grid.cols>1.08f})add("文字可能跨列")
                if(name.isEmpty())add("请核对课程名")
                if(who==""||where=="")add("请核对教师和地点")
            }
            val c=Course(name=name,teacher=who,room=where,weekday=d,first=a,last=z,weeks=weeks,color=drafts.size%12)
            drafts+=Draft(c,"${dayName(d)} · 第 $a 节附近",c.invalid(t).orEmpty(),(warnings+text.take(180)).joinToString(" · "))
        }
    }
    return drafts
}
