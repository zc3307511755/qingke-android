package app.qingke.timetable.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.PowerManager
import androidx.core.content.edit
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun time(at:Long,seconds:Boolean=true)=Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern(if(seconds)"HH:mm:ss" else "HH:mm"))

enum class LockView(val title:String){VISIBLE("可见"),PRIVATE("仅摘要"),NONE("没有看到")}

data class PhaseRecord(val phase:TrialPhase,val processed:Long?,val status:String?,
                       val seen:VisibleSurface?,val lock:LockView?){
    val label get()="${time(phase.at,false)}  ${phase.type.title}"
    fun system(now:Long):String=when{
        processed!=null -> "${time(processed)} · ${status?:"未知"}"
        phase.at>now -> "未到时间"
        else -> "未知 · 未记录到处理"
    }
    fun observations()="桌面 ${seen?.title?:"未测试"} · 锁屏 ${lock?.title?:"未测试"}"
}

/** One local opt-in trial. No lesson identifier, notification body or device ID. */
data class ClassTrial(
    val started:Long,val before:String,val after:String?,val seen:VisibleSurface?,
    val returned:Long,val ended:Boolean,val phases:List<PhaseRecord>,val reason:TrialEnd?,val stopped:Long
){
    fun summary(now:Long=System.currentTimeMillis())=buildList {
        add("本堂实测 · ${time(started)} 开始记录")
        add("离开前 · $before")
        if(after!=null)add("${time(returned)} 首次返回 · $after")
        if(phases.isEmpty())add("用户目测 · "+(seen?.title?:"未测试"))
        for(row in phases){
            add("${row.label} · ${row.system(now)}")
            add(row.observations())
        }
        if(ended)add((if(stopped>0)"${time(stopped)} " else "")+
            "追踪结束 · ${reason?.title?:"原因未知"}，实际消失时间需目测")
    }.joinToString("\n")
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
    private fun plan(p:SharedPreferences)=p.getStringSet("plan",emptySet()).orEmpty().mapNotNull{key->
        val type=PhaseType.entries.find{it.name==key.substringBefore('@')}?:return@mapNotNull null
        TrialPhase(type,key.substringAfter('@').toLongOrNull()?:return@mapNotNull null)
    }.sortedBy{it.at}
    private fun active(p:SharedPreferences,token:String)=p.getString("session",null)==token && !p.contains("stopped")
    private fun SharedPreferences.Editor.sample(phase:TrialPhase,at:Long,value:String){
        putLong("time:${phase.key}",at)
        putString("status:${phase.key}",value)
    }
    @Synchronized fun begin(c:Context):Boolean{
        val live=c.getSharedPreferences("alarms",0)
        val token=live.getString("token",null)?:return false
        val key=live.getString("tracking",null)?:return false
        val now=System.currentTimeMillis()
        val book=Store.get(c).state.value?:return false
        val lesson=book.liveTarget(key,now)?:return false
        if(live.getLong("until",0)<=now)return false
        val before=observation(c)
        val phases=lesson.phases(book.active())
        prefs(c).edit{
            clear()
            putLong("started",now)
            putString("before",before)
            putString("session",token)
            putStringSet("plan",phases.map{it.key}.toSet())
            // Joining midway does not fill in past events.
            phases.lastOrNull{it.at<=now}?.let{sample(it,now,before)}
        }
        runCatching{alarms(c).set(AlarmManager.RTC,now+ttl,expiry(c))}
        return true
    }
    // Invoked only by existing notification updates. No new alarm or polling.
    @Synchronized fun record(c:Context,token:String,t:Term,l:Lesson,now:Long){
        val p=prefs(c)
        if(!active(p,token))return
        if(now-p.getLong("started",0) !in 0 until ttl){clear(c);return}
        val stages=l.phases(t)
        val ids=stages.map{it.key}.toSet()
        if(ids!=p.getStringSet("plan",emptySet()))p.edit{putStringSet("plan",ids)}
        val step=stages.lastOrNull{it.at<=now}?:return
        if(step.type==PhaseType.END || p.contains("time:${step.key}"))return
        val status=observation(c)
        p.edit{sample(step,now,status)}
    }
    @Synchronized fun finish(c:Context,token:String,reason:TrialEnd,now:Long=System.currentTimeMillis()){
        val p=prefs(c)
        if(!active(p,token))return
        if(now-p.getLong("started",0) !in 0 until ttl){clear(c);return}
        val end=plan(p).lastOrNull{it.type==PhaseType.END}
        p.edit{
            putLong("stopped",now)
            putString("reason",reason.name)
            if(end!=null && now>=end.at && reason==TrialEnd.FINISHED)sample(end,now,"已处理下课")
        }
    }
    @Synchronized fun read(c:Context,now:Long=System.currentTimeMillis()):ClassTrial?{
        val p=prefs(c)
        val at=p.getLong("started",0)
        if(at==0L)return null
        if(now<at || now-at>=ttl){clear(c);return null}
        val live=c.getSharedPreferences("alarms",0)
        val stopped=p.getLong("stopped",0)
        val ended=stopped>0 || live.getString("token",null)!=p.getString("session","") || live.getLong("until",0)<=now
        fun surface(key:String)=VisibleSurface.entries.find{it.name==p.getString(key,null)}
        val rows=plan(p).filter{stopped==0L || it.at<=stopped}.map{phase->
            val k=phase.key
            PhaseRecord(phase,p.getLong("time:$k",0).takeIf{it>0},p.getString("status:$k",null),
                surface("seen:$k"),LockView.entries.find{it.name==p.getString("lock:$k",null)})
        }
        return ClassTrial(at,p.getString("before","").orEmpty(),p.getString("after",null),
            surface("seen"),p.getLong("returned",0),ended,rows,
            TrialEnd.entries.find{it.name==p.getString("reason",null)},stopped)
    }
    @Synchronized fun returnToApp(c:Context){
        val trial=read(c)?:return
        if(trial.after!=null)return
        val status=if(trial.ended)"原追踪已结束" else observation(c)
        prefs(c).edit{putString("after",status);putLong("returned",System.currentTimeMillis())}
    }
    @Synchronized fun mark(c:Context,started:Long,surface:VisibleSurface?,phase:TrialPhase?=null){
        val saved=read(c)?.takeIf{it.started==started}?:return
        val now=System.currentTimeMillis()
        val target=phase?:saved.phases.lastOrNull{it.phase.at<=now}?.phase
        if(target!=null && (target.at>now || saved.phases.none{it.phase==target}))return
        prefs(c).edit{
            if(phase==null)putString("seen",surface?.name)
            if(target!=null)putString("seen:${target.key}",surface?.name)
        }
    }
    @Synchronized fun markLock(c:Context,started:Long,phase:TrialPhase,value:LockView?){
        val saved=read(c)?.takeIf{it.started==started}?:return
        if(phase.at<=System.currentTimeMillis() && saved.phases.any{it.phase==phase}){
            prefs(c).edit{putString("lock:${phase.key}",value?.name)}
        }
    }
    @Synchronized fun clear(c:Context){
        prefs(c).edit{clear()}
        runCatching{alarms(c).cancel(expiry(c))}
    }
}
