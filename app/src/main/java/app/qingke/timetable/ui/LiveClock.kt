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


import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.delay

@Composable private fun Seconds(target:Long,size:TextUnit){
    val owner=LocalLifecycleOwner.current
    var now by remember(target){mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(owner,target){
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED){
            while(true){
                now=System.currentTimeMillis()
                if(now>=target)break
                delay(1000L-now%1000L)
            }
        }
    }
    Text(clockText(target,now),color=brand,fontSize=size,
        fontWeight=FontWeight.Bold,maxLines=1)
}

@Composable fun FocusRow(b:Board,t:Term,item:Lesson,rows:List<Lesson>){
    val clock=remember(t,item,b.today,b.minute,rows){ t.clockFor(item,b.today,b.minute,rows) }
    val c=item.course
    val sameDay=item.date==b.today
    val live=t.style.showCountdown && sameDay
    val room=c.room.takeIf{t.style.showRoom && it.isNotBlank()}
    val heading=when{
        clock.active -> "上课中"
        sameDay -> "下一节"
        else -> clock.caption
    }
    val title=listOfNotNull(c.name,room).joinToString(" · ")
    val remaining=if(clock.remaining>0)"待上 ${clock.remaining} 堂" else "今日最后一堂"
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
        .background(colors.surface.copy(alpha=.95f))
        .border(.7.dp,brand.copy(alpha=.13f),RoundedCornerShape(18.dp))
        .semantics{if(sameDay)stateDescription=remaining}
        .clickable{b.details=listOf(item)}.padding(horizontal=13.dp,vertical=9.dp)){
        val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
        val compact=maxWidth<310.dp || scale>1.18f
        val stack=scale>1.38f || (live && maxWidth<270.dp && scale>1.12f)
        val needHours=clock.at-System.currentTimeMillis()>3_599_000L
        @Composable fun target(){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                Text(clock.caption,fontSize=12.sp,color=muted)
                Seconds(clock.at,if(compact || needHours)16.sp else 21.sp)
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(if(compact)7.dp else 10.dp)){
            if(!stack && !(compact && needHours && live))Box(contentAlignment=Alignment.Center){
                val elapsed=if(clock.active)(b.minute-c.start(t)).toFloat()/(c.end(t)-c.start(t)) else 0f
                CircularProgressIndicator(progress={elapsed.coerceIn(0f,1f)},modifier=Modifier.size(if(compact)30.dp else 34.dp),
                    color=brand,strokeWidth=3.dp,trackColor=colors.outlineVariant)
                Glyph(if(sameDay)Mark.Clock else Mark.Calendar,tint=brand,size=17)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(title,fontSize=15.sp,lineHeight=20.sp,fontWeight=FontWeight.Bold,maxLines=if(stack)1 else 2,
                    overflow=TextOverflow.Ellipsis)
                val detail="$heading  ${c.timeRange(t)}"
                BoxWithConstraints(Modifier.fillMaxWidth()){
                    val textStyle=LocalTextStyle.current.copy(fontSize=12.sp,lineHeight=16.sp)
                    val measure=rememberTextMeasurer()
                    fun fits(value:String)=measure.measure(value,style=textStyle,maxLines=1,softWrap=false).size.width<=constraints.maxWidth
                    val extended="$detail  ·  $remaining"
                    val label=when {
                        sameDay && fits(extended) -> extended
                        live && !fits(detail) -> c.timeRange(t)
                        else -> detail
                    }
                    Text(label,style=textStyle,color=muted,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
                if(stack && live)target()
            }
            if(live && !stack)target()
            if(!compact || !live)Glyph(Mark.Right,tint=muted,size=15)
        }
    }
}
