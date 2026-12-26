package app.qingke.timetable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.qingke.timetable.core.*
import java.time.LocalDate
import kotlinx.coroutines.delay

internal class WeekDrag(private val t:Term,private val density:Float){
    var viewport:LayoutCoordinates?=null
    var vertical:LayoutCoordinates?=null
    val columns=mutableMapOf<LocalDate,LayoutCoordinates>()
    var source by mutableStateOf<List<Lesson>>(emptyList())
        private set
    var target by mutableStateOf<Destination?>(null)
        private set
    private var pointer=Offset.Zero
    private var downY=0f
    private var moved=false
    private var choices by mutableStateOf<List<Pair<Lesson,Destination>>>(emptyList())

    fun reset(){
        source=emptyList()
        target=null
        moved=false
    }
    fun begin(rows:List<Lesson>,local:Offset){
        val column=columns[rows.first().date]?:return
        source=rows
        pointer=column.localToRoot(local)
        downY=local.y
        target=Destination(rows.first().date,rows.first().course)
    }
    private fun LayoutCoordinates.insideX()=pointer.x-positionInRoot().x in 0f..size.width.toFloat()
    private fun proposal(row:Lesson,axis:TimeAxis):Destination? {
        val box=vertical?.takeIf{it.isAttached}?:return null
        if(pointer.y-box.positionInRoot().y !in 0f..box.size.height.toFloat() ||
            viewport?.takeIf{it.isAttached}?.insideX()!=true)return null
        val (date,column)=columns.entries.firstOrNull { it.value.isAttached && it.value.insideX() }?:return null
        val y=pointer.y-column.positionInRoot().y
        if(y !in 0f..column.size.height.toFloat())return null
        return axis.destination(t,row,date,(y-downY)/density)
    }
    fun update(axis:TimeAxis,local:Offset?=null){
        val row=source.firstOrNull()?:return
        if(local!=null){
            val col=columns[row.date]?.takeIf{it.isAttached}?:return reset()
            val current=col.localToRoot(local)
            if(!moved && (current-pointer).getDistance()<5*density)return
            moved=true
            pointer=current
        }
        if(moved)target=proposal(row,axis)
    }
    fun drop(b:Board,axis:TimeAxis){
        val rows=source
        if(rows.isEmpty())return
        val results=rows.mapNotNull{row->proposal(row,axis)?.let{row to it}}
        when{
            !moved -> b.details=rows
            results.isEmpty() -> b.say("请放在可见日期和有效时段内")
            rows.size>1 -> choices=results
            else -> {
                val (row,to)=results.first()
                if(row.date!=to.date || row.course!=to.course)b.open(Change(row,to))
            }
        }
        reset()
    }
    suspend fun scroll(axis:TimeAxis,x:ScrollState?,y:ScrollState){
        fun speed(at:Float,size:Int):Float{
            val margin=minOf(26*density,size/4f)
            if(at<0 || at>size)return 0f
            return when{
                at<margin -> (at-margin)*.16f
                at>size-margin -> (at-size+margin)*.16f
                else -> 0f
            }
        }
        while(source.isNotEmpty()){
            delay(20)
            if(!moved)continue
            val hor=viewport?.takeIf{it.isAttached}?:return
            val vert=vertical?.takeIf{it.isAttached}?:return
            val dx=speed(pointer.x-hor.positionInRoot().x,hor.size.width)
            val dy=speed(pointer.y-vert.positionInRoot().y,vert.size.height)
            if(dx!=0f)x?.scrollBy(dx)
            if(dy!=0f)y.scrollBy(dy)
            update(axis)
        }
    }

    @Composable fun Feedback(b:Board,t:Term,axis:TimeAxis,x:ScrollState?,y:ScrollState){
        val owner=LocalLifecycleOwner.current
        DisposableEffect(owner,this){
            val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_PAUSE)reset()}
            owner.lifecycle.addObserver(observer)
            onDispose{owner.lifecycle.removeObserver(observer);reset()}
        }
        if(source.isNotEmpty()){
            BackHandler{reset()}
            LaunchedEffect(this,axis){scroll(axis,x,y)}
            val dest=target
            val narrow=x!=null || androidx.compose.ui.platform.LocalDensity.current.fontScale>1.25f
            val message=when{
                source.size>1 -> "松手选择要调动的课"
                dest==null -> "超出范围 · 松手取消"
                narrow -> "${dayName(dest.date.dayOfWeek.value)}  ${dest.course.timeRange(t)}"
                else -> "${dest.date.pretty()}   ${dest.course.timeRange(t)}"
            }
            val width=viewport?.size?.width
            val visible=if(x==null || width==null)Modifier.fillMaxWidth()
                else Modifier.width((width/density).dp).offset{IntOffset(x.value,0)}
            Box(visible.padding(top=5.dp),contentAlignment=Alignment.TopCenter){
                Surface(shape=RoundedCornerShape(15.dp),color=colors.inverseSurface,contentColor=colors.inverseOnSurface){
                    Text(message,Modifier.padding(horizontal=12.dp,vertical=6.dp))
                }
            }
        }
        if(choices.isNotEmpty()){
            AlertDialog(onDismissRequest={choices=emptyList()},title={Text("选择要移动的课")},
                text={androidx.compose.foundation.lazy.LazyColumn{
                    items(choices.size){index->
                        val (row,to)=choices[index]
                        TextButton(onClick={choices=emptyList();b.open(Change(row,to))}){
                            Text("${row.course.name} · ${row.course.room}  ${row.course.timeRange(t)}\n→ ${to.date.pretty()}  ${to.course.timeRange(t)}")
                        }
                    }
                }},confirmButton={TextButton(onClick={choices=emptyList()}){Text("取消")}})
        }
    }
}
