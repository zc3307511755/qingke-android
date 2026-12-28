package app.qingke.timetable.system

import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import app.qingke.timetable.core.*
import app.qingke.timetable.ui.paintFor
import java.time.LocalDateTime

/** One drawing pass per schedule change. All positions are in launcher dp, including text bounds. */
internal class ScheduleCard(
    private val canvas:Canvas,
    private val width:Float,
    private val height:Float,
    private val colors:WidgetInk,
    private val now:LocalDateTime
) {
    private val brush=TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val medium=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    private val day=now.toLocalDate()
    private val minute=now.hour*60+now.minute
    private val narrow=width<210
    private val low=height<108
    private val pad=when { narrow->12f;low->14f;else->17f }
    private val head=when { low->30f;narrow || height<140->36f;else->42f }
    private val right=width-pad
    private val headerSize=if(narrow || low)14f else 17f

    private fun text(
        value:String,x:Float,cy:Float,size:Float,limit:Float,
        color:Int=colors.ink,strong:Boolean=false,align:Paint.Align=Paint.Align.LEFT
    ):Float {
        if(limit<size*.55f || value.isBlank())return 0f
        brush.textSize=size
        brush.typeface=if(strong)Typeface.DEFAULT_BOLD else medium
        brush.color=color
        brush.textAlign=align
        val line=TextUtils.ellipsize(value.replace('\n',' '),brush,limit,TextUtils.TruncateAt.END).toString()
        canvas.drawText(line,x,cy-(brush.ascent()+brush.descent())*.5f,brush)
        return brush.measureText(line)
    }

    private fun line(x:Float,y:Float,x2:Float,y2:Float,color:Int,stroke:Float=1f){
        brush.color=color
        brush.strokeWidth=stroke
        brush.strokeCap=Paint.Cap.ROUND
        canvas.drawLine(x,y,x2,y2,brush)
    }

    // A small sunrise echoes the mark on the timetable. Hide it first when space is tight.
    private fun sun(x:Float,y:Float){
        brush.color=colors.seal
        canvas.drawArc(x-6.3f,y-4.3f,x+6.3f,y+8.3f,180f,180f,true,brush)
        line(x-8f,y+4.5f,x+8f,y+4.5f,colors.seal,1.4f)
        line(x-4.7f,y+7f,x+4.7f,y+7f,colors.seal,1.1f)
        line(x,y-8f,x,y-6.5f,colors.seal,1.4f)
        line(x-6.7f,y-5.6f,x-5.6f,y-4.4f,colors.seal,1.4f)
        line(x+6.7f,y-5.6f,x+5.6f,y-4.4f,colors.seal,1.4f)
    }

    private fun heading(t:Term,week:Boolean,count:String){
        val n=t.week(day)
        val cy=head*.54f
        val start=if(narrow)pad else (pad+25f).also{sun(pad+8f,cy)}
        val title=when{
            week && n in 1..t.weekCount -> "第 $n 周"
            week -> "本周"
            narrow -> "${day.monthValue}/${day.dayOfMonth}"
            else -> "${day.monthValue}月${day.dayOfMonth}日"
        }
        val countWidth=text(count,right,cy,if(narrow)10.5f else 12f,width*.4f,
            colors.accent,true,Paint.Align.RIGHT)
        val last=right-countWidth-7
        val used=text(title,start,cy,headerSize,last-start,strong=true)
        val at=start+used+8f
        val sub=if(week)t.name.takeUnless{narrow}.orEmpty() else dayName(day.dayOfWeek.value)
        if(last-at>=24f && (!week || last-at>=48f))text(sub,at,cy+1,if(narrow)10.5f else 12f,last-at,colors.secondary)
    }

    fun draw(t:Term?,week:Boolean,tracked:String?){
        if(t==null){
            sun(pad+9,head*.56f)
            text("重新绑定课表",pad,height*.63f,if(narrow)14f else 18f,width-2*pad,strong=true)
            return
        }
        val n=t.week(day)
        val rows=t.lessons().filter{ if(week)t.week(it.date)==n else it.date==day }
        if(rows.isEmpty()){
            heading(t,week,"")
            val y=(height+head-8f)/2f
            text(if(week)"本周没有课" else "今天没有课",pad,y,if(narrow)15f else 19f,width-2*pad,colors.secondary)
            return
        }
        if(week && drawGrid(t,rows))return
        drawTimeline(t,rows,week,tracked)
    }

    private fun drawTimeline(t:Term,rows:List<Lesson>,week:Boolean,tracked:String?){
        val focus=if(week)null else t.moment(rows,day,minute,tracked)
        val selected=focus?.takeIf{it.pinned}?.item
        val simultaneous=focus?.active?.size?:0
        val roomForRows=height-head-(if(low)6f else 10f)
        val capacity=(roomForRows/(if(narrow || height<140)37f else 40f)).toInt().coerceAtLeast(1)
        val count=when{
            simultaneous>1 && selected!=null -> "另有 ${simultaneous-1} 门"
            simultaneous>1 -> "撞课"
            rows.size>capacity -> "另 ${rows.size-capacity} 堂"
            else -> "${rows.size} 堂课"
        }
        heading(t,week,count)
        if(capacity==1 && simultaneous>1 && selected==null){
            text("同时上课 $simultaneous 门",pad,head+roomForRows/2,if(narrow)13f else 16f,width-pad*2,colors.accent,true)
            if(!narrow)text("点击选择",right,head+roomForRows/2,12f,55f,colors.secondary,align=Paint.Align.RIGHT)
            return
        }
        // A long overlapping class may have started much earlier. Keep the pinned choice in view.
        val next=rows.indexOfFirst{it.date>day || (it.date==day && it.course.end(t)>minute)}
        val first=(if(next==-1)rows.size else next).coerceAtMost((rows.size-capacity).coerceAtLeast(0))
        val slice=rows.drop(first).take(capacity)
        val shown=if(selected!=null && simultaneous>1)listOf(selected)+slice.filterNot{it==selected}.take(capacity-1) else slice
        val step=minOf(roomForRows/shown.size,if(narrow)55f else 67f)
        val top=head+(roomForRows-step*shown.size)*.5f
        val rail=pad+if(narrow)37f else 52f
        val tx=rail+if(narrow)10f else 15f
        val startY=top+step/2
        if(shown.size>1)line(rail,startY,rail,startY+step*(shown.size-1),colors.faint,1.2f)
        for((index,lesson) in shown.withIndex()){
            val c=lesson.course
            val current=lesson.ongoing(t,day,minute) && (selected==null || lesson==selected)
            val past=lesson.date<day || lesson.date==day && c.end(t)<=minute
            val y=startY+index*step
            val color=when{current->colors.accent;past->colors.secondary;else->colors.ink}
            val status=when{
                !current -> ""
                t.segment(c,minute)?.resume!=null -> "课间"
                selected==lesson -> "追踪中"
                else -> "上课中"
            }
            val offset=if(step>=46f)9f else 8f
            val large=step>=53f && !narrow
            brush.color=colors.paper
            canvas.drawCircle(rail,y,5f,brush)
            if(current){
                brush.color=colors.seal
                canvas.drawCircle(rail,y,5.2f,brush)
                brush.color=colors.paper
                canvas.drawCircle(rail,y,3.7f,brush)
            }
            brush.color=if(current)colors.seal else if(past)colors.faint else colors.marker
            canvas.drawCircle(rail,y,if(current)2.2f else 2.8f,brush)
            text(timeText(c.start(t)),pad,y-offset,if(narrow)10.5f else if(large)15f else 13f,rail-pad-5,color,true)
            text(if(week)dayName(lesson.date.dayOfWeek.value) else timeText(c.end(t)),pad,y+offset,
                if(narrow)10f else 11.5f,rail-pad-5,colors.secondary)
            val room=c.visibleRoom(t)
            val resume=if(current)t.segment(c,minute)?.resume else null
            val subtitle=when{
                resume!=null && narrow && room.isNotBlank() -> timeText(resume)+"  "+room
                resume!=null -> listOf(timeText(resume)+" 继续",room).filter{it.isNotBlank()}.joinToString("  ·  ")
                room.isNotEmpty()->room
                c.customStart>=0 -> "自定义时段"
                else -> c.periodText()
            }
            val reserve=if(status.isNotEmpty() && width>=238 && (width>=286 || c.name.length<=6)){
                val size=11f
                val labelW=text(status,right,y,size,46f,colors.seal,true,Paint.Align.RIGHT)
                val bar=right-labelW-11
                for(i in 0..2){
                    val d=floatArrayOf(2.3f,4.5f,3.1f)[i]
                    line(bar-3*i,y-d,bar-3*i,y+d,colors.seal,1.7f)
                }
                labelW+29f
            }else 0f
            val font=when{narrow->minOf(13f,(right-tx)/4);large->17f;else->15f}
            text(c.name,tx,y-offset,font,right-tx-reserve,color,true)
            text(subtitle,tx,y+offset,if(narrow)10.5f else 12f,right-tx-reserve,colors.secondary)
        }
    }

    /** Compress only breaks with no lessons in any column. Custom times still share the same clock. */
    private fun drawGrid(t:Term,rows:List<Lesson>):Boolean {
        val days=(t.visibleDays(t.week(day),rows)+rows.map{it.date.dayOfWeek.value})
            .distinct().sortedBy{(it-t.firstDay+7)%7}
        val left=if(width>=300)34f else 25f
        val cellW=(width-left-10)/days.size
        if(cellW<28 || height<132)return false
        val gridTop=head+24f
        val available=height-gridTop-11f
        val axis=TimeAxis.week(t,rows,available*2f,1f)
        val gaps=axis.ticks.filter { tick->
            tick.number==0 && rows.none{it.course.start(t)<tick.end && it.course.end(t)>tick.start}
        }
        val removed=gaps.map{(axis.span(it.start,it.end)-12f).coerceAtLeast(0f)}
        val unit=available/(axis.height-removed.sum()).coerceAtLeast(1f)
        fun y(m:Int):Float {
            var distance=axis.y(m)
            for(i in gaps.indices)if(m>=gaps[i].end)distance-=removed[i]
            return gridTop+distance*unit
        }
        val groups=rows.groupBy{it.date.dayOfWeek.value}.mapValues{t.timeBlocks(it.value)}
        fun first(block:List<Lesson>)=block.first().course.start(t)
        fun last(block:List<Lesson>)=block.maxOf{it.course.end(t)}
        if(groups.values.any{list->list.any{y(last(it))-y(first(it))<15f}})return false
        heading(t,true,"${rows.size} 堂课")
        val colMid=gridTop-15f
        for(tick in axis.ticks){
            if(tick.number==0)continue
            val top=y(tick.start)
            val bottom=y(tick.end)
            if(bottom-top>=10)text(tick.number.toString(),left*.55f,(top+bottom)/2f,
                minOf(11f,bottom-top-1),left-6,colors.secondary,align=Paint.Align.CENTER)
            if(top>gridTop+1)line(left+2,top,width-13f,top,colors.faint,.5f)
        }
        for((index,d) in days.withIndex()){
            val x=left+index*cellW
            val mid=x+cellW/2f
            val today=d==day.dayOfWeek.value
            if(today && cellW>=38f){
                brush.color=colors.seal
                canvas.drawCircle(mid-15f,colMid,2.3f,brush)
            }
            text(if(cellW>=38f)dayName(d) else weekdays[d-1],mid,colMid,11f,cellW-3,
                if(today)colors.seal else colors.secondary,today,Paint.Align.CENTER)
            for(block in groups[d].orEmpty()){
                val course=block.first().course
                val top=y(first(block))+1.4f
                val bottom=y(last(block))-1.4f
                val current=today && block.any{it.ongoing(t,day,minute)}
                val scheme=paintFor(course.color,t.style.palette,colors.dark,t.style.paper.monochrome)
                val ink=when{
                    current->colors.selectedInk
                    t.style.paper.monochrome->colors.ink
                    else->scheme.text.toArgb()
                }
                brush.color=when{
                    current->colors.selected
                    t.style.paper.monochrome->colors.cell
                    else->scheme.fill.toArgb()
                }
                val radius=minOf((bottom-top)*.25f,8f)
                canvas.drawRoundRect(x+1.6f,top,x+cellW-1.6f,bottom,radius,radius,brush)
                val limit=cellW-8
                val size=minOf(12f,(limit/4f).coerceAtLeast(9.4f),bottom-top-1f)
                val step=size+2f
                val count=((bottom-top)/step).toInt().coerceIn(1,4)
                brush.typeface=Typeface.DEFAULT_BOLD
                brush.textSize=size
                val lines=mutableListOf<String>()
                val room=course.visibleRoom(t)
                var titleLines=1
                if(block.size>1){
                    lines+="${block.size} 门"
                    block.take(count-1).forEach{lines+=it.course.name}
                }else{
                    var title=course.name.trim()
                    while(title.isNotEmpty() && lines.size<count){
                        val n=brush.breakText(title,true,limit,null)
                        if(n<=0 || lines.size==count-1 || n==title.length){lines+=title;break}
                        // Leave at least two ideographs on the final line when it fits.
                        val cut=if(n>=3 && title.length==n+1 && title.all{it in '一'..'鿿'})n-1 else n
                        lines+=title.take(cut)
                        title=title.drop(cut).trimStart()
                    }
                    titleLines=lines.size
                    if(room.isNotEmpty() && lines.size<count){
                        brush.textSize=size*.89f
                        if(lines.size+1<count && brush.measureText(room)>limit && room.contains(' ')){
                            lines+=room.substringBeforeLast(' ')
                            lines+=room.substringAfterLast(' ')
                        }else lines+=room
                    }
                }
                val cy=(top+bottom)*.5f
                for((i,s) in lines.withIndex()){
                    val secondary=i>0 && (block.size>1 || i>=titleLines)
                    text(s,mid,cy+(i-(lines.size-1)*.5f)*step,if(secondary)size*.89f else size,
                        limit,if(secondary)Color.argb(215,Color.red(ink),Color.green(ink),Color.blue(ink)) else ink,
                        !secondary,Paint.Align.CENTER)
                }
            }
        }
        return true
    }
}
