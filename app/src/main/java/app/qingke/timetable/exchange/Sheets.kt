package app.qingke.timetable.exchange

import app.qingke.timetable.core.*
import java.util.zip.ZipInputStream
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import javax.xml.parsers.SAXParserFactory
import kotlin.math.roundToInt

enum class ColumnKey(val title:String,vararg val aliases:String){
    NAME("课程名称","课程名","课程","名称","科目","name","coursename","科目名称"),
    DAY("星期","星期几","周几","weekday","day","上课星期","上课日"),
    WEEKS("周次","周数","上课周次","weeks","周数(用英文逗号隔开)","教学周","上课周"),
    PERIOD("节次","上课节次","上课节数","课节","period"),
    FIRST("开始节数","开始节次","开始节","起始节","起始节次","first","start"),
    LAST("结束节数","结束节次","结束节","last","end"),
    TEACHER("老师","教师","教师姓名","任课教师","授课教师","teacher"),
    ROOM("地点","上课地点","教室","上课教室","room","location","教学地点"),
    BEGIN("开始时间","上课时间","starttime"),
    END("结束时间","下课时间","endtime"),
    NOTE("备注","note"), CREDIT("学分"), GROUP("分组")
}
fun detectColumns(values:List<String>):Map<ColumnKey,Int>{
    val result=mutableMapOf<ColumnKey,Int>()
    values.forEachIndexed{i,v->
        val name=v.trim().lowercase().replace(" ","")
        ColumnKey.entries.find{name==it.title || name in it.aliases}?.let{result.putIfAbsent(it,i)}
    }
    return result
}
private val dayHeading=Regex("""(?:星期|周|礼拜)[一二三四五六日天]""")
data class Sheet(val name:String,val lines:List<Pair<Int,List<String>>>,val strict:Boolean=true,
    val spans:Map<Pair<Int,Int>,Int> = emptyMap()){
    fun gridAt(i:Int)=lines[i].second.count{dayHeading.containsMatchIn(it)}>=3
    val header:Int=(0 until lines.lastIndex).take(25).maxByOrNull{if(gridAt(it))20 else detectColumns(lines[it].second).size}?:0

    fun drafts(t:Term,h:Int,map:Map<ColumnKey,Int>,grid:Boolean):List<Draft>{
        require(h in lines.indices && h<lines.lastIndex){"请选择包含课程数据的表头行"}
        if(grid){
            val width=lines[h].second.size
            require(width<=30 && lines.size-h<=200){"周课表最多 30 列、200 行，请先移除多余内容"}
            val until=IntArray(width)
            val table=lines.drop(h).map{(n,values)->
                (0 until width).mapNotNull{col->
                    if(until[col]>=n)return@mapNotNull null
                    val span=spans[n to col]?:1
                    until[col]=n+span-1
                    Cell(values.getOrNull(col).orEmpty(),height=span)
                }
            }
            return schoolDrafts(t,Campus.ZF,listOf(table)).map{it.copy(source=it.source.replaceFirst("正方",name))}
        }
        val count=lines[h].second.size
        require(map.values.all{it in 0 until count} && map.values.distinct().size==map.size){"同一列只能对应一个字段"}
        require(ColumnKey.NAME in map && ColumnKey.DAY in map){"请指定课程名称和星期列"}
        require(ColumnKey.PERIOD in map || ColumnKey.FIRST in map || ColumnKey.BEGIN in map && ColumnKey.END in map){"请指定节次、开始节数或完整起止时间"}
        require(ColumnKey.PERIOD !in map || ColumnKey.FIRST !in map && ColumnKey.LAST !in map){"节次与分开的开始、结束节数只能选一种"}
        val titles=MutableList(count){""}
        map.forEach{(key,col)->titles[col]=key.title}
        val normalized=lines.drop(h+1).map{(n,row)->
            val values=row.toMutableList()
            if(!strict)while(values.size<count)values.add("")
            if(!strict)for(key in listOf(ColumnKey.BEGIN,ColumnKey.END)){
                val col=map[key]?:continue
                val value=values[col].toDoubleOrNull()?:continue
                if(value>=0 && value<1)values[col]=timeText((value*1440).roundToInt())
            }
            n to values.toList()
        }
        return csvRows(listOf(lines[h].first to titles)+normalized,t)
    }
}
fun readSheets(bytes:ByteArray):List<Sheet>{
    require(bytes.size in 1..5_000_000){"请使用 5 MB 以内的非空表格"}
    if(bytes[0]==0xd0.toByte())error("旧版 XLS 请另存为 XLSX 或 CSV")
    if(bytes.size<4 || bytes[0]!=80.toByte() || bytes[1]!=75.toByte() || bytes[2]!=3.toByte()){
        val lines=records(decode(bytes))
        require(lines.size>=2){"请包含列名和至少一行课程"}
        return listOf(Sheet("文本表格",lines))
    }
    return Workbook().load(bytes)
}

