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
    doc.select("script,style,input,textarea,select,button,[hidden],[aria-hidden=true]").remove()
    doc.select("[style]").filter{it.attr("style").lowercase().replace(" ","").let{style->
        "display:none" in style || "visibility:hidden" in style
    }}.forEach{it.remove()}
    // Explicit breaks separate lessons. Layout wrappers and source indentation should not.
    doc.select("td br").filter{br->
        generateSequence(br.previousSibling()){it.previousSibling()}
            .firstOrNull{it !is org.jsoup.nodes.TextNode || !it.isBlank}?.nodeName()=="br"
    }.forEach{it.before("<br>-----")}
    doc.select("td .timetable_con + .timetable_con,td .kbcontent + .kbcontent")
        .forEach{it.before("<br>-----<br>")}
    doc.select("td div,td p,td li").forEach{it.before("<br>");it.after("<br>")}
    doc.select("td [title]").forEach{node->
        val key=node.attr("title").trim().trimEnd('：',':')
        if(key in listOf("任课教师","教师","老师","上课地点","教室","教学地点","上课教室","周次","节次")
            && node.text().isNotBlank() && !node.text().startsWith(key))node.before("<br>$key：")
    }
    doc.select("hr").forEach{it.before("<br>-----<br>")}
    return doc.select("table").filter{it.select("table").size<=1}.take(25).map{table->
        table.select("tr").take(200).map{tr->tr.children().filter{it.tagName() in listOf("td","th")}.take(30).map{td->
            Cell(td.wholeText().trim().replace(Regex("""\n\s*\n"""),"\n").take(2400),td.attr("colspan").toIntOrNull()?:1,td.attr("rowspan").toIntOrNull()?:1)
        }}
    }
}
fun schoolDrafts(t:Term,vendor:Campus,tables:List<GridTable>):List<Draft>{
    val out=mutableListOf<Draft>()
    val wk=Regex("""(?:第)?(\d{1,2}(?:-\d{1,2})?(?:[,，、]\d{1,2}(?:-\d{1,2})?)*)周(?:[（(]?([单双])[周）)]*)?""")
    val pr=Regex("""(?:第|\[)?(\d{1,2})(?:[-,，、](\d{1,2}))?]?节""")
    val header=Regex("""^(?:星期|周|礼拜)\s*([一二三四五六日天1-7])""")
    fun emit(text:String,d:Int,a:Int,z:Int,label:String){
        val normalized=text.replace('\u00a0',' ').replace(Regex("[~～至—–－]"),"-")
            .replace(Regex("""(?<=\d)\s*([-，、,])\s*(?=\d)"""),"$1")
            .replace(Regex("""(\d)\s*[（(]([单双]?)周[）)]"""),"$1周$2")
            .replace(Regex("""(\d)\s+周"""),"$1周")
        val lines=normalized.lines().map{it.trim()}.filter{it.isNotEmpty()}
        if(lines.isEmpty() || text.trim() in listOf("无","-","/","休息","空"))return
        val body=lines.joinToString(" ")
        fun labelled(keys:String)=Regex("(?:$keys)\\s*[:：]\\s*([^\\s;；]+)").find(body)?.groupValues?.get(1).orEmpty()
        val period=pr.find(body)?:pr.find(labelled("节次|上课节次")+"节")
        val first=period?.groupValues?.get(1)?.toIntOrNull()?:a
        val last=period?.groupValues?.get(2)?.toIntOrNull()?:if(period!=null)first else z
        val spans=wk.findAll(body).toList()
        val groups=spans.map{m->
            val parity=m.groupValues[2]
            val weeks=parseWeeks(m.groupValues[1],t.weekCount)
            weeks.filter{parity.isEmpty() || it%2==if(parity=="单")1 else 0}
        }
        val weeks=when{
            groups.isEmpty()->parseWeeks(labelled("周次|上课周数|教学周"),t.weekCount)
            groups.any{it.isEmpty()}->emptyList()
            else->groups.flatten().distinct().sorted()
        }
        val title=labelled("课程名称|课程名|课程").ifBlank{
            lines.first().substringBefore("【").substringBefore("★").substringBefore("教师：")
                .replace(Regex("""\s*[\[（(]?(?:第)?\d{1,2}(?:-\d{1,2})?(?:周|节).*"""),"").trim()
        }
        val extras=lines.drop(1).filter{!wk.containsMatchIn(it) && !pr.containsMatchIn(it) && !it.contains("：") && !it.contains(":")}
        val teacher=labelled("任课教师|授课教师|教师|老师|主讲").ifBlank{extras.firstOrNull{it.endsWith("老师")}?:if(extras.size>=2)extras.first() else ""}
        val room=labelled("上课地点|教学地点|上课教室|地点|教室").ifBlank{extras.lastOrNull{it!=teacher}.orEmpty()}
        val c=Course(name=title,weekday=d,first=first,last=last,weeks=weeks,room=room,teacher=teacher,color=out.size%12)
        out+=Draft(c,"${vendor.title} · $label",c.invalid(t).orEmpty(),body.take(240))
        require(out.size<=1500){"课程行过多"}
    }
    for(table in tables.take(25)){
        val list=schoolList(t,table,vendor)
        if(list!=null){
            out+=list
            require(out.size<=1500){"课程行过多"}
            continue
        }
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
                val text=cell.text
                for(piece in text.split(vendor.separators)){
                    emit(piece,day,start,maxOf(last,start+cell.height.coerceIn(1,60)-1),"${dayName(day)} 第 $start 节")
                }
            }
        }
    }
    require(out.isNotEmpty()){"没有找到带星期列或节次的课程表。请确认学期并展开完整课表，或改用截图和 CSV。"}
    return out
}

/** A few portals export a row per course instead of a week grid. Do not infer missing columns. */
private fun schoolList(term:Term,table:GridTable,vendor:Campus):List<Draft>?{
    for((index,row) in table.take(6).withIndex()){
        val names=row.map{it.text.replace(Regex("\\s+"),"")}
        fun col(vararg keys:String)=names.indexOfFirst{it in keys}
        val title=col("课程名称","课程名","课程")
        val day=col("星期","星期几","周几","上课星期")
        val slot=col("节次","上课节次","节次范围")
        val week=col("上课周次","周次","教学周","周数","起止周")
        if(minOf(title,day,slot,week)<0)continue
        val who=col("任课教师","教师","教师姓名","授课教师","老师")
        val where=col("上课地点","地点","教室","教学地点","上课教室","教室名称")
        return table.drop(index+1).take(200).mapIndexedNotNull{n,line->
            fun field(i:Int)=line.getOrNull(i)?.text?.trim().orEmpty()
            if(field(title).isBlank() || field(title)==names[title])return@mapIndexedNotNull null
            val hours=field(slot).replace(Regex("""[第节\[\]\s]"""),"")
            val part=Regex("""(\d{1,2})(?:[-~至—–,，、](\d{1,2}))?""").matchEntire(hours)
            val first=part?.groupValues?.get(1)?.toIntOrNull()?:0
            val last=part?.groupValues?.get(2)?.toIntOrNull()?:first
            val c=Course(name=field(title),teacher=field(who),room=field(where),weekday=parseDay(field(day)),
                first=first,last=last,weeks=parseWeeks(field(week),term.weekCount),color=n%12)
            Draft(c,"${vendor.title} · 第 ${index+n+2} 行",c.invalid(term).orEmpty(),
                listOf(field(title),field(day),hours,field(week)).joinToString(" · ").take(240))
        }
    }
    return null
}
