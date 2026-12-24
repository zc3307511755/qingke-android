package app.qingke.timetable.update

import java.io.ByteArrayOutputStream
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ReleaseTest {
    private val hash="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val release=Release("1.2.0","新功能",3,hash)

    @Test fun numericVersions(){
        assertTrue(newer("1.10.0","1.9.9"))
        assertTrue(newer("2.0.0","1.99.99"))
        assertFalse(newer("1.1.0","1.1.0-dev"))
        assertFalse(newer("1.0.9","1.1.0"))
        listOf("1.2","1.10.2-alpha","1.2.3/../","1.2.03").forEach{
            assertThrows(IllegalArgumentException::class.java){newer(it,"1.1.0")}
        }
    }
    @Test fun checkIntervalAndClockReset(){
        assertTrue(checkDue(1,0))
        assertFalse(checkDue(86400001,2))
        assertTrue(checkDue(86400002,2))
        assertTrue(checkDue(1,2))
    }
    @Test fun nextEligibleCheckIsTheLaterDeadline(){
        val hour=3600000L
        assertEquals(25*hour,nextAutoCheck(2*hour,hour,hour))
        assertEquals(25*hour,nextAutoCheck(3*hour,hour,2*hour))
        assertEquals(26*hour+hour/2,nextAutoCheck(26*hour,hour,26*hour))
        assertEquals(27*hour,nextAutoCheck(27*hour,hour,26*hour))
        assertEquals(hour,nextAutoCheck(hour,3*hour,4*hour))
        assertEquals(hour,nextAutoCheck(hour,0,0))
    }

    @Test fun release14RemainsReadableFor13(){
        val current=Release("1.4.0","晴课纸墨",42,hash)
        val manifest=current.manifest()
        assertEquals(current,parseRelease(manifest))
        assertTrue(newer(current.version,"1.3.0"))
        assertFalse(newer(current.version,"1.4.0"))
        assertEquals("https://github.com/zc3307511755/qingke-android/releases/download/v1.4.0/QingKe-1.4.0.apk",current.url)
    }

    @Test fun fixedPathAndLimits(){
        val manifest="""{"version":"1.2.0","notes":"新功能","sha256":"$hash","size":3,"url":"https://example.org"}"""
        assertEquals(release,parseRelease(manifest))
        assertEquals("$RELEASES/download/v1.2.0/QingKe-1.2.0.apk",release.url)
        assertThrows(IllegalArgumentException::class.java){parseRelease(manifest.replace(hash,"wrong"))}
        assertThrows(IllegalArgumentException::class.java){release.copy(size=MAX_SIZE+1)}
        assertThrows(IllegalArgumentException::class.java){release.copy(size=0)}
    }
    @Test fun apiFallbackChecksAssetAndPublication(){
        val body="""{"draft":false,"prerelease":false,"tag_name":"v1.2.0","body":"新功能",
          "assets":[{"name":"QingKe-1.2.0.apk","digest":"sha256:$hash","size":3,"state":"uploaded","browser_download_url":"${release.url}"}]}"""
        assertEquals(release,parseRelease(body))
        assertEquals(release,parseRelease(body.replace("新功能","## **[新功能](https://example.org)**")))
        for(bad in listOf(body.replace("false","true"),body.replace("uploaded","starter"),body.replace("github.com","example.org"))){
            assertThrows(IllegalArgumentException::class.java){parseRelease(bad)}
        }
    }
    @Test fun httpsOnly(){
        assertTrue(accepted(URL(release.url)))
        assertTrue(accepted(URL("https://release-assets.githubusercontent.com/path")))
        for(url in listOf("http://github.com","https://github.com.example.org","https://github.com:444","https://user@github.com")){
            assertFalse(accepted(URL(url)))
        }
    }
    @Test fun exactContentOnly(){
        fun test(body:String)=runBlocking {
            val out=ByteArrayOutputStream()
            var last=0f
            writeChecked(release,body.byteInputStream(),out){last=it}
            assertEquals(1f,last,0f)
            assertEquals("abc",out.toString("UTF-8"))
        }
        test("abc")
        for(body in listOf("ab","abd","abcd")){
            assertThrows(IllegalArgumentException::class.java){test(body)}
        }
    }
}
