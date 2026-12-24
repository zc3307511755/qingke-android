package app.qingke.timetable

import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.data.*
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PaperStorageTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun readLegacyHeaderAndRememberPhotoAcrossReopen()=runBlocking {
        val name="paper-test-${newId()}.db"
        val key=newId()
        val t=Term(style=Style(wallpaper=key,opacity=95,font=13,radius=10))
        val other=t.copy(id=newId(),name="相同背景的副本")
        val original=Book(listOf(t,other))
        fun open()=Room.databaseBuilder(context,LocalDatabase::class.java,name).build()
        try {
            val white=WallpaperFiles.flatten(createBitmap(24,18).apply{eraseColor(Color.TRANSPARENT)})
            assertEquals(Color.WHITE,white.getPixel(1,1))
            WallpaperFiles.write(context,key,white)
            val db=open()
            try {
                db.writeBook(original)
                val legacy=JsonParser.parseString(json.toJson(t)).asJsonObject
                legacy["style"].asJsonObject.remove("paper")
                db.openHelper.writableDatabase.execSQL("UPDATE terms SET header=? WHERE id=?",arrayOf(legacy.toString(),t.id))
                assertEquals(original,db.readBook())
                val style=t.style.copy(paper=Paper(zoom=147,brightness=61,blur=7,monochrome=false))
                db.writeBook(original.withTerm(t.copy(style=style)))
            }finally{db.close()}
            val reopened=open()
            try{
                val saved=checkNotNull(reopened.readBook())
                val style=saved.active().style
                assertTrue(style.photoVisible)
                assertEquals(147,style.paper.zoom)
                assertEquals(61,style.paper.brightness)
                assertFalse(style.paper.monochrome)
                val cleared=saved.withTerm(t.copy(style=style.removePhoto()))
                WallpaperFiles.discardIfUnused(context,key,cleared)
                assertEquals(24,WallpaperFiles.read(context,key)?.width)
                WallpaperFiles.discardIfUnused(context,key,cleared.remove(other.id))
                assertNull(WallpaperFiles.read(context,key))
            }finally{reopened.close()}
        }finally{
            context.deleteDatabase(name)
            WallpaperFiles.discardIfUnused(context,key,Book())
        }
        Unit
    }
}
