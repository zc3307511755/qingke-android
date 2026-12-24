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
import java.time.LocalDate

@Composable fun Tables(b:Board,book:Book) {
    var confirm by remember { mutableStateOf<Term?>(null) }
    Form("课表管理",b::back) {
        book.terms.forEach { t ->
            val chosen=t==book.active()
            Panel {
                Row(Modifier.fillMaxWidth().clickable {
                    b.commit(after={b.home(t)}) { it.select(t.id) }
                },verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if(chosen)Text("正在使用",color=brand,fontSize=13.sp,fontWeight=FontWeight.Bold)
                        Text(t.name,fontWeight=FontWeight.Bold,fontSize=19.sp)
                        Hint("${t.startDate}  ·  ${t.weekCount} 周  ·  ${t.courses.size} 个时段")
                    }
                    Glyph(if(chosen)Mark.Check else Mark.Right,tint=if(chosen)brand else muted)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Chip("编辑"){ b.open(EditTerm(t)) }
                    Chip("复制"){ b.open(EditTerm(t.copy(id=newId(),name=t.name.take(55)+" 副本"),true)) }
                    if(book.terms.size>1)TextButton(onClick={confirm=t}) { Text("删除",color=colors.error) }
                }
            }
        }
        Button(onClick={ b.open(EditTerm(Term(name="新学期"),true)) },Modifier.fillMaxWidth().heightIn(min=50.dp)) { Text("新建课表") }
        OutlinedButton(onClick=b::example,Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("体验示例课表")}
        Hint("点击课表名称即可切换。只为正在使用的课表安排课前提醒，个人日程在所有课表中共享。")
    }
    confirm?.let { t ->
        Confirm("删除「${t.name}」？","将同时删除这张课表中的 ${t.courses.size} 个上课时段和调课记录。其他课表和个人日程会保留。",dismiss={confirm=null}) {
            b.remove("已删除课表",{ b.goWeek(it.active(),it.active().week(b.today)) }) { it.remove(t.id) }
        }
    }
}

@Composable fun TermEditor(b:Board,book:Book,page:EditTerm) {
    val initial=page.data
    var name by remember { mutableStateOf(initial.name) }
    var date by remember { mutableStateOf(initial.startDate.asDate()) }
    var length by remember { mutableStateOf(initial.weekCount.toString()) }
    var first by remember { mutableIntStateOf(initial.firstDay) }
    val weeks=length.toIntOrNull() ?: 0
    val valid=weeks in 1..60 && name.isNotBlank() && name.length<=60
    val target=initial.copy(name=name.trim(),startDate=date.toString(),weekCount=weeks,firstDay=first)
    val invalid=initial.courses.firstOrNull { c -> c.weeks.any { it>weeks } }
    val shiftRisk=initial.shifts.isNotEmpty() && target.anchor()!=initial.anchor()
    var confirm by remember { mutableStateOf(false) }
    fun save() {
        if(!valid){ b.say("请检查名称和学期周数");return }
        if(invalid!=null) { b.say("「${invalid.name}」超出新学期周数，请先调整课程");return }
        if(shiftRisk) { b.say("更改开学周之前，请先撤销原学期的调课记录");return }
        b.commit("学期已保存",{
            if(b.pages.getOrNull(b.pages.lastIndex-1)==Section.WELCOME){ b.goWeek(target,target.week(b.today));b.back() }
            else if(page.fresh || book.active().id==target.id)b.home(target)
            else b.back()
        }) { if(page.fresh)it.addTerm(target) else it.withTerm(target) }
    }
    Form(if(page.fresh)"新建课表" else "学期设置",b::back,{
        if(!page.fresh && target.anchor()!=initial.anchor() && initial.courses.isNotEmpty() && !shiftRisk)confirm=true else save()
    }) {
        Panel {
            Field("课表名称",name){name=it.take(60)}
            DateField("开学日期",date){date=it}
            Field("学期周数（1–60）",length,number=true){length=it.filter(Char::isDigit).take(2)}
            Text("每周首日",fontSize=15.sp)
            Options(weekdays,first-1){first=it+1}
        }
        Panel("日期预览") {
            if(valid) {
                Text("第 1 周    ${target.anchor()}  至  ${target.anchor().plusDays(6)}",fontSize=14.sp)
                Text("第 $weeks 周    ${target.anchor().plusWeeks(weeks-1L)}  至  ${target.anchor().plusWeeks(weeks-1L).plusDays(6)}",fontSize=14.sp)
                Hint("开学日期所在的整周计为第 1 周。设置每天的上课时间，请到「我的」中的「作息时间」。")
                if(invalid!=null)Hint("「${invalid.name}」有课程超出新周数，请先调整周次。",true)
                if(shiftRisk)Hint("请先撤销已有的调课记录，再调整学期起点。",true)
            } else Hint("请填写课表名称和 1 至 60 之间的周数。",true)
        }
    }
    if(confirm)Confirm("更新课程日期？","此表全部课程将按新的学期起点重新排课。个人日程的日期保持原样。","更新",{confirm=false}){ save() }
}