private class Workbook {
    private val files=mutableMapOf<String,ByteArray>()
    private val strings=mutableListOf<String>()
    private var cells=0
    private var characters=0
    fun load(bytes:ByteArray):List<Sheet>{
        var total=0
        var entries=0
        ZipInputStream(bytes.inputStream()).use{zip->
            val buffer=ByteArray(8192)
            while(true){
                val entry=zip.nextEntry?:break
                require(++entries<=400){"工作簿内容过多"}
                val keep=entry.name.matches(Regex("""xl/(?:sharedStrings\.xml|workbook\.xml|_rels/workbook\.xml\.rels|worksheets/sheet\d+\.xml)"""))
                val out=java.io.ByteArrayOutputStream()
                while(true){
                    val n=zip.read(buffer)
                    if(n<0)break
                    total+=n
                    require(total<=16_000_000){"工作簿解压后超过 16 MB，请精简后导入"}
                    if(keep)out.write(buffer,0,n)
                }
                if(keep)files[entry.name]=out.toByteArray()
            }
        }
        require("xl/workbook.xml" in files){"不是可读取的 XLSX 工作簿"}
        val paths=mutableMapOf<String,String>()
        val sheets=mutableListOf<Pair<String,String>>()
        parse("xl/_rels/workbook.xml.rels",{tag,a->
            if(tag=="Relationship"){
                val to=a.getValue("Target").orEmpty().removePrefix("/").removePrefix("xl/")
                if(to.matches(Regex("""worksheets/sheet\d+\.xml""")))paths[a.getValue("Id")]="xl/$to"
            }
        })
        parse("xl/workbook.xml",{tag,a->
            if(tag=="sheet" && a.getValue("state") !in listOf("hidden","veryHidden")){
                val path=paths[a.getValue("r:id")]?:return@parse
                require(sheets.size<20){"请保留不超过 20 张工作表"}
                sheets+=a.getValue("name").orEmpty().take(100) to path
            }
        })
        var text=StringBuilder()
        parse("xl/sharedStrings.xml",{tag,_-> if(tag=="si")text=StringBuilder()},{tag,value->
            if(tag=="t")text.append(value)
            if(tag=="si"){
                require(strings.size<40000 && text.length<=16000){"共享文本过多或过长"}
                strings+=text.toString()
            }
        })
        val result=sheets.map{(name,path)->sheet(name,path)}.filter{it.lines.size>=2}
        require(result.isNotEmpty()){"没有带表头和课程的可见工作表，请另存为 CSV 后重试"}
        return result
    }
    private fun sheet(name:String,path:String):Sheet{
        val rows=mutableListOf<Pair<Int,List<String>>>()
        val spans=mutableMapOf<Pair<Int,Int>,Int>()
        var row=mutableListOf<String>()
        var line=0
        var index=0
        var type=""
        var text=StringBuilder()
        fun column(s:String):Int=s.takeWhile{it in 'A'..'Z'}.take(4).fold(0){v,ch->v*26+(ch-'A'+1)}-1
        parse(path,{tag,a->
            when(tag){
                "row"->{line=a.getValue("r")?.toIntOrNull()?:line+1;row=mutableListOf()}
                "c"->{
                    require(++cells<=60000){"工作簿单元格过多"}
                    text=StringBuilder()
                    type=a.getValue("t").orEmpty()
                    index=a.getValue("r")?.let{column(it)}?:row.size
                }
                "mergeCell"->{
                    val parts=a.getValue("ref").orEmpty().split(":")
                    if(parts.size==2 && column(parts.first())==column(parts.last())){
                        val start=parts.first().dropWhile{it.isLetter()}.toIntOrNull()?:return@parse
                        val end=parts.last().dropWhile{it.isLetter()}.toIntOrNull()?:return@parse
                        if(end-start in 1..59)spans[start to column(parts.first())]=end-start+1
                    }
                }
            }
        },{tag,v->
            when(tag){
                "v","t"->text.append(v)
                "c"->{
                    val value=when(type){
                        "s"->strings.getOrNull(text.toString().toIntOrNull()?:-1)?:error("共享文本索引无效")
                        "n",""->text.toString().removeSuffix(".0")
                        else->text.toString()
                    }.trim()
                    if(value.isNotEmpty()){
                        require(index in 0..99){"工作表超过 100 列"}
                        characters+=value.length
                        require(value.length<=16000 && characters<=4_000_000){"工作簿文本过长"}
                        while(row.size<=index)row.add("")
                        row[index]=value
                    }
                }
                "row"->if(row.isNotEmpty()){
                    require(rows.size<1501 && line in 1..1048576){"工作表最多 1500 条课程"}
                    rows+=line to row
                }
            }
        })
        return Sheet(name,rows,false,spans)
    }
    private fun parse(path:String,open:(String,Attributes)->Unit,close:(String,String)->Unit={_,_->}){
        val bytes=files[path]?:return
        val xml=bytes.decodeToString(throwOnInvalidSequence=true)
        require('\u0000' !in xml && !xml.contains("<!DOCTYPE",true) && !xml.contains("<!ENTITY",true)){"不支持此工作簿的 XML 声明"}
        val reader=SAXParserFactory.newInstance().newSAXParser().xmlReader
        val handler=object:DefaultHandler(){
            var depth=0
            val value=StringBuilder()
            override fun resolveEntity(publicId:String?,systemId:String?)=throw org.xml.sax.SAXException("禁止外部引用")
            override fun startElement(uri:String?,local:String?,raw:String,a:Attributes){
                require(++depth<=64){"文件结构过深"}
                value.setLength(0)
                open(raw.substringAfter(':'),a)
            }
            override fun characters(ch:CharArray,start:Int,length:Int){value.append(ch,start,length)}
            override fun endElement(uri:String?,local:String?,raw:String){
                depth--
                val tag=raw.substringAfter(':')
                close(tag,if(tag=="t" || tag=="v")value.toString() else "")
                value.setLength(0)
            }
        }
        reader.contentHandler=handler
        reader.entityResolver=handler
        reader.parse(org.xml.sax.InputSource(xml.removePrefix("\uFEFF").reader()))
    }
}
