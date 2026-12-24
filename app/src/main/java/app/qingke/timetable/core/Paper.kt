package app.qingke.timetable.core

import kotlin.math.ceil
import kotlin.math.roundToInt

// The stable numeric IDs are stored in existing term headers. A 1.3 photo has
// a local file name but no Paper properties, so prefer that file by default.
const val MIST = 0
const val KOI = 1
const val SEA = 2
const val PINE = 3
const val PLAIN = 4

data class Paper(
    val preset:Int = KOI,
    val usePhoto:Boolean = true,
    val strength:Int = 88,
    val blur:Int = 0,
    val brightness:Int = 100,
    val zoom:Int = 100,
    val x:Int = 50,
    val y:Int = 50,
    val texture:Boolean = true,
    val monochrome:Boolean = true
) {
    fun valid() = preset in MIST..PLAIN && strength in 0..100 && blur in 0..22 &&
        brightness in 45..145 && zoom in 100..220 && x in 0..100 && y in 0..100

    fun centered() = copy(brightness=100,zoom=100,x=50,y=50)
}

val Style.photoVisible get()=paper.usePhoto && wallpaper.isNotEmpty()

fun Style.selectPaper(id:Int):Style {
    require(id in MIST..PLAIN)
    return copy(paper=paper.copy(preset=id,usePhoto=false))
}
fun Style.newPhoto(key:String)=copy(wallpaper=key,
    paper=paper.centered().copy(usePhoto=true,blur=0,strength=86))
fun Style.removePhoto()=copy(wallpaper="",paper=paper.centered().copy(usePhoto=false))
fun Style.resetPaper()=copy(wallpaper="",paper=Paper(),opacity=Style().opacity)

data class Frame(val left:Int,val top:Int,val width:Int,val height:Int)

/** Scale to fill, then move within the actual overscan. No edge can leave the frame. */
fun Paper.frame(imageW:Int,imageH:Int,viewW:Int,viewH:Int,photo:Boolean):Frame {
    require(imageW>0 && imageH>0 && viewW>0 && viewH>0)
    val scale=maxOf(viewW.toDouble()/imageW,viewH.toDouble()/imageH)*(if(photo)zoom/100.0 else 1.0)
    val width=ceil(imageW*scale).toInt().coerceAtLeast(viewW)
    val height=ceil(imageH*scale).toInt().coerceAtLeast(viewH)
    val left=((viewW-width).toDouble()*(if(photo)x else 50)/100.0).roundToInt()
    val top=((viewH-height).toDouble()*(if(photo)y else 57)/100.0).roundToInt()
    return Frame(left,top,width,height)
}

/** Sliding box filter for the small preview buffer, also works before Android 12.
 * Two passes in each direction approximate a soft blur without allocating per pixel. */
internal fun soften(pixels:IntArray,width:Int,height:Int,radius:Int) {
    require(width>0 && height>0 && width.toLong()*height==pixels.size.toLong() && radius in 0..128)
    if(radius==0)return
    val tmp=IntArray(pixels.size)
    val count=radius*2+1
    fun pass(source:IntArray,dest:IntArray,lines:Int,length:Int,step:Int,stride:Int) {
        repeat(lines){ line->
            val base=line*stride
            var r=0;var g=0;var b=0
            fun shift(pos:Int,sign:Int){
                val c=source[base+pos.coerceIn(0,length-1)*step]
                r+=((c ushr 16) and 255)*sign
                g+=((c ushr 8) and 255)*sign
                b+=(c and 255)*sign
            }
            for(i in -radius..radius)shift(i,1)
            repeat(length){i->
                dest[base+i*step]=(0xff shl 24) or ((r/count) shl 16) or ((g/count) shl 8) or (b/count)
                shift(i-radius,-1)
                shift(i+radius+1,1)
            }
        }
    }
    repeat(2){
        pass(pixels,tmp,height,width,1,width)
        pass(tmp,pixels,width,height,width,1)
    }
}
