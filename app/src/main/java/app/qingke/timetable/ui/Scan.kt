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


import app.qingke.timetable.exchange.*
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class Scan(val t:Term,val original:Bitmap):Page {
    var x by mutableStateOf(0f..1f)
    var y by mutableStateOf(0f..1f)
    var grid by mutableStateOf(Grid())
}
suspend fun offline(context:android.content.Context,bitmap:Bitmap):List<Word> = suspendCancellableCoroutine { cont->
    val options=ChineseTextRecognizerOptions.Builder().build()
    val client=try {
        TextRecognition.getClient(options)
    } catch (e:IllegalStateException) {
        // Some cold starts reach OCR before the library's startup provider.
        com.google.mlkit.common.MlKit.initialize(context.applicationContext)
        TextRecognition.getClient(options)
    }
    client.process(InputImage.fromBitmap(bitmap,0)).addOnSuccessListener { result->
        val lines=result.textBlocks.flatMap{block->block.lines.flatMap{line->
            val box=line.boundingBox
            if(box==null) emptyList() else {
                val w=bitmap.width.toFloat()
                val h=bitmap.height.toFloat()
                if(box.width()>w*.26 && line.elements.size>1)line.elements.mapNotNull{e->e.boundingBox?.let{r->
                    Word(e.text,r.left/w,r.top/h,r.right/w,r.bottom/h)
                }} else listOf(Word(line.text,box.left/w,box.top/h,box.right/w,box.bottom/h))
            }
        }}
        cont.resume(lines)
    }.addOnFailureListener{cont.resumeWithException(it)}.addOnCompleteListener{client.close()}
}

@Composable fun ImageEntry(b:Board,t:Term){
    val scope=rememberCoroutineScope()
    val ctx=LocalContext.current
    val open=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
        if(uri!=null)scope.launch{
            runCatching {withContext(Dispatchers.IO){readBitmap(ctx,uri,3200)}}.onSuccess{b.open(Scan(t,it))}.onFailure{b.say("无法读取图片，请尝试 PNG 或 JPG")}
        }
    }
    Menu(Mark.Image,"截图识别","内置中文模型，可离线校对"){open.launch("image/*")}
}
@Composable fun ScanPage(b:Board,page:Scan){
    val context=LocalContext.current
    val source=page.original
    val scope=rememberCoroutineScope()
    var x by page::x
    var y by page::y
    var g by page::grid
    var working by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    Form("校准截图",b::back){
        Hint("请只框选课程网格，去掉表头、时间栏和个人信息。调整列数和行数，使绿线对齐格线。")
        Box(Modifier.fillMaxWidth().aspectRatio(source.width.toFloat()/source.height)){
            Image(source.asImageBitmap(),null,Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()){
                val l=x.start*size.width;val r=x.endInclusive*size.width
                val top=y.start*size.height;val bottom=y.endInclusive*size.height
                val mask=Color.Black.copy(alpha=.55f)
                fun shade(a:Float,b:Float,c:Float,d:Float){drawRect(mask,Offset(a,b),androidx.compose.ui.geometry.Size(c-a,d-b))}
                shade(0f,0f,l,size.height);shade(r,0f,size.width,size.height);shade(l,0f,r,top);shade(l,bottom,r,size.height)
                for(i in 0..g.cols){
                    val dx=l+(r-l)*i/g.cols
                    drawLine(Color(0xff00af85),Offset(dx,top),Offset(dx,bottom),1.dp.toPx())
                }
                for(i in 0..g.rows){
                    val dy=top+(bottom-top)*i/g.rows
                    drawLine(Color(0xff00af85),Offset(l,dy),Offset(r,dy),1.dp.toPx())
                }
            }
        }
        Panel{
            Text("左右边界");RangeSlider(x,{if(it.endInclusive-it.start>.08f)x=it})
            Text("上下边界");RangeSlider(y,{if(it.endInclusive-it.start>.08f)y=it})
            Stepper("星期列数",g.cols,1..7){g=g.copy(cols=it)}
            Options(weekdays,g.firstDay-1){g=g.copy(firstDay=it+1)}
            Hint("选中首列对应的星期。缺表头时请按原图手动校准。")
            Stepper("节次行数",g.rows,1..60){g=g.copy(rows=it)}
            Stepper("首行节次",g.firstPeriod,1..60){g=g.copy(firstPeriod=it)}
        }
        if(error!="")Hint(error,true)
        Button(enabled=!working,modifier=Modifier.fillMaxWidth(),onClick={
            val a=x;val z=y;val grid=g
            scope.launch{
                working=true
                try {
                    val crop=Bitmap.createBitmap(source,(source.width*a.start).toInt(),(source.height*z.start).toInt(),
                        (source.width*(a.endInclusive-a.start)).toInt(),(source.height*(z.endInclusive-z.start)).toInt())
                    val rows=recognizeGrid(offline(context,crop),grid,page.t)
                    if(rows.isEmpty())error="没有识别到课程，请重新调整裁剪范围，或补充课程。"
                    b.open(Preview(page.t,rows,"截图",crop))
                } catch(e:Exception){error="本地识别未完成，请检查截图清晰度后重试。"} finally{working=false}
            }
        }){Text(if(working)"正在手机上识别…" else "离线识别并核对")}
    }
}
