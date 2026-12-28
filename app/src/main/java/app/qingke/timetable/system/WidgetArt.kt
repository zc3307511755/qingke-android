package app.qingke.timetable.system

import android.content.Context
import android.graphics.*
import app.qingke.timetable.R

/** Shared paper, ink and seal colours. dp coordinates are independent of the host bitmap resolution. */
internal class WidgetInk(val dark:Boolean) {
    private fun tone(day:Int,night:Int)=(if(dark)night else day) or Color.BLACK
    val paper=tone(0xFAF9F4,0x172422)
    val ink=tone(0x192823,0xF7F6EC)
    val secondary=tone(0x52635D,0xB9CCC5)
    val accent=tone(0x216450,0x96DAC0)
    val seal=tone(0xBC482C,0xFFAE85)
    val faint=tone(0xDBE2DA,0x354841)
    val marker=tone(0x98ADA1,0x769588)
    val cell=tone(0xE9EEE7,0x2A3B36)
    val selected=tone(0x204F43,0xAEDEC8)
    val selectedInk=tone(0xFFFFFF,0x102F26)
    val sun=tone(0xE37450,0xFFDBA8)
}

internal object WidgetArt {
    // Keep only the small, immutable illustration. Never send a user's wallpaper to the launcher.
    @Volatile private var forest:Bitmap?=null
    private fun pine(c:Context):Bitmap = forest?:synchronized(this) {
        forest?:BitmapFactory.decodeResource(c.resources,R.drawable.paper_pine,BitmapFactory.Options().apply{
            inSampleSize=2
        }).also{forest=it}
    }

    fun surface(width:Int,height:Int,scale:Int,colors:WidgetInk,draw:Canvas.()->Unit):Bitmap {
        val b=Bitmap.createBitmap(width*scale,height*scale,Bitmap.Config.ARGB_8888)
        val c=Canvas(b)
        c.scale(scale.toFloat(),scale.toFloat())
        val radius=minOf(24f,height*.245f)
        c.clipPath(Path().apply{addRoundRect(0f,0f,width.toFloat(),height.toFloat(),radius,radius,Path.Direction.CW)})
        c.drawColor(colors.paper)
        c.draw()
        return b
    }

    /** Crop the pine print below its original sun. Reserve the left side for live RemoteViews text. */
    fun landscape(ctx:Context,width:Int,height:Int,colors:WidgetInk,quiet:Boolean):Bitmap {
        val factor=if(width*height>155000)1 else 2
        return surface(width,height,factor,colors){
            val w=width.toFloat()
            val h=height.toFloat()
            val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val source=pine(ctx)
            val artW=minOf(w*.68f,h*1.65f)
            val artH=minOf(h,artW*.95f)
            val left=w-artW
            val top=h-artH
            val crop=Rect(0,(source.height*.36f).toInt(),source.width,(source.height*.81f).toInt())
            if(colors.dark)paint.colorFilter=ColorMatrixColorFilter(floatArrayOf(
                .28f,0f,0f,0f,4f, 0f,.37f,0f,0f,16f, 0f,0f,.40f,0f,20f, 0f,0f,0f,1f,0f))
            drawBitmap(source,crop,RectF(left,top,w,h),paint)
            paint.colorFilter=null
            val clear=colors.paper and 0x00ffffff
            paint.shader=LinearGradient(0f,top,0f,top+artH*.5f,colors.paper,clear,Shader.TileMode.CLAMP)
            drawRect(left-1,top-1,w,h,paint)
            paint.shader=LinearGradient(left,0f,w,0f,intArrayOf(colors.paper,colors.paper,clear),
                floatArrayOf(0f,if(quiet).65f else .28f,1f),Shader.TileMode.CLAMP)
            drawRect(left-1,top-1,w,h,paint)
            paint.shader=null
            val sunX=w-artW*(if(quiet).145f else .226f)
            val sunY=top+artH*.276f
            paint.color=colors.sun
            drawCircle(sunX,sunY,artH*.093f,paint)
            if(!quiet){
                paint.color=colors.secondary
                for((x,y) in listOf(.42f to .24f,.48f to .29f,.37f to .33f)){
                    val a=w-x*artW
                    val b=top+y*artH
                    val d=artH*.034f
                    drawPath(Path().apply{
                        moveTo(a-d,b)
                        quadTo(a-.26f*d,b-.1f*d,a,b+.22f*d)
                        quadTo(a+.25f*d,b-.38f*d,a+d,b-.48f*d)
                        quadTo(a+.28f*d,b-.13f*d,a,b+.58f*d)
                        quadTo(a-.36f*d,b+.12f*d,a-d,b)
                    },paint)
                }
            }
        }
    }
}
