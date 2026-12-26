package app.qingke.timetable.core

/** One monotone minute-to-dp map for the whole week, with exclusive end times. */
class TimeAxis private constructor(
    val start:Int,val end:Int,private val offsets:FloatArray,val ticks:List<AxisTick>
){
    val height get()=offsets.last()
    fun y(minute:Int)=offsets[minute.coerceIn(start,end)-start]
    fun span(from:Int,to:Int)=y(to)-y(from)
    fun minuteAt(top:Float):Int {
        val index=offsets.binarySearch(top)
        return start+(if(index>=0)index else -index-2).coerceIn(0,end-start-1)
    }
    fun nearest(periods:List<Period>,minute:Int):Int {
        val next=periods.indexOfFirst{minute<it.end}
        if(next<0)return periods.size
        if(next>0 && minute-periods[next-1].end<periods[next].start-minute)return next
        return next+1
    }
    fun tapped(t:Term,day:Int,top:Float):Course{
        val minute=minuteAt(top)
        val number=nearest(t.periods,minute)
        val course=t.newCourse(day,number,number)
        val p=t.periods[number-1]
        if(minute in p.start until p.end)return course
        val left=t.periods.lastOrNull{it.end<=minute}?.end?:start
        val right=t.periods.firstOrNull{it.start>minute}?.start?:end
        if(right-left<25 && left>=start && right<=end && left!=start && right!=end)return course
        val from=maxOf(left,minute/5*5)
        return course.copy(customStart=from,customEnd=minOf(from+45,right))
    }
    fun dragged(t:Term,day:Int,anchor:Float,current:Float):Course{
        val first=tapped(t,day,anchor)
        val last=tapped(t,day,current)
        val base=t.newCourse(day,minOf(first.first,last.first),maxOf(first.first,last.first))
        if(first.customStart<0 && last.customStart<0)return base
        if(kotlin.math.abs(anchor-current)<5f)return first
        val a=if(anchor<current)first else last
        val b=if(anchor<current)last else first
        val finish=if(b.customStart>=0)minOf(b.customStart+5,b.customEnd) else b.end(t)
        return base.copy(customStart=a.start(t),customEnd=maxOf(finish,a.start(t)+1))
    }
    companion object{
        fun week(t:Term,visible:List<Lesson>,available:Float,scale:Float,full:Boolean=false):TimeAxis{
            val lessons=visible.map{Period(it.course.start(t),it.course.end(t))}.distinct()
            val periods=t.periods
            val range=if(full || !t.style.fitsScreen || lessons.isEmpty())lessons+periods else lessons
            val lo=range.minOf{it.start}
            val hi=range.maxOf{it.end}
            val ticks=mutableListOf<AxisTick>()
            var cursor=lo
            fun gap(until:Int){
                if(until>cursor)ticks+=AxisTick(0,cursor,until)
            }
            periods.forEachIndexed{i,p->
                if(p.end>lo && p.start<hi){
                    gap(p.start)
                    cursor=minOf(hi,p.end)
                    ticks+=AxisTick(i+1,maxOf(lo,p.start),cursor)
                }
            }
            gap(hi)
            // Preserve a uniform scale where possible. Reserve legible labels and
            // tiny custom lessons locally without stretching the whole day.
            val font=scale.coerceIn(1f,2f)
            val minimum=if(t.style.fitsScreen)maxOf(44f,2*t.style.font+if(font>1.16f)24f else 16f) else minOf(42f,t.style.cellHeight.toFloat())
            val floor=FloatArray(hi-lo)
            fun reserve(a:Int,z:Int,size:Float){
                val rate=size/(z-a)
                for(i in a until z)floor[i-lo]=maxOf(floor[i-lo],rate)
            }
            for(tick in ticks)if(tick.number>0)reserve(tick.start,tick.end,minimum*font)
            for(slot in lessons)reserve(slot.start,slot.end,maxOf(minimum,t.style.font+12f)*font)
            val rate=if(!t.style.fitsScreen)t.style.cellHeight*font/45f else {
                var low=.68f
                var high=maxOf(low,available/floor.size)
                repeat(18){
                    val mid=(low+high)/2
                    var height=0.0
                    for(v in floor)height+=maxOf(mid,v)
                    if(height>available)high=mid else low=mid
                }
                low
            }
            var sum=0.0
            val offsets=FloatArray(floor.size+1)
            for(i in floor.indices){
                sum+=maxOf(rate,floor[i])
                offsets[i+1]=sum.toFloat()
            }
            return TimeAxis(lo,hi,offsets,ticks)
        }
    }
}
data class AxisTick(val number:Int,val start:Int,val end:Int)

fun Term.timeBlocks(items:List<Lesson>):List<List<Lesson>>{
    val out=mutableListOf<MutableList<Lesson>>()
    var end=-1
    for(item in items.sortedBy{it.course.start(this)}){
        if(item.course.start(this)>=end)out.add(mutableListOf())
        out.last().add(item)
        end=maxOf(end,item.course.end(this))
    }
    return out
}
