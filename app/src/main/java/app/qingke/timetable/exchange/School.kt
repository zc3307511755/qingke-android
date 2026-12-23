package app.qingke.timetable.exchange

import app.qingke.timetable.core.*
import org.jsoup.Jsoup
import java.net.URI

enum class Campus(val title:String,val school:String,val address:String,val separators:Regex){
    ZF("正方","沈阳工学院","https://jwglxt.situ.edu.cn/",Regex("""(?:\n\s*)?[-─]{4,}|\n\s*\n""")),
    QZ("强智","兰州财经大学","https://jwxt.lzufe.edu.cn/jsxsd/",Regex("""(?:\n\s*)?[-─=]{3,}|\n\s*\n""")),
    QG("青果","郑州工程技术学院","https://jwgl.zzut.edu.cn/zzgcjw/cas/login.action",Regex("""[◆★]|(?:\n\s*)?[-─]{3,}|\n\s*\n"""))
}
fun schoolUrl(input:String):URI {
    val uri=URI(input.trim())
    require(uri.scheme=="https" && uri.userInfo==null && uri.host?.lowercase()?.endsWith(".edu.cn")==true && uri.port in listOf(-1,443)){"请使用学校官方的 HTTPS 教育网地址"}
    return uri
}
data class Cell(val text:String,val span:Int=1,val height:Int=1)
typealias GridTable=List<List<Cell>>
fun fromHtml(html:String):List<GridTable>{
    val doc=Jsoup.parse(html)
    doc.select("script,style,form input,textarea,select,button,[hidden]").remove()
    doc.select("hr").forEach{it.before("<br>-----<br>")}
    return doc.select("table").filter{it.select("table").size<=1}.take(25).map{table->
        table.select("tr").take(200).map{tr->tr.children().filter{it.tagName() in listOf("td","th")}.take(30).map{td->
            Cell(td.wholeText().trim(),td.attr("colspan").toIntOrNull()?:1,td.attr("rowspan").toIntOrNull()?:1)
        }}
    }
}
fun schoolDrafts(t:Term,vendor:Campus,tables:List<GridTable>):List<Draft>{
    val out=mutableListOf<Draft>()
    val wk=Regex("""(?:第)?((?:\d{1,2}(?:[-~至—–]\d{1,2})?(?:[,，、])?)+)周(?:[（(]?([单双])[周）)]*)?""")
    val pr=Regex("""(?:第|\[)?(\d{1,2})(?:[-~至—–](\d{1,2}))?节""")
    val header=Regex("""(?:星期|周|礼拜)([一二三四五六日天])""")
    fun emit(text:String,d:Int,a:Int,z:Int,label:String){
        val lines=text.lines().map{it.trim()}.filter{it.isNotEmpty()}
        if(lines.isEmpty() || text.trim() in listOf("无","-","/","休息","空"))return
        val body=lines.joinToString(" ")
        val period=pr.find(body)
        val first=period?.groupValues?.get(1)?.toIntOrNull()?:a
        val last=period?.groupValues?.get(2)?.toIntOrNull()?:if(period!=null)first else z
        val weeks=wk.findAll(body).flatMap{parseWeeks(it.groupValues[1]+it.groupValues[2],t.weekCount)}.distinct().sorted().toList()
        fun field(keys:String)=Regex("(?:$keys)\\s*[:：]\\s*([^\\s;；]+)").find(body)?.groupValues?.get(1).orEmpty()
        val title=field("课程名称|课程名|课程").ifBlank{lines.first().substringBefore(" ").substringBefore("【").substringBefore("★").trim()}
        val extras=lines.drop(1).filter{!wk.containsMatchIn(it) && !pr.containsMatchIn(it) && !it.contains("：") && !it.contains(":")}
        val teacher=field("任课教师|教师|老师|主讲").ifBlank{extras.firstOrNull{it.endsWith("老师")}?:if(extras.size>=2)extras.first() else ""}
        val room=field("上课地点|教学地点|上课教室|地点|教室").ifBlank{extras.lastOrNull{it!=teacher}.orEmpty()}
        val c=Course(name=title,weekday=d,first=first,last=last,weeks=weeks,room=room,teacher=teacher,color=out.size%12)
        out+=Draft(c,"${vendor.title} · $label",c.invalid(t).orEmpty(),body.take(240))
        require(out.size<=1500){"课程行过多"}
    }
    for(table in tables.take(25)){
        val occupied=mutableMapOf<Int,Int>()
        var days=mapOf<Int,Int>()
        var previous=0
        for((i,row) in table.take(200).withIndex()){
            var col=0
            val cells=mutableMapOf<Int,Cell>()
            for(cell in row.take(30)){
                while((occupied[col]?:-1)>=i)col++
                val width=cell.span.coerceIn(1,14)
                cells[col]=cell
                repeat(width){occupied[col+it]=i+cell.height.coerceIn(1,60)-1}
                col+=width
            }
            val headings=cells.mapValues{header.find(it.value.text)?.groupValues?.get(1)?.let(::parseDay)?:0}.filterValues{it>0}
            if(headings.size>=3){days=headings;previous=0;continue}
            if(days.isEmpty())continue
            val lead=cells.filterKeys{it<days.keys.min()}.values.joinToString(" "){it.text}
            val num=pr.find(lead)?:Regex("""(?:^|\s)(\d{1,2})(?:[-至](\d{1,2}))?(?:\s|$)""").find(lead)
            val start=num?.groupValues?.get(1)?.toIntOrNull()?:previous+1
            val last=num?.groupValues?.get(2)?.toIntOrNull()?:start
            previous=last
            for((column,day)in days){
                val cell=cells[column]?:continue
                if(cell.span>1 || cell.text.isBlank())continue
                for(piece in cell.text.split(vendor.separators)){
                    emit(piece,day,start,maxOf(last,start+cell.height.coerceIn(1,60)-1),"${dayName(day)} 第 $start 节")
                }
            }
        }
    }
    require(out.any{it.course.weeks.isNotEmpty()}){"没有找到带星期列和周次的课表。请确认学期并展开完整课表，或改用截图和 CSV。"}
    return out
}
