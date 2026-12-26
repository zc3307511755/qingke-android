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

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.qingke.timetable.data.json

@Composable fun CourseEditor(b:Board,t:Term,page:EditCourse) {
    val initial=page.course
    val existing=page.original
    EditableCourse(if(existing==null)"添加课程" else "编辑课程",initial,t,b::back,b::say,save={ data ->
        val rows=if(existing==null)t.courses+data else t.courses.map { if(it.id==existing.id) data else it }
        val changes=t.shifts.filterNot { it.slot==data.id && it.originalWeek !in data.weeks }
        val updated=t.copy(courses=rows,shifts=changes)
        val dest=if(b.week in data.weeks)b.week else data.weeks.min()
        b.save(updated,"已保存「${data.name}」") {
            if(b.tab==1 && b.pages.size==1)b.home(updated,dest) else b.back()
        }
    })
}

@Composable fun EditableCourse(title:String,initial:Course,t:Term,back:()->Unit,say:(String)->Unit,
                               saveLabel:String="保存",extraInfo:String="",save:(Course)->Unit) {
    var raw by rememberSaveable(initial.id) { mutableStateOf(json.toJson(initial)) }
    val course=remember(raw){ json.fromJson(raw,Course::class.java) }
    fun change(next:Course) { raw=json.toJson(next) }
    var error by remember { mutableStateOf("") }
    var dropping by remember{mutableStateOf<Course?>(null)}
    fun submit() {
        val result=course.copy(instanceNotes=course.instanceNotes.filterKeys{it in course.weeks},name=course.name.trim(),teacher=course.teacher.trim(),room=course.room.trim(),weeks=course.weeks.distinct().sorted())
        val problem=result.invalid(t)
        if(problem!=null) { error=problem; say(problem);return }
        if(result.instanceNotes.size<initial.instanceNotes.size)dropping=result else save(result)
    }
    dropping?.let{result->
        Confirm("移除有备注的周次？","这些周次的本次备注和对应调课记录也会删除。","移除",{dropping=null}){
            dropping=null
            save(result)
        }
    }
    Form(title,back,::submit,saveLabel) {
        if(extraInfo.isNotBlank())Panel { Hint(extraInfo) }
        Panel {
            Field("课程名称",course.name){change(course.copy(name=it.take(120)))}
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Field("教室 / 地点",course.room,Modifier.weight(1f)){change(course.copy(room=it.take(180)))}
                Field("教师",course.teacher,Modifier.weight(1f)){change(course.copy(teacher=it.take(120)))}
            }
            if(error.isNotEmpty())Hint(error,true)
        }
        Panel("上课时间") {
            Options(weekdays,course.weekday-1) {change(course.copy(weekday=it+1))}
            PeriodRange(t,course.first,course.last){ first,last ->
                change(course.copy(first=first,last=last))
            }
            val clock=course.customStart>=0
            val ok=course.first in 1..t.periods.size && course.last in course.first..t.periods.size
            Toggle("自定义具体时刻",clock,if(!clock && ok)"按作息表  ${course.timeRange(t)}" else "按实际开始和结束时刻排布"){ enabled ->
                val p=t.periods.getOrElse(course.first-1){ t.periods.first() }
                val q=t.periods.getOrElse(course.last-1){p}
                change(course.copy(customStart=if(enabled)p.start else -1,customEnd=if(enabled)q.end else -1))
            }
            if(clock) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    TimeChip(course.customStart,modifier=Modifier.weight(1f)){change(course.copy(customStart=it))}
                    Text("至")
                    TimeChip(course.customEnd,modifier=Modifier.weight(1f)){change(course.copy(customEnd=it))}
                }
                if(course.customEnd<=course.customStart)Hint("结束时间要晚于开始时间。",true)
            }
        }
        Panel("上课周次") {
            val all=(1..t.weekCount).toList()
            val choices=listOf(all,all.filter{it%2==1},all.filter{it%2==0},emptyList())
            Options(listOf("全选","单周","双周","清空"),choices.indexOf(course.weeks)) { change(course.copy(weeks=choices[it])) }
            NumberGrid(t.weekCount,course.weeks) { w ->
                val chosen=if(w in course.weeks)course.weeks-w else course.weeks+w
                change(course.copy(weeks=chosen.sorted()))
            }
            Hint(weekLabel(course.weeks),course.weeks.isEmpty())
        }
        Panel("课程颜色") {
            if(t.style.paper.monochrome)Hint("黑白卡片已开启，选色会保留。可在「自定义背景」关闭黑白卡片。")
            repeat(2) { row ->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    repeat(6) { col ->
                        val index=row*6+col
                        val color=ink(index,t.style.palette)
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(color.fill)
                            .semantics { contentDescription="颜色 ${index+1}" }.clickable { change(course.copy(color=index)) },contentAlignment=Alignment.Center) {
                            if(index==course.color) Glyph(Mark.Check,tint=color.text,size=19)
                        }
                    }
                }
            }
        }
        Panel {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Field("分组",course.category,Modifier.weight(1f)){change(course.copy(category=it.take(60)))}
                Field("学分",course.credit,Modifier.weight(1f)){change(course.copy(credit=it.take(20)))}
            }
            Field("课程备注",course.note,multi=true){change(course.copy(note=it.take(4096)))}
        }
        Button(onClick=::submit,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(saveLabel+"课程")}
    }
}