@Composable fun TimeEditor(b:Board,t:Term) {
    var periods by remember { mutableStateOf(t.periods) }
    var generate by remember { mutableStateOf(false) }
    val latest=maxOf(t.courses.maxOfOrNull { it.last } ?: 1,t.shifts.maxOfOrNull { it.last } ?: 1)
    val bad=periods.indices.firstOrNull { i-> periods[i].let { p -> p.end<=p.start || p.end>=1440 || i>0 && p.start<periods[i-1].end } }
    fun save() {
        when {
            bad!=null -> b.say("请检查第 ${bad+1} 节的时间")
            periods.size<latest -> b.say("有课程或调课用到第 ${latest} 节")
            else -> b.save(t.copy(periods=periods),"作息时间已更新")
        }
    }
    Form("作息时间",b::back,::save) {
        Panel {
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Chip(if(generate)"收起生成器" else "批量生成",generate){generate=!generate}
                Chip("恢复常用作息"){periods=standardTimes()}
            }
            if(generate)TimeGenerator(b){ periods=it;generate=false }
            Hint("可逐节点选开始和结束时间。节次之间的空档可留作午休和晚休，点击保存后生效。")
            if(bad!=null)Hint("第 ${bad+1} 节时间倒置或与上一节重叠。",true)
            if(periods.size<latest)Hint("当前排课用到第 $latest 节。",true)
        }
        Panel("每天 ${periods.size} 节") {
            periods.forEachIndexed { i,p ->
                fun update(q:Period){ periods=periods.toMutableList().also{it[i]=q} }
                if(i>0 && p.start-periods[i-1].end>=30)Hint("休息 ${p.start-periods[i-1].end} 分钟")
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("${i+1}",fontWeight=FontWeight.Bold,color=if(bad==i)colors.error else brand,modifier=Modifier.width(23.dp))
                    TimeChip(p.start,modifier=Modifier.weight(1f)){ update(p.copy(start=it)) }
                    Text("至",color=muted,fontSize=13.sp)
                    TimeChip(p.end,modifier=Modifier.weight(1f)){ update(p.copy(end=it)) }
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                TextButton(onClick={periods=periods.dropLast(1)},enabled=periods.size>1){Text("移除末节")}
                TextButton(onClick={
                    val start=periods.last().end+5
                    if(start>=1439)b.say("当天已无可用时间") else periods=periods+Period(start,minOf(start+45,1439))
                },enabled=periods.size<60){Text("增加一节")}
            }
        }
    }
}

@Composable private fun TimeGenerator(b:Board,apply:(List<Period>)->Unit) {
    var start by remember { mutableIntStateOf(490) }
    var total by remember { mutableStateOf("12") }
    var minutes by remember { mutableStateOf("45") }
    var rest by remember { mutableStateOf("5") }
    var beforeLunch by remember { mutableStateOf("4") }
    var lunch by remember { mutableStateOf("120") }
    Row(verticalAlignment=Alignment.CenterVertically) { Text("首节开始",Modifier.weight(1f));TimeChip(start){start=it} }
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Field("每天节数",total,Modifier.weight(1f),true){total=it.take(2)}
        Field("每节分钟",minutes,Modifier.weight(1f),true){minutes=it.take(3)}
    }
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Field("课间分钟",rest,Modifier.weight(1f),true){rest=it.take(3)}
        Field("上午节数",beforeLunch,Modifier.weight(1f),true){beforeLunch=it.take(2)}
    }
    Field("午休分钟（上午节数填 0 可取消）",lunch,number=true){lunch=it.take(3)}
    Button(onClick={
        val n=total.toIntOrNull()?:0
        val duration=minutes.toIntOrNull()?:0
        val gap=rest.toIntOrNull()?:-1
        val len=lunch.toIntOrNull()?:-1
        val am=beforeLunch.toIntOrNull()?:-1
        if(n !in 1..60 || duration<1 || gap<0 || len<0 || am !in 0..n)b.say("请核对节数和时长")
        else {
            var next=start
            val rows=(1..n).map { i -> Period(next,next+duration).also {next=it.end+if(i==am)len else gap} }
            if(rows.last().end>=1440)b.say("末节超过午夜，请缩短时长") else apply(rows)
        }
    },Modifier.fillMaxWidth()) { Text("生成并预览") }
}
