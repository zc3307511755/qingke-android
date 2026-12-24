package app.qingke.timetable.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import app.qingke.timetable.core.Book
import java.io.File

/** Only app-local, downsampled copies. Neither source URI nor EXIF is persisted. */
object WallpaperFiles {
    private fun file(ctx:Context,id:String):File {
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,80}")))
        return File(ctx.filesDir,"wall-$id")
    }
    fun read(ctx:Context,id:String,small:Boolean=false):Bitmap? {
        val path=file(ctx,id).path
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFile(path,bounds)
        if(bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096)return null
        return BitmapFactory.decodeFile(path,BitmapFactory.Options().apply{inSampleSize=if(small)8 else 1})
    }
    fun flatten(image:Bitmap):Bitmap {
        if(!image.hasAlpha())return image
        return createBitmap(image.width,image.height).apply{
            Canvas(this).apply{
                drawColor(Color.WHITE)
                drawBitmap(image,0f,0f,null)
            }
        }
    }
    fun write(ctx:Context,id:String,bitmap:Bitmap){
        val target=file(ctx,id)
        check(!target.exists()){"背景文件已存在，请重新选图"}
        val temp=File.createTempFile("paper-", ".part",ctx.filesDir)
        try{
            temp.outputStream().use{out->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG,92,out)){"图片保存失败"}
                out.fd.sync()
            }
            check(temp.renameTo(target)){"无法保存背景，请检查可用空间"}
        }finally{temp.delete()}
    }
    fun discardIfUnused(ctx:Context,id:String,book:Book){
        if(id.isNotEmpty() && book.terms.none{it.style.wallpaper==id})file(ctx,id).delete()
    }
}
