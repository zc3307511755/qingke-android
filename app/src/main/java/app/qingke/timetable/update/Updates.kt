package app.qingke.timetable.update

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.core.net.toUri
import androidx.core.content.edit
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import app.qingke.timetable.BuildConfig
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

@Suppress("DEPRECATION")
fun verifyInstaller(ctx:Context,file:File,version:String){
    val manager=ctx.packageManager
    val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installed=manager.getPackageInfo(ctx.packageName,flags)
    val apk=requireNotNull(manager.getPackageArchiveInfo(file.path,flags))
    fun signers(p:PackageInfo)=if(Build.VERSION.SDK_INT>=28)p.signingInfo?.apkContentsSigners?.toSet() else p.signatures?.toSet()
    val trusted=signers(installed)
    require(apk.packageName==ctx.packageName && apk.versionName==version)
    require(PackageInfoCompat.getLongVersionCode(apk)>PackageInfoCompat.getLongVersionCode(installed))
    require(!trusted.isNullOrEmpty() && signers(apk)==trusted)
}

enum class Phase { IDLE, CHECKING, CURRENT, AVAILABLE, DOWNLOADING, READY, FAILED }

class Updates(private val app:Application,private val scope:CoroutineScope){
    private val settings=app.updateSettings()
    private val dir=File(app.cacheDir,"updates")
    var background by mutableStateOf(settings.enabled())
        private set
    var automatic by mutableStateOf(settings.getBoolean("auto",true))
        private set
    var phase by mutableStateOf(Phase.IDLE)
        private set
    var release by mutableStateOf<Release?>(null)
        private set
    var error by mutableStateOf("")
        private set
    var notice by mutableStateOf(false)
    var received by mutableLongStateOf(0L)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var checked by mutableLongStateOf(settings.getLong("checked",0))
        private set
    private var job:Job?=null
    private var ready:File?=null
    private var manual=false
    private var generation=0

    private var initialized=false

    fun nextCheck(now:Long)=nextAutoCheck(now,checked,settings.getLong("attempt",0))
    var skipped by mutableStateOf(settings.getString("skip","").orEmpty())
        private set
    fun enableBackground(enabled:Boolean){
        if(enabled && !automatic)return
        background=configureJob(app,enabled) && enabled
        settings.edit { putBoolean("background",background) }
        if(enabled && !background)error="无法安排后台检查，请稍后重试。"
    }

    private fun clearFile(){
        settings.edit { remove("apk");remove("downloaded") }
        ready=null
    }
    fun resume(){
        // Android can clear scheduled jobs when the user force-stops the app.
        if(background && !configureJob(app,true)){
            enableBackground(false)
            error="系统无法恢复后台检查，请重新开启。"
        }
        if(phase==Phase.CHECKING || phase==Phase.DOWNLOADING)return
        val saved=settings.cached()
        checked=settings.getLong("checked",0)
        val candidate=saved?.takeIf{newer(it.version,BuildConfig.VERSION_NAME)}
        if(!initialized){
            initialized=true
            val name=settings.getString("apk",null)
            val old=runCatching{parseRelease(settings.getString("downloaded",null)!!)}.getOrNull()
            if(name!=null && name.matches(Regex("""[a-f0-9-]{36}\.apk""")) && old!=null &&
                newer(old.version,BuildConfig.VERSION_NAME) && (saved==null || saved.hash==old.hash)){
                release=old
                phase=Phase.CHECKING
                val file=File(dir,name)
                val number=++generation
                job=scope.launch{
                    try{
                        withContext(Dispatchers.IO){
                            recheck(old,file)
                            verifyInstaller(app,file,old.version)
                        }
                        if(number==generation){ready=file;phase=Phase.READY}
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){
                        if(number==generation){clearFile();phase=Phase.AVAILABLE;error="缓存安装包不可用，请重新下载。"}
                    }
                }
                return
            }
            if(name!=null)clearFile()
            scope.launch(Dispatchers.IO){
                dir.listFiles()?.filter{it.extension=="apk" && it.name!=settings.getString("apk",null) &&
                    System.currentTimeMillis()-it.lastModified()>86400000L}?.forEach{it.delete()}
            }
        }
        if(candidate!=null && candidate!=release){
            if(release?.hash!=candidate.hash)clearFile()
            release=candidate;phase=Phase.AVAILABLE;error=""
            notice=automatic && settings.getString("skip","")!=candidate.version &&
                settings.getString("shown","")!=candidate.version
        }
        if(candidate==null && saved!=null && phase!=Phase.FAILED){
            if(ready!=null)clearFile()
            release=null;phase=Phase.CURRENT;notice=false;dismissUpdate(app)
        }
        if(automatic && !BuildConfig.DEBUG && settings.isDue(System.currentTimeMillis()))check()
    }
    fun markSeen(){
        settings.edit{
            putString("shown",release?.version)
            putString("notified",release?.version)
            putLong("shownAt",System.currentTimeMillis())
        }
        dismissUpdate(app)
    }

