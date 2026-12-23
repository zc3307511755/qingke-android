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
    private val settings=app.getSharedPreferences("updates",Context.MODE_PRIVATE)
    var automatic by mutableStateOf(settings.getBoolean("auto",true))
        private set
    var phase by mutableStateOf(Phase.IDLE)
        private set
    var release by mutableStateOf<Release?>(null)
        private set
    var error by mutableStateOf("")
        private set
    var notice by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
        private set
    var checked by mutableLongStateOf(settings.getLong("checked",0))
        private set
    private var job:Job?=null
    private var ready:File?=null
    private var manual=false
    private var generation=0

    fun setAuto(enabled:Boolean){
        automatic=enabled
        settings.edit { putBoolean("auto",enabled) }
        if(!enabled && phase==Phase.CHECKING && !manual)cancel()
        if(!enabled)notice=false
    }
    fun check(user:Boolean=false){
        if(phase==Phase.DOWNLOADING || phase==Phase.READY)return
        if(phase==Phase.CHECKING){if(user)manual=true;return}
        val now=System.currentTimeMillis()
        if(!user && (BuildConfig.DEBUG || !automatic || !checkDue(now,settings.getLong("attempt",0))))return
        manual=user
        release=null
        phase=Phase.CHECKING
        error=""
        notice=false
        settings.edit { putLong("attempt",now) }
        val number=++generation
        job=scope.launch{
            try{
                val result=withContext(Dispatchers.IO){latest()}
                if(number!=generation)return@launch
                checked=System.currentTimeMillis()
                settings.edit { putLong("checked",checked) }
                val upgrade=newer(result.version,BuildConfig.VERSION_NAME)
                release=result.takeIf{upgrade}
                phase=if(upgrade)Phase.AVAILABLE else Phase.CURRENT
                notice=upgrade && !manual && automatic && settings.getString("skip","")!=result.version
            }catch(e:CancellationException){throw e}
            catch(_:Exception){
                if(number==generation){
                    phase=Phase.FAILED
                    error="暂时无法获取版本信息，请检查网络或打开发布页。"
                }
            }
        }
    }
    fun skip(){
        settings.edit { putString("skip",release?.version) }
        notice=false
    }
    fun cancel(){
        ++generation
        job?.cancel()
        phase=if(release!=null)Phase.AVAILABLE else Phase.IDLE
        error=""
    }
    fun download(){
        val info=release?:return
        if(phase==Phase.DOWNLOADING || phase==Phase.CHECKING)return
        val number=++generation
        notice=false;progress=0f;phase=Phase.DOWNLOADING;error=""
        job=scope.launch {
            val dir=File(app.cacheDir,"updates")
            val file=File(dir,"${UUID.randomUUID()}.apk")
            try{
                withContext(Dispatchers.IO){
                    dir.mkdirs()
                    dir.listFiles()?.filter{System.currentTimeMillis()-it.lastModified()>86400000}?.forEach{it.delete()}
                    val task=currentCoroutineContext()
                    fetch(info,file){p->if(task.isActive)progress=p}
                    ensureActive()
                    verifyInstaller(app,file,info.version)
                }
                if(number==generation){ready=file;phase=Phase.READY}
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
        if(!file.exists()){phase=Phase.FAILED;error="安装包已被系统清理，请重新下载。";return}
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
