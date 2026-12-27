package app.qingke.timetable.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.edit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A single opt-in observation, with no class, account, device ID or room data. */
data class ClassTrial(
    val started:Long,val before:String,val after:String?,val seen:VisibleSurface?,
    val returned:Long,val ended:Boolean
){
    fun summary():String{
        fun time(at:Long)=Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        return buildList {
            add("本堂实测 · ${time(started)} 开始")
            add("离开前 · $before")
            if(after!=null)add("${time(returned)} 返回 · $after")
            add("用户目测 · "+(seen?.title?:"未记录"))
            if(ended)add("该次追踪已结束 · 屏幕上的消失时间需目测")
        }.joinToString("\n")
    }
}

object TrialStore {
    const val EXPIRE="qingke.trial.EXPIRE"
    private const val ttl=24*60*60*1000L
    private fun prefs(c:Context)=c.getSharedPreferences("class_trial",0)
    private fun alarms(c:Context)=c.getSystemService(AlarmManager::class.java)
    private fun expiry(c:Context)=PendingIntent.getBroadcast(c,19001,Intent(c,TrackAction::class.java).setAction(EXPIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun observation(c:Context):String{
        val limited=android.os.Build.VERSION.SDK_INT>=28 &&
            c.getSystemService(android.app.ActivityManager::class.java).isBackgroundRestricted
        return listOfNotNull(LessonNotice.status(c).observation(c.notificationsOK()),
            if(c.getSystemService(PowerManager::class.java).isPowerSaveMode)"省电开启" else "省电关闭",
            if(limited)"后台受限" else null,if(!c.exactOK())"非精确刷新" else null).joinToString(" · ")
    }
    @Synchronized fun begin(c:Context):Boolean{
        val live=c.getSharedPreferences("alarms",0)
        val token=live.getString("token",null)?:return false
        val now=System.currentTimeMillis()
        if(live.getLong("until",0)<=now)return false
        val before=observation(c)
        prefs(c).edit{
            clear()
            putLong("started",now)
            putString("before",before)
            // Random tracking-session nonce is used for correlation only, never exported.
            putString("session",token)
        }
        runCatching{alarms(c).set(AlarmManager.RTC,now+ttl,expiry(c))}
        return true
    }
    @Synchronized fun read(c:Context,now:Long=System.currentTimeMillis()):ClassTrial?{
        val p=prefs(c)
        val at=p.getLong("started",0)
        if(at==0L)return null
        if(now<at || now-at>=ttl){clear(c);return null}
        val live=c.getSharedPreferences("alarms",0)
        val ended=live.getString("token",null)!=p.getString("session","") || live.getLong("until",0)<=now
        return ClassTrial(at,p.getString("before","").orEmpty(),p.getString("after",null),
            VisibleSurface.entries.find{it.name==p.getString("seen",null)},p.getLong("returned",0),ended)
    }
    @Synchronized fun returnToApp(c:Context){
        val trial=read(c)?:return
        if(trial.after!=null)return
        val status=if(trial.ended)"原追踪已结束" else observation(c)
        prefs(c).edit{putString("after",status);putLong("returned",System.currentTimeMillis())}
    }
    @Synchronized fun mark(c:Context,started:Long,surface:VisibleSurface?){
        if(read(c)?.started==started)prefs(c).edit{putString("seen",surface?.name)}
    }
    @Synchronized fun clear(c:Context){
        prefs(c).edit{clear()}
        runCatching{alarms(c).cancel(expiry(c))}
    }
}
