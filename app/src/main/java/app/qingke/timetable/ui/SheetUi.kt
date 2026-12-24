package app.qingke.timetable.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.qingke.timetable.core.*


import app.qingke.timetable.exchange.*
import kotlinx.coroutines.*

class MatchSheet(val term:Term,val sheets:List<Sheet>,val source:String):Page{
    var index by mutableIntStateOf(0)
    var header by mutableIntStateOf(sheets[0].header)
    var grid by mutableStateOf(sheets[0].gridAt(header))
    var mapping by mutableStateOf(detectColumns(sheets[0].lines[header].second))
    fun choose(i:Int,h:Int){
        index=i
        header=h
        grid=sheets[i].gridAt(h)
        mapping=detectColumns(sheets[i].lines[h].second)
    }
}

@Composable private fun PickLine(title:String,labels:List<String>,chosen:Int,select:(Int)->Unit){
    var open by remember{mutableStateOf(false)}
    Box {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable{open=true}.padding(horizontal=8.dp,vertical=6.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Text(title,fontSize=15.sp,fontWeight=FontWeight.Medium)
            Text(labels.getOrElse(chosen){"未选择"},Modifier.weight(1f),textAlign=TextAlign.End,
                color=brand,fontSize=14.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
            Glyph(Mark.Down,tint=muted,size=15)
        }
        DropdownMenu(open,{open=false},modifier=Modifier.heightIn(max=350.dp)){
            labels.forEachIndexed{i,value->
                DropdownMenuItem(text={Text(value,maxLines=2,overflow=TextOverflow.Ellipsis,color=if(i==chosen)brand else colors.onSurface)},
                    trailingIcon={if(i==chosen)Glyph(Mark.Check,tint=brand,size=18)},onClick={open=false;select(i)})
            }
        }
    }
}

@Composable fun MatchScreen(b:Board,p:MatchSheet){
    val sheet=p.sheets[p.index]
    val h=p.header
    val headers=sheet.lines[h].second
    val labels=remember(sheet,h){listOf("未选择")+headers.mapIndexed{i,key->
        val sample=sheet.lines.getOrNull(h+1)?.second?.getOrNull(i).orEmpty()
        "${i+1}. ${key.take(30).ifBlank{"空列"}}"+if(sample.isNotBlank())" · ${sample.take(22)}" else ""
    }}
    val mapping=p.mapping
    var more by remember(sheet,h){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    var busy by remember{mutableStateOf(false)}
    var error by remember(sheet,h,mapping,p.grid){mutableStateOf("")}
    Column(Modifier.fillMaxSize().background(colors.background)){
        Header("核对表格","${p.source}  →  ${p.term.name}",b::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=6.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)){
            Panel(pad=10){
                if(p.sheets.size>1)PickLine("工作表",p.sheets.map{it.name},p.index){p.choose(it,p.sheets[it].header)}
                PickLine("表头行",sheet.lines.dropLast(1).take(25).map{(line,v)->"第 $line 行 · "+v.filter{it.isNotBlank()}.take(4).joinToString(" / ").take(48)},h){
                    p.choose(p.index,it)
                }
                Options(listOf("课程列表","周课表网格"),if(p.grid)1 else 0){p.grid=it==1}
            }
            if(p.grid){
                Panel("按星期列识别"){
                    Text(headers.joinToString("  ").take(180),fontSize=15.sp)
                    Hint("表头需要至少三个星期列。请核对左侧节次、合并单元格与课内周次，未读出的信息可在下一步修正。")
                }
            }else{
                Panel("字段匹配",12){
                    Hint("右侧显示列名与首行样例。轻点可调整，未选择的字段不会导入。")
                    Column{
                        ColumnKey.entries.forEach{key->
                            if(key.ordinal<=ColumnKey.ROOM.ordinal || key in mapping || more){
                                PickLine(key.title,labels,(mapping[key]?:-1)+1){n->
                                    p.mapping=if(n==0)mapping-key else mapping+ (key to n-1)
                                }
                                HorizontalDivider(color=colors.outlineVariant,thickness=.5.dp)
                            }
                        }
                        TextButton(onClick={more=!more}){Text(if(more)"收起可选字段" else "更多字段 · 时间、学分和备注")}
                    }
                    if(ColumnKey.WEEKS !in mapping)Hint("未指定周次，可在预览中批量补填。")
                }
            }
        }
        if(error.isNotEmpty())Text(error,Modifier.padding(horizontal=18.dp),fontSize=14.sp,color=colors.error)
        Button(onClick={
            val grid=p.grid
            scope.launch{
                busy=true
                try{
                    val rows=withContext(Dispatchers.Default){sheet.drafts(p.term,h,mapping,grid)}
                    b.open(Preview(p.term,rows,sheet.name))
                }catch(e:CancellationException){throw e}
                catch(e:Exception){error=e.message?.take(130)?:"请检查表格"}
                finally{busy=false}
            }
        },enabled=!busy,modifier=Modifier.fillMaxWidth().padding(14.dp).heightIn(min=50.dp)){
            Text(if(busy)"正在读取…" else "预览导入结果",fontWeight=FontWeight.SemiBold)
        }
    }
}
