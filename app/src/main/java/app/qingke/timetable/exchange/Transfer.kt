package app.qingke.timetable.exchange

import app.qingke.timetable.core.*
import app.qingke.timetable.data.json
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

object Transfer {
    private fun wrap(kind:String,value:Any):ByteArray {
        val root=JsonObject()
        root.addProperty("format","qingke")
        val extended=when(value){
            is Book -> value.terms.any{it.needsExtendedFormat()}
            is Term -> value.needsExtendedFormat()
            else -> false
        }
        root.addProperty("version",if(extended)2 else 1)
        if(extended)root.addProperty("features","lessonOverrides")
        root.addProperty("kind",kind)
        root.add("data",json.toJsonTree(value))
        return json.toJson(root).toByteArray().also{require(it.size<=16_000_000){"数据超过 16 MB，请减少课表内容"}}
    }
    fun backup(book:Book)=wrap("backup",book.checked().copy(terms=book.terms.map{it.copy(style=it.style.copy(wallpaper=""))}))
    fun share(t:Term)=wrap("table",t.copy(style=Style(),courses=t.courses.map{it.copy(note="",instanceNotes=emptyMap(),category="",credit="")}))
    private fun body(bytes:ByteArray,kind:String):JsonObject {
        require(bytes.size in 1..16_000_000){"文件为空或过大"}
        val root=json.fromJson(bytes.decodeToString(throwOnInvalidSequence=true),JsonObject::class.java)
        require(root.get("format")?.asString=="qingke"){"请选择晴课文件"}
        val version=root.get("version")?.toString()
        require(version=="1" || version=="2" && root.get("features")?.asString=="lessonOverrides"){"暂不支持该版本，请更新晴课"}
        require(root.get("kind")?.asString==kind){if(kind=="table")"请选择课表分享文件" else "请选择个人备份"}
        return root.getAsJsonObject("data")
    }
    private fun fields(t:JsonObject){
        require(listOf("name","id","startDate","weekCount","periods","shifts","courses","style").all{t.has(it)}){"课表结构不完整"}
        t["courses"].asJsonArray.forEach{row->
            require(listOf("id","name","weeks","weekday","first","last").all{row.asJsonObject.has(it)}){"课程字段不完整"}
        }
    }
    fun restore(bytes:ByteArray):Book{
        val data=body(bytes,"backup")
        require(data.has("terms")&&data.has("prefs")&&data.has("agenda")){"备份缺少必要内容"}
        data["terms"].asJsonArray.forEach{fields(it.asJsonObject)}
        val book=json.fromJson(data,Book::class.java).checked()
        return book.copy(terms=book.terms.map{it.copy(style=it.style.copy(wallpaper=""))})
    }
    fun receive(bytes:ByteArray):Term {
        val data=body(bytes,"table")
        fields(data)
        val t=json.fromJson(data,Term::class.java)
        Book(listOf(t)).checked()
        val ids=t.courses.associate{it.id to newId()}
        val groups=t.courses.associate{it.group to newId()}
        return t.copy(id=newId(),style=Style(),courses=t.courses.map{it.copy(id=ids.getValue(it.id),group=groups.getValue(it.group),note="",instanceNotes=emptyMap(),category="",credit="")},
            shifts=t.shifts.map{it.copy(slot=ids[it.slot].orEmpty())})
    }
    fun calendar(t:Term,zone:ZoneId=ZoneId.systemDefault(),now:Instant=Instant.now()):ByteArray {
        val date=DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'",Locale.ROOT).withZone(ZoneOffset.UTC)
        val out=StringBuilder()
        fun line(value:String){
            var bytes=0
            value.codePoints().forEachOrdered{cp->
                val n=when{cp<128->1;cp<2048->2;cp<65536->3;else->4}
                if(bytes+n>75){out.append("\r\n ");bytes=1}
                out.appendCodePoint(cp);bytes+=n
            }
            out.append("\r\n")
        }
        fun escape(s:String)=s.replace("\\","\\\\").replace("\r\n","\n").replace('\r','\n').replace("\n","\\n").replace(",","\\,").replace(";","\\;")
        line("BEGIN:VCALENDAR");line("VERSION:2.0");line("PRODID:-//QingKe//Timetable 1//ZH");line("CALSCALE:GREGORIAN")
        for(l in t.lessons()){
            line("BEGIN:VEVENT")
            line("UID:${t.id}-${l.course.id}-${l.sourceWeek}@qingke.local")
            line("DTSTAMP:${date.format(now)}")
            line("DTSTART:${date.format(l.start(t).atZone(zone).toInstant())}")
            line("DTEND:${date.format(l.end(t).atZone(zone).toInstant())}")
            line("SUMMARY:${escape(l.course.name)}")
            line("LOCATION:${escape(l.course.room)}")
            if(l.course.teacher.isNotBlank())line("DESCRIPTION:${escape(l.course.teacher)}")
            line("END:VEVENT")
        }
        line("END:VCALENDAR")
        return out.toString().toByteArray()
    }
}
