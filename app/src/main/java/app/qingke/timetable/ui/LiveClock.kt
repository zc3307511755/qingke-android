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
import androidx.compose.ui.text.font.FontFamily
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
    Text(clockText(target,now),color=brand,fontSize=size,fontFamily=FontFamily.Monospace,
        fontWeight=FontWeight.Bold,maxLines=1)
}

@Composable fun FocusRow(b:Board,t:Term,item:Lesson,rows:List<Lesson>){
    val clock=remember(t,item,b.today,b.minute,rows){ t.clockFor(item,b.today,b.minute,rows) }
    val c=item.course
    val sameDay=item.date==b.today
    val live=t.style.showCountdown && sameDay
    val whenText=timeText(if(clock.active)c.end(t) else c.start(t))
    val room=c.room.takeIf{t.style.showRoom && it.isNotBlank()}
    val title=listOfNotNull(c.name,room).joinToString(" · ")
    val fill=if(clock.active)colors.primaryContainer else colors.surfaceVariant
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(fill)
        .clickable{b.details=listOf(item)}.padding(horizontal=13.dp,vertical=10.dp)){
        val compact=maxWidth<290.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale>1.15f
        Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                Box(Modifier.size(7.dp).background(brand,CircleShape))
                Text(if(!live && sameDay){if(clock.active)"上课中" else "下一节"}else clock.caption,
                    fontSize=13.sp,fontWeight=FontWeight.Bold,color=brand,maxLines=1)
                if(live)Seconds(clock.at,if(compact)16.sp else 19.sp)
                else Text(whenText,fontSize=13.sp,color=muted)
                if(live){
                    Spacer(Modifier.weight(1f))
                    Text(if(clock.remaining==0)"今日最后一堂" else "今日待上 ${clock.remaining} 堂",
                        color=muted,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                }else Text(title,Modifier.weight(1f),fontWeight=FontWeight.SemiBold,fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                Glyph(Mark.Right,tint=muted,size=14)
            }
            if(live) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Text(title,Modifier.weight(1f),fontSize=15.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(whenText+if(clock.active)" 下课" else " 上课",color=muted,fontSize=12.sp)
            }
        }
    }
}
