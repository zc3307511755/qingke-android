package app.qingke.timetable.update

import com.google.gson.JsonObject
import app.qingke.timetable.data.json
import java.io.*
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

const val PROJECT="zc3307511755/qingke-android"
const val RELEASES="https://github.com/$PROJECT/releases"
const val MAX_SIZE=220_000_000L
private const val DAY=86_400_000L
fun checkDue(now:Long,previous:Long)=previous<=0L || now<previous || now-previous>=DAY

// An unsuccessful attempt should not suppress checks for a full day.
fun nextAutoCheck(now:Long,success:Long,attempt:Long):Long {
    val daily=if(checkDue(now,success))now else success+DAY
    val retry=if(attempt>success && attempt<=now)attempt+30*60000L else now
    return maxOf(now,daily,retry)
}
fun autoDue(now:Long,success:Long,attempt:Long)=nextAutoCheck(now,success,attempt)<=now

fun Release.manifest():String=json.toJson(JsonObject().apply{
    addProperty("version",version)
    addProperty("notes",message)
    addProperty("size",size)
    addProperty("sha256",hash)
})
suspend fun recheck(info:Release,file:File){
    require(file.length()==info.size)
    file.inputStream().use { input->
        writeChecked(info,input,object:OutputStream(){
            override fun write(b:Int){}
            override fun write(bytes:ByteArray,off:Int,len:Int){}
        }){}
    }
}

private fun parts(value:String):List<Int>{
    require(Regex("""(?:0|[1-9]\d{0,5})\.(?:0|[1-9]\d{0,5})\.(?:0|[1-9]\d{0,5})""").matches(value))
    return value.split(".").map(String::toInt)
}
fun newer(candidate:String,current:String):Boolean{
    val a=parts(candidate)
    val b=parts(current.removeSuffix("-dev"))
    return (0..2).firstOrNull{a[it]!=b[it]}?.let{a[it]>b[it]}?:false
}

data class Release(val version:String,val message:String,val size:Long,val hash:String){
    init{
        parts(version)
        require(size in 1..MAX_SIZE && hash.matches(Regex("[a-f0-9]{64}")))
    }
    val filename get()="QingKe-$version.apk"
    val url get()="$RELEASES/download/v$version/$filename"
}
fun parseRelease(raw:String):Release {
    val obj=json.fromJson(raw,JsonObject::class.java)
    if(!obj.has("tag_name")){
        return Release(obj["version"].asString,obj["notes"].asString.take(2000),obj["size"].asLong,obj["sha256"].asString)
    }
    require(!obj["draft"].asBoolean && !obj["prerelease"].asBoolean)
    val tag=obj["tag_name"].asString
    require(tag.startsWith('v'))
    val v=tag.drop(1)
    val asset=obj["assets"].asJsonArray.map{it.asJsonObject}.single{it["name"].asString=="QingKe-$v.apk"}
    val digest=asset["digest"].asString
    require(digest.startsWith("sha256:") && asset["state"].asString=="uploaded")
    val notes=obj.get("body")?.takeUnless{it.isJsonNull}?.asString.orEmpty().take(2000)
        .replace(Regex("""(?m)^#{1,6} +"""),"").replace("**","").replace("`","")
        .replace(Regex("""\[([^\]\n]+)]\(https://[^\s)]+\)"""),"$1").trim()
    val info=Release(v,notes,asset["size"].asLong,digest.drop(7))
    require(info.url==asset["browser_download_url"].asString)
    return info
}

internal fun accepted(u:URL):Boolean=u.protocol=="https" && u.userInfo==null && u.port in listOf(-1,443) &&
    u.host.lowercase(Locale.ROOT) in setOf("github.com","api.github.com","release-assets.githubusercontent.com","objects.githubusercontent.com")
private suspend fun <T> request(url:String,block:suspend (InputStream)->T):T{
    var next=URL(url)
    repeat(5){
        coroutineContext.ensureActive()
        require(accepted(next))
        val conn=next.openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects=false
            conn.connectTimeout=10000
            conn.readTimeout=22000
            conn.useCaches=false
            conn.setRequestProperty("User-Agent","QingKe-Android")
            conn.setRequestProperty("Accept-Encoding","identity")
            when(val code=conn.responseCode){
                in listOf(301,302,303,307,308)->next=URL(next,requireNotNull(conn.getHeaderField("Location")))
                200->return conn.inputStream.use{block(it)}
                else->throw IOException("HTTP $code")
            }
        }finally{conn.disconnect()}
    }
    throw IOException("Redirect limit")
}

suspend fun latest():Release {
    var error:Exception?=null
    for(url in listOf("$RELEASES/latest/download/qingke-update.json","https://api.github.com/repos/$PROJECT/releases/latest")){
        try {
            return request(url){stream->
                val out=ByteArrayOutputStream()
                val buffer=ByteArray(8192)
                while(true){
                    coroutineContext.ensureActive()
                    val count=stream.read(buffer)
                    if(count<0)break
                    require(out.size()+count<=256_000)
                    out.write(buffer,0,count)
                }
                parseRelease(out.toString("UTF-8"))
            }
        }catch(e:Exception){coroutineContext.ensureActive();error=e}
    }
    throw error?:IOException()
}
suspend fun writeChecked(info:Release,input:InputStream,output:OutputStream,progress:(Float)->Unit)=streamChecked(info,input,output){progress(it.toFloat()/info.size)}
private suspend fun streamChecked(info:Release,input:InputStream,output:OutputStream,progress:(Long)->Unit){
    val digest=MessageDigest.getInstance("SHA-256")
    val buf=ByteArray(65536)
    var total=0L
    var percent=-1
    while(true){
        coroutineContext.ensureActive()
        val n=input.read(buf)
        if(n<0)break
        total+=n
        require(total<=info.size)
        digest.update(buf,0,n)
        output.write(buf,0,n)
        val value=(total*100/info.size).toInt()
        if(value!=percent){percent=value;progress(total)}
    }
    require(total==info.size && digest.digest().joinToString(""){"%02x".format(Locale.ROOT,it)}==info.hash)
}
suspend fun fetch(info:Release,file:File,progress:(Long)->Unit){
    request(info.url){stream->file.outputStream().use{streamChecked(info,stream,it,progress)}}
}
