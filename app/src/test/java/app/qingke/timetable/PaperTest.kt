package app.qingke.timetable

import app.qingke.timetable.core.*
import app.qingke.timetable.data.json
import app.qingke.timetable.exchange.Transfer
import org.junit.Assert.*
import org.junit.Test

class PaperTest {
    @Test fun legacyWallIsStillSelected(){
        val old=json.fromJson("""{"wallpaper":"old-key","opacity":92,"font":13,"sat":2}""",Style::class.java)
        assertTrue(old.photoVisible)
        assertEquals(Paper(),old.paper)
        assertEquals(92,old.opacity)
        assertEquals(13,old.font)
        assertEquals(2,old.sat)
        assertFalse(Style().photoVisible)
        assertEquals(KOI,Style().paper.preset)
    }
    @Test fun backgroundResetDoesNotChangeScheduleOptions(){
        val initial=Style(palette=2,showTime=false,showCountdown=false,sat=2,opacity=54)
        val custom=initial.newPhoto("local-picture")
        val builtin=custom.selectPaper(SEA)
        assertFalse(builtin.photoVisible)
        assertEquals("local-picture",builtin.wallpaper)
        assertFalse(builtin.removePhoto().photoVisible)
        assertEquals("",builtin.removePhoto().wallpaper)
        assertEquals(initial.copy(opacity=Style().opacity),custom.resetPaper())
        assertEquals(SEA,builtin.removePhoto().paper.preset)
    }
    @Test fun paperIsPerTermAndPhotoNeverLeavesDevice(){
        val p=Paper(zoom=157,x=43,y=90,blur=10,brightness=80,monochrome=false,texture=false)
        val t=Term(style=Style(wallpaper="private-wall-identifier",paper=p))
        val second=Term(style=Style().selectPaper(PINE))
        val before=Book(listOf(t,second))
        val bytes=Transfer.backup(before)
        assertFalse(String(bytes).contains("private-wall-identifier"))
        val after=Transfer.restore(bytes)
        assertEquals(p,after.active().style.paper)
        assertFalse(after.active().style.photoVisible)
        assertEquals(second,after.select(second.id).active())
        assertEquals(Style(),Transfer.receive(Transfer.share(t)).style)
        assertEquals(before,json.fromJson(json.toJson(before),Book::class.java).checked())
    }
    @Test fun limitBadSettings(){
        val p=Paper()
        listOf(p.copy(blur=-1),p.copy(blur=23),p.copy(strength=101),p.copy(zoom=99),
            p.copy(zoom=221),p.copy(x=-1),p.copy(y=101),p.copy(brightness=0),p.copy(preset=7)).forEach{bad->
            assertThrows(IllegalArgumentException::class.java){Book(listOf(Term(style=Style(paper=bad)))).checked()}
        }
    }
    @Test fun coverKeepsEdgesInsideSource(){
        for(ratio in listOf(1 to 1200,1080 to 2340,1600 to 900,1 to 1,4000 to 3)){
            for(focus in listOf(0,50,100)){
                for(z in listOf(100,220)){
                    val p=Paper(zoom=z,x=focus,y=focus)
                    val f=p.frame(ratio.first,ratio.second,1080,2210,true)
                    assertTrue(f.left<=0 && f.top<=0 && f.left+f.width>=1080 && f.top+f.height>=2210)
                    if(focus==0)assertEquals(0,f.left+f.top)
                    if(focus==100)assertEquals(1080+2210,f.left+f.width+f.top+f.height)
                    assertEquals(Paper().frame(ratio.first,ratio.second,1080,2210,false),p.frame(ratio.first,ratio.second,1080,2210,false))
                }
            }
        }
    }
    @Test fun blurKeepsUniformColorAndSoftensEdges(){
        val solid=IntArray(30){0xff628514.toInt()}
        val source=solid.copyOf()
        soften(solid,5,6,22)
        assertArrayEquals(source,solid)
        val test=intArrayOf(-1,-1,0xff000000.toInt(),-1,-1)
        soften(test,5,1,1)
        assertTrue(test[2] and 0xff in 1..254)
        assertEquals(test[1],test[3])
        assertEquals(test[0],test[4])
    }
}
