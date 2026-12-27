package app.qingke.timetable.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.qingke.timetable.core.*
import java.time.LocalDate

@Composable internal fun ApplyShift(b:Board,t:Term,next:Term,date:LocalDate,error:String?,conflicts:List<Lesson>){
    var confirm by remember { mutableStateOf(false) }
    fun save(){
        b.undoable("已调整 · ${date.pretty()}",{b.home(next,next.week(date))},move=SingleMove(t,next)){
            require(it.active()==t){"课表已变化，请重新操作"}
            it.withTerm(next)
        }
    }
    if(conflicts.isNotEmpty()){
        Hint("与 ${conflicts.size} 次课时间重叠",true)
        conflicts.forEach{Hint("${it.course.name}  ${it.course.timeRange(t)}  ${it.course.room}",true)}
    }
    Button(onClick={if(conflicts.isEmpty())save() else confirm=true},
        enabled=error==null && !b.busy,modifier=Modifier.fillMaxWidth()){Text("确认调整")}
    if(confirm)Confirm("仍然保留撞课？","目标时段有 ${conflicts.size} 次课。保存后将同时保留，点击重叠卡片可分别查看。","同时保留",{confirm=false}){
        confirm=false
        save()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ChangeSheet(b:Board,t:Term,row:Lesson,proposal:Destination?){
    val original=row.course
    val initial=proposal?.course?:original
    var day by rememberSaveable{mutableStateOf((proposal?.date?:row.date).toString())}
    var cancel by rememberSaveable{mutableStateOf(false)}
    var room by rememberSaveable{mutableStateOf(initial.room)}
    var note by rememberSaveable{mutableStateOf(row.instanceNote)}
    var first by rememberSaveable{mutableIntStateOf(initial.first)}
    var last by rememberSaveable{mutableIntStateOf(initial.last)}
    var custom by rememberSaveable{mutableStateOf(initial.customStart>=0)}
    var start by rememberSaveable{mutableIntStateOf(initial.start(t))}
    var finish by rememberSaveable{mutableIntStateOf(initial.end(t))}
    val date=if(cancel)row.date else day.asDate()
    val course=original.copy(first=first,last=last,room=room.trim(),
        customStart=if(custom)start else -1,customEnd=if(custom)finish else -1)
    val target=Destination(date,course)
    val edit=if(cancel)Shift(ShiftKind.CANCEL_ONE,row.date.toString(),row.date.toString(),original.id,row.sourceWeek) else target.change(row)
    val items=remember(t){t.lessons()}
    val error=when{
        !t.inTerm(date)->"日期应在本学期内"
        items.none{it.key==row.key && it.date==row.date}->"这次课已调整，请重新选择"
        cancel -> null
        custom && finish<=start->"结束时间需晚于开始时间，且在同一天"
        date==row.date && course==original->"请选择新日期、时间或教室"
        else->null
    }
    val conflicts=remember(target,cancel,error,items){if(cancel || error!=null)emptyList() else target.conflicts(t,row,items)}
    val next=if(error!=null)t else t.copy(shifts=t.shifts+edit).let{if(cancel || note==row.instanceNote)it else it.withNote(row,note)}
    ModalBottomSheet(onDismissRequest=b::back,containerColor=colors.surface,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal=20.dp)
            .padding(bottom=22.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Text(original.name,Modifier.weight(1f),fontSize=22.sp,fontWeight=FontWeight.Bold)
                TextButton(onClick=b::back){Text("取消")}
            }
            Hint("原安排  ${row.date.pretty()}  ${original.timeRange(t)}  ${original.room}")
            Options(listOf("单次调课","停课一次"),if(cancel)1 else 0){cancel=it==1}
            if(!cancel){
                DateField("目标日期",date){day=it.toString()}
                Toggle("自定义时刻",custom,course.timeRange(t)){
                    if(it){start=course.start(t);finish=course.end(t)}
                    custom=it
                }
                if(custom)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    TimeChip(start,"开始 ",Modifier.weight(1f)){start=it}
                    TimeChip(finish,"结束 ",Modifier.weight(1f)){finish=it}
                }else PeriodRange(t,first,last){a,z->first=a;last=z}
                Field("新教室",room){room=it.take(180)}
                Field("本次备注",note,multi=true){note=it.take(1000)}
            }else Hint("只停这一次课，撤销后可恢复原安排和备注。")
            if(error!=null)Hint(error)
            ApplyShift(b,t,next,date,error,conflicts)
        }
    }
}