    fun setAuto(enabled:Boolean){
        automatic=enabled
        settings.edit { putBoolean("auto",enabled) }
        if(!enabled && phase==Phase.CHECKING && !manual)cancel()
        if(!enabled){notice=false;enableBackground(false)} else if(phase!=Phase.READY)check()
    }
    fun check(user:Boolean=false){
        if(phase==Phase.DOWNLOADING)return
        if(phase==Phase.CHECKING){if(user)manual=true;return}
        val now=System.currentTimeMillis()
        if(!user && (BuildConfig.DEBUG || !automatic || !settings.isDue(now)))return
        manual=user
        val previous=release
        phase=Phase.CHECKING
        error=""
        notice=false
        val number=++generation
        job=scope.launch{
            try{
                val result=withContext(Dispatchers.IO){queryRelease(settings,user)}
                if(number!=generation)return@launch
                checked=settings.getLong("checked",0)
                if(previous?.hash!=result.hash)clearFile()
                val upgrade=newer(result.version,BuildConfig.VERSION_NAME)
                release=result.takeIf{upgrade}
                phase=if(!upgrade)Phase.CURRENT else if(ready!=null)Phase.READY else Phase.AVAILABLE
                notice=upgrade && !manual && automatic && settings.getString("skip","")!=result.version &&
                    settings.getLong("shownAt",0)<checked
                if(!upgrade)dismissUpdate(app)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){
                if(number==generation){
                    phase=if(ready!=null)Phase.READY else if(previous!=null)Phase.AVAILABLE else Phase.FAILED
                    error=if(previous!=null)"检查失败，仍显示上次获取的版本。" else "暂时无法获取版本信息，请检查网络或打开发布页。"
                }
            }
        }
    }
    fun skip(){
        markSeen()
        skipped=release?.version.orEmpty()
        settings.edit { putString("skip",skipped) }
        notice=false
    }
    fun undoSkip(){
        if(skipped!=release?.version)return
        skipped=""
        settings.edit { remove("skip");remove("notified");remove("shown") }
    }
    fun cancel(){
        ++generation
        job?.cancel()
        phase=if(ready!=null)Phase.READY else if(release!=null)Phase.AVAILABLE else Phase.IDLE
        error=""
    }
    fun download(){
        val info=release?:return
        if(phase==Phase.DOWNLOADING || phase==Phase.CHECKING)return
        val number=++generation
        notice=false;received=0L;progress=0f;phase=Phase.DOWNLOADING;error=""
        job=scope.launch {
            val file=File(dir,"${UUID.randomUUID()}.apk")
            try{
                withContext(Dispatchers.IO){
                    dir.mkdirs()
                    dir.listFiles()?.filter{System.currentTimeMillis()-it.lastModified()>86400000}?.forEach{it.delete()}
                    val task=currentCoroutineContext()
                    fetch(info,file){bytes->if(task.isActive){received=bytes;progress=bytes.toFloat()/info.size}}
                    ensureActive()
                    verifyInstaller(app,file,info.version)
                }
                if(number==generation){
                    settings.edit { putString("apk",file.name);putString("downloaded",info.manifest()) }
                    ready=file;phase=Phase.READY
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){
                if(number==generation){
                    phase=Phase.FAILED
                    error=if(e is IllegalArgumentException)"安装包校验未通过，已阻止安装。" else "下载失败，请检查网络或可用空间。"
                }
            }finally{
                if(file!=ready)withContext(NonCancellable+Dispatchers.IO){file.delete()}
            }
        }
    }
    fun install(ctx:Context){
        val file=ready?:return
        if(!file.exists()){clearFile();phase=Phase.FAILED;error="安装包已被系统清理，请重新下载。";return}
        runCatching{
            if(!ctx.packageManager.canRequestPackageInstalls()){
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,"package:${ctx.packageName}".toUri()))
            }else{
                val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".files",file)
                ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
        }.onFailure{error="无法打开系统安装程序，可前往发布页手动下载。"}
    }
}
