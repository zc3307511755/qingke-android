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
    val room=c.room.takeIf{t.style.showRoom && it.isNotBlank()}
    val heading=when{
        clock.active -> "上课中"
        sameDay -> "下一节"
        else -> clock.caption
    }
    val desc=listOfNotNull(c.timeRange(t),room).joinToString(" · ")
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .background(if(clock.active)colors.primaryContainer else colors.surface)
        .clickable{b.details=listOf(item)}.padding(horizontal=14.dp,vertical=12.dp)){
        val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
        val compact=maxWidth<300.dp || scale>1.15f
        val stack=scale>1.38f
        @Composable fun target(){
            if(live){
                if(stack){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Text(clock.caption,fontSize=12.sp,fontWeight=FontWeight.Medium,color=brand)
                        Seconds(clock.at,14.sp)
                    }
                }else Column(horizontalAlignment=Alignment.End){
                    Text(clock.caption,fontSize=12.sp,fontWeight=FontWeight.Medium,color=brand)
                    Seconds(clock.at,if(compact)16.sp else 21.sp)
                }
            }else Glyph(Mark.Right,tint=muted,size=16)
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            if(!compact){
                if(clock.active){
                    val start=c.start(t)
                    val progress=(b.minute-start).toFloat()/(c.end(t)-start)
                    Box(contentAlignment=Alignment.Center){
                        CircularProgressIndicator(progress={progress.coerceIn(0f,1f)},modifier=Modifier.size(42.dp),
                            color=brand,strokeWidth=3.dp,trackColor=brand.copy(alpha=.15f))
                        Glyph(Mark.Clock,tint=brand,size=21)
                    }
                }else Box(Modifier.size(42.dp).background(colors.primaryContainer,CircleShape),contentAlignment=Alignment.Center){
                    Glyph(Mark.Calendar,tint=brand,size=21)
                }
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                val count=if(clock.remaining==0)"今日最后一堂" else "今日待上 ${clock.remaining} 堂"
                Text(if(live && !compact)"$heading · $count" else heading,color=brand,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                Text(c.name,fontWeight=FontWeight.Bold,fontSize=17.sp,lineHeight=21.sp,maxLines=if(stack)1 else 2,overflow=TextOverflow.Ellipsis)
                Text(desc,color=muted,fontSize=13.sp,lineHeight=17.sp,maxLines=if(compact && !stack)2 else 1,overflow=TextOverflow.Ellipsis)
                if(stack && live)target()
            }
            if(!stack || !live)target()
        }
    }
}
