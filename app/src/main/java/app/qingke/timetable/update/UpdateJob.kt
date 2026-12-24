package app.qingke.timetable.update

import android.app.*
import android.app.job.*
import android.content.*
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import app.qingke.timetable.BuildConfig
import app.qingke.timetable.MainActivity
import app.qingke.timetable.R
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val OPEN_UPDATE="app.qingke.timetable.UPDATE"
private const val JOB_ID=12004
private const val CHANNEL="versions"
private val checking=Mutex()

fun Context.updateSettings():SharedPreferences=getSharedPreferences("updates",Context.MODE_PRIVATE)
fun SharedPreferences.cached():Release?=runCatching { parseRelease(getString("release",null)!!) }.getOrNull()
fun SharedPreferences.isDue(now:Long)=autoDue(now,getLong("checked",0),getLong("attempt",0))
fun SharedPreferences.enabled()=getBoolean("auto",true) && getBoolean("background",false)

suspend fun queryRelease(prefs:SharedPreferences,user:Boolean):Release=checking.withLock{
    val now=System.currentTimeMillis()
    if(!user && !prefs.isDue(now))prefs.cached()?.let{return@withLock it}
    prefs.edit { putLong("attempt",now) }
    val info=latest()
    currentCoroutineContext().ensureActive()
    prefs.edit {
        putLong("checked",System.currentTimeMillis())
        putString("release",info.manifest())
    }
    info
}

fun configureJob(ctx:Context,enabled:Boolean):Boolean{
    val scheduler=ctx.getSystemService(JobScheduler::class.java)
    if(!enabled){
        scheduler.cancel(JOB_ID)
        ctx.getSystemService(NotificationManager::class.java).cancel(JOB_ID)
        return true
    }
    return runCatching {
        if(scheduler.getPendingJob(JOB_ID)!=null)return true
        val job=JobInfo.Builder(JOB_ID,ComponentName(ctx,UpdateJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
            .setPeriodic(6*3600000L).build()
        scheduler.schedule(job)==JobScheduler.RESULT_SUCCESS
    }.getOrDefault(false)
}

fun dismissUpdate(ctx:Context){
    ctx.getSystemService(NotificationManager::class.java).cancel(JOB_ID)
}

class UpdateJob:JobService(){
    private var running:Job?=null
    override fun onStartJob(params:JobParameters):Boolean{
        val prefs=updateSettings()
        if(BuildConfig.DEBUG || !prefs.enabled() || !prefs.isDue(System.currentTimeMillis()))return false
        running=CoroutineScope(Dispatchers.Main).launch {
            try{
                val info=withContext(Dispatchers.IO){queryRelease(prefs,false)}
                if(prefs.enabled() && newer(info.version,BuildConfig.VERSION_NAME) &&
                    info.version!=prefs.getString("skip","") && info.version!=prefs.getString("notified","")){
                    val nm=getSystemService(NotificationManager::class.java)
                    val channel=NotificationChannel(CHANNEL,"版本更新",NotificationManager.IMPORTANCE_LOW)
                    nm.createNotificationChannel(channel)
                    if(nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL).importance!=NotificationManager.IMPORTANCE_NONE){
                        val intent=Intent(this@UpdateJob,MainActivity::class.java).setAction(OPEN_UPDATE)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        val open=PendingIntent.getActivity(this@UpdateJob,JOB_ID,intent,PendingIntent.FLAG_IMMUTABLE)
                        val update=NotificationCompat.Builder(this@UpdateJob,CHANNEL)
                            .setSmallIcon(R.drawable.ic_notification).setContentTitle("晴课 ${info.version} 可用")
                            .setContentText("查看更新内容并选择是否下载").setContentIntent(open).setAutoCancel(true).build()
                        nm.notify(JOB_ID,update)
                        prefs.edit { putString("notified",info.version) }
                    }
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){ /* Keep the last verified listing and retry on the next eligible check. */ }
            finally{if(isActive)jobFinished(params,false)}
        }
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean{
        running?.cancel()
        return updateSettings().enabled()
    }
}