@Composable fun NumberGrid(count:Int,selected:List<Int>,cols:Int=5,select:(Int)->Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
        repeat((count+cols-1)/cols){ row->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                repeat(cols){ col->
                    val n=row*cols+col+1
                    if(n<=count) {
                        val on=n in selected
                        Box(Modifier.weight(1f).heightIn(min=39.dp).clip(RoundedCornerShape(10.dp))
                            .background(if(on)brand else colors.surfaceVariant).clickable { select(n) }.padding(5.dp),contentAlignment=Alignment.Center) {
                            Text(n.toString(),color=if(on)colors.onPrimary else colors.onSurface,fontSize=15.sp,fontWeight=FontWeight.Medium)
                        }
                    }else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
@Composable fun PeriodRange(t:Term,first:Int,last:Int,select:(Int,Int)->Unit) {
    var startMenu by remember { mutableStateOf<Boolean?>(null) }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        Chip("第 $first 节",modifier=Modifier.weight(1f)){startMenu=true}
        Text("至",fontSize=14.sp,color=muted)
        Chip("第 $last 节",modifier=Modifier.weight(1f)){startMenu=false}
    }
    val isStart=startMenu ?: return
    AlertDialog(onDismissRequest={startMenu=null},confirmButton={TextButton(onClick={startMenu=null}){Text("取消")}},
        title={Text(if(isStart)"从第几节开始" else "到第几节结束")},text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                t.periods.forEachIndexed { i,p->
                    val n=i+1
                    val active=(if(isStart)first else last)==n
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(if(active)colors.primaryContainer else Color.Transparent).clickable {
                            if(isStart) select(n,(n+(last-first).coerceAtLeast(0)).coerceAtMost(t.periods.size))
                            else select(first.coerceIn(1,n),n)
                            startMenu=null
                        }.padding(13.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                        Text("第 $n 节",color=if(active)brand else colors.onSurface)
                        Text("${timeText(p.start)}–${timeText(p.end)}",color=muted)
                    }
                }
            }
        })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LessonSheet(b:Board,t:Term) {
    var editing by remember{mutableStateOf<Pair<Lesson,Boolean>?>(null)}
    var remove by remember { mutableStateOf<Course?>(null) }
    ModalBottomSheet(onDismissRequest={b.details=emptyList()},containerColor=colors.surface,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal=20.dp),contentPadding=PaddingValues(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if(b.details.size>1)item { Text("同一时段 · ${b.details.size} 门课",color=brand,fontWeight=FontWeight.Bold) }
            items(b.details,key={it.key}) { lesson ->
                val c=lesson.course
                val original=t.courses.find { it.id==c.id } ?: return@items
                val paint=courseInk(c.color,t.style)
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(paint.text))
                        Text(c.name,Modifier.weight(1f),fontSize=22.sp,fontWeight=FontWeight.Bold)
                        Action(Mark.Edit,"编辑课程"){ b.open(EditCourse(original,original)) }
                        Action(Mark.Delete,"删除课程",colors.error){ remove=original }
                    }
                    Text("${lesson.date.pretty()}  ·  ${if(c.customStart>=0)"自定义" else c.periodText()}  ·  ${c.timeRange(t)}",fontSize=15.sp)
                    if(lesson.date==b.today && lesson.course.end(t)>b.minute && t.style.showCountdown)LessonTracking(b,t,lesson)
                    if(lesson.moved)Text("已调课 · 原第 ${lesson.sourceWeek} 周 ${dayName(original.weekday)}",color=brand,fontSize=14.sp)
                    val where=listOf(c.visibleRoom(t),c.teacher,c.category,c.credit.takeIf { it.isNotBlank() }?.plus(" 学分").orEmpty()).filter { it.isNotBlank() }
                    if(where.isNotEmpty())Text(where.joinToString("  ·  "),fontSize=16.sp)
                    Hint(weekLabel(c.weeks))
                    if(lesson.instanceNote.isNotBlank())Text("仅本次  ${lesson.instanceNote}",fontWeight=FontWeight.Medium)
                    if(c.note.isNotBlank())Text("课程通用  ${c.note}")
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Chip("本次备注",lesson.instanceNote.isNotBlank()){editing=lesson to false}
                        Chip("课程通用"){editing=lesson to true}
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Chip("调课 / 停课",true){b.open(Change(lesson))}
                        Chip("新增时段"){b.open(EditCourse(original.copy(id=newId(),instanceNotes=emptyMap())))}
                    }
                    HorizontalDivider(color=colors.outlineVariant)
                }
            }
        }
    }
    editing?.let{(lesson,common)->
        var content by rememberSaveable(lesson.key,common){mutableStateOf(if(common)lesson.course.note else lesson.instanceNote)}
        val limit=if(common)4096 else 1000
        AlertDialog(onDismissRequest={editing=null},title={Text(if(common)"课程通用" else "仅本次 · ${lesson.date.pretty()}")},
            text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Field("备注",content,Modifier.heightIn(max=180.dp),multi=true){content=it.take(limit)}
                Hint(if(common)"适用于这个上课时段的所有周次。" else "调课时跟随这次课。仅个人备份保留，分享课表时不包含。")
            }},dismissButton={TextButton(onClick={editing=null}){Text("取消")}},
            confirmButton={TextButton(enabled=!b.busy,onClick={
                b.save(t.withNote(lesson,content,common),"备注已更新"){saved->
                    editing=null
                    val keys=b.details.map{it.key}
                    b.details=saved.active().lessons().filter{it.key in keys}
                }
            }){Text("保存")}})
    }
    remove?.let { c ->
        Confirm("删除「${c.name}」？","将删除每${dayName(c.weekday)}${c.periodText()}的全部 ${c.weeks.size} 次课、备注和对应的单次调整。其他时段仍会保留。",dismiss={remove=null}){
            b.remove("已删除上课时段",{b.details=emptyList()}){it.withTerm(t.dropCourses(setOf(c.id)))}
        }
    }
}
