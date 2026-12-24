package app.qingke.timetable.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.qingke.timetable.R
import app.qingke.timetable.core.*

/** Purely visual. No timer gates loading, input or the first frame. */
@Composable fun InkArrival(ready:Boolean,finish:()->Unit){
    val ink=remember{Animatable(0f)}
    val opacity=remember{Animatable(1f)}
    LaunchedEffect(Unit){ink.animateTo(1f,tween(680,easing=FastOutSlowInEasing))}
    LaunchedEffect(ready){
        if(ready){
            opacity.animateTo(0f,tween(760,easing=CubicBezierEasing(.78f,0f,.9f,.35f)))
            finish()
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer{alpha=opacity.value}.background(colors.background),
        contentAlignment=Alignment.Center){
        Canvas(Modifier.fillMaxSize()){
            val step=7.dp.toPx()
            val line=androidx.compose.ui.graphics.Color.Gray.copy(alpha=.09f)
            for(i in 0..(size.width/step).toInt())drawLine(line,androidx.compose.ui.geometry.Offset(i*step,0f),androidx.compose.ui.geometry.Offset(i*step,size.height))
            for(i in 0..(size.height/step).toInt())drawLine(line,androidx.compose.ui.geometry.Offset(0f,i*step),androidx.compose.ui.geometry.Offset(size.width,i*step))
        }
        Icon(painterResource(R.drawable.ic_qingke),null,
            Modifier.widthIn(max=200.dp).fillMaxWidth().aspectRatio(3.8f)
                .graphicsLayer{alpha=.34f+ink.value*.66f;translationY=(1-ink.value)*8.dp.toPx()}
                .drawWithContent{clipRect(right=size.width*(.24f+.76f*ink.value)){this@drawWithContent.drawContent()}},tint=brand)
    }
}

@Composable fun FirstTerm(b:Board,t:Term){
    Form("新学期引导",b::back){
        Panel("1  确认学期和作息"){
            Menu(Mark.Calendar,"学期设置","${t.startDate} 开学 · ${t.weekCount} 周"){b.open(EditTerm(t))}
            Menu(Mark.Clock,"作息时间","${t.periods.size} 节 · ${timeText(t.periods.first().start)} 至 ${timeText(t.periods.last().end)}"){b.open(Section.TIMES)}
        }
        Panel("2  选择课程来源"){
            Menu(Mark.Import,"教务系统","搜索学校，或打开本地 HTML"){b.open(SchoolPage(t))}
            Menu(Mark.File,"文件与截图","Excel、CSV、粘贴表格、截图识别"){b.open(Section.IMPORT)}
            Menu(Mark.Plus,"手动添加课程"){b.open(EditCourse(t.newCourse()))}
            Menu(Mark.Grid,"体验示例课表","单独新建，保留当前学期"){b.example()}
        }
        TextButton(onClick=b::back){Text("稍后设置")}
    }
}
