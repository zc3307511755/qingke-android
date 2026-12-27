package app.qingke.timetable.system

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import app.qingke.timetable.MainActivity
import app.qingke.timetable.R
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

class TrackAction:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action==TrialStore.EXPIRE){TrialStore.read(context);return}
        if(LessonNotice.isProgress(intent)){
            val pending=goAsync()
            CoroutineScope(Dispatchers.IO).launch{
                try{
                    runCatching{
                        val store=Store.get(context)
                        store.load()
                        store.state.value?.let{LessonNotice.reconcile(context,it,context.notificationsOK(),System.currentTimeMillis())}
                    }
                }finally{pending.finish()}
            }
            return
        }
        val data=intent.data ?: return
        when(data.host){
            "unpin" -> LessonNotice.stop(context,data.lastPathSegment.orEmpty())
            "swipe" -> LessonNotice.stop(context,data.lastPathSegment.orEmpty(),TrialEnd.DISMISSED)
            "dismiss" -> {
                val key=data.lastPathSegment?:return
                if(!key.startsWith("live:c-") && !key.startsWith("c-"))return
                context.getSharedPreferences("alarms",0).edit {
                    putString("dismiss:$key",intent.getLongExtra("at",0).toString())
                }
            }
        }
    }
}

object LessonNotice{
    private const val channel="lessons"
    private const val tracking="tracking"
    private const val tag="pinned-course"
    private const val id=15015
    private const val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    private fun manager(ctx:Context)=ctx.getSystemService(NotificationManager::class.java)
    private fun state(ctx:Context)=ctx.getSharedPreferences("alarms",0)
    private fun uri(host:String,key:String)=Uri.Builder().scheme("qingke").authority(host).appendPath(key).build()
    fun open(ctx:Context,t:Term,l:Lesson)=PendingIntent.getActivity(ctx,0,
        Intent(ctx,MainActivity::class.java).setData(uri("class",t.id+"/"+l.key))
            .putExtra("tab",1).putExtra("term",t.id).putExtra("lesson",l.key)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),flags)
    fun dismiss(ctx:Context,key:String,at:Long)=PendingIntent.getBroadcast(ctx,0,
        Intent(ctx,TrackAction::class.java).setData(uri("dismiss",key).buildUpon().appendQueryParameter("at",at.toString()).build())
            .putExtra("at",at),flags)
    fun description(t:Term,l:Lesson)=buildString{
        appendLine("${l.date.pretty()}  ·  ${l.course.timeRange(t)}  ${if(l.course.customStart>=0)"自定义" else l.course.periodText()}")
        if(t.style.showRoom)append(l.course.room.ifBlank{"地点待定"})
        else append("课程详情")
        if(l.course.teacher.isNotBlank())append("  ·  ${l.course.teacher}")
        if(l.moved)append("  ·  已调课")
    }
    private fun base(ctx:Context)=NotificationCompat.Builder(ctx,channel)
        .setSmallIcon(R.drawable.ic_notification).setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(NotificationCompat.Builder(ctx,channel).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("晴课").setContentText("解锁查看课程信息").build())
    private fun ensureChannel(ctx:Context){
        manager(ctx).createNotificationChannel(NotificationChannel(channel,"课前与日程提醒",NotificationManager.IMPORTANCE_HIGH))
    }
    fun standard(ctx:Context,t:Term,a:Alert,now:Long,end:Long,silent:Boolean=false):Notification{
        val l=requireNotNull(a.lesson)
        return base(ctx).apply{if(!a.finish)setDeleteIntent(dismiss(ctx,a.key,a.millis()))}
            .setSilent(silent).setContentTitle(a.title).setContentText(a.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(description(t,l)))
            .setContentIntent(open(ctx,t,l)).setAutoCancel(true).setWhen(a.millis())
            .setTimeoutAfter(if(a.finish)(a.millis()+600000L-now).coerceAtLeast(1) else (end-now).coerceAtLeast(1)).build()
    }
    fun test(ctx:Context):Boolean=runCatching{
        if(!ctx.notificationsOK())return false
        ensureChannel(ctx)
        val n=base(ctx).setContentTitle("晴课 · 测试通知")
            .setContentText("这是一条测试提醒，60 秒后自动消失")
            .setWhen(System.currentTimeMillis()+60000).setUsesChronometer(true)
            .setChronometerCountDown(true).setTimeoutAfter(60000).setAutoCancel(true)
            .setContentIntent(openApp(ctx,15016,2)).build()
        manager(ctx).notify("test",15016,n)
        true
    }.getOrDefault(false)

    private const val tick="qingke.tracking.PROGRESS"
    private fun tickIntent(ctx:Context)=PendingIntent.getBroadcast(ctx,17018,
        Intent(ctx,TrackAction::class.java).setAction(tick),flags)

    fun pinned(ctx:Context,t:Term,l:Lesson)=state(ctx).getString(tracking,null)==l.trackingKey(t) &&
        System.currentTimeMillis() in l.window(t)

    fun supportsChip(ctx:Context)=Build.VERSION.SDK_INT>=36 &&
        runCatching{manager(ctx).canPostPromotedNotifications()}.getOrDefault(false)

    private fun current(ctx:Context)=manager(ctx).activeNotifications
        .firstOrNull{it.tag==tag && it.id==id}?.notification

    /** A request or permission alone never proves the system promoted a particular notification. */
    fun status(ctx:Context):TrackingReport {
        val prefs=state(ctx)
        val active=prefs.contains(tracking) && prefs.getLong("until",0)>System.currentTimeMillis()
        val permitted=supportsChip(ctx)
        val requested=active && prefs.getBoolean("promotionRequested",false)
        val structural=if(active && prefs.contains("promotable"))prefs.getBoolean("promotable",false) else null
        val level=manager(ctx).getNotificationChannel(channel)?.importance
        val actual=when{
            !active -> Presentation.IDLE
            else -> runCatching {
                val n=current(ctx)
                when{
                    n==null -> Presentation.UNKNOWN
                    Build.VERSION.SDK_INT>=36 && n.flags and Notification.FLAG_PROMOTED_ONGOING!=0 -> Presentation.PROMOTED
                    else -> Presentation.NORMAL
                }
            }.getOrDefault(Presentation.UNKNOWN)
        }
        return TrackingReport(actual,requested,permitted,structural,level)
    }

    private val widgets=CoroutineScope(Dispatchers.IO)
    private fun redraw(ctx:Context){
        val app=ctx.applicationContext
        widgets.launch{runCatching{
            if(Widgets.all(app).any{it.second!=WidgetKind.WEEK}){
                val store=Store.get(app)
                store.load()
                store.state.value?.let{Widgets.drawAll(app,it)}
            }
        }}
    }

    @Synchronized fun stop(ctx:Context,token:String?=null,reason:TrialEnd=TrialEnd.STOPPED){
        val now=System.currentTimeMillis()
        if(token!=null && token!=state(ctx).getString("token",null))return
        val hadTrack=state(ctx).contains(tracking)
        state(ctx).getString("token",null)?.let{session->
            val until=state(ctx).getLong("until",0)
            TrialStore.finish(ctx,session,if(until>0 && now>=until)TrialEnd.FINISHED else reason,now)
        }
        state(ctx).edit{
            remove(tracking);remove("token");remove("until");remove("promotable");remove("promotionRequested")
        }
        manager(ctx).cancel(tag,id)
        ctx.getSystemService(AlarmManager::class.java).cancel(tickIntent(ctx))
        if(hadTrack)redraw(ctx)
    }

    /** Called only from an explicit action on an ongoing class. */
    @Synchronized fun pin(ctx:Context,book:Book,l:Lesson):Boolean=runCatching{
        val t=book.active()
        val now=System.currentTimeMillis()
        if(!ctx.notificationsOK() || book.liveTarget(l.trackingKey(t),now)!=l)return false
        ensureChannel(ctx)
        post(ctx,t,l,now,newId(),true,display(t,l,now))
        redraw(ctx)
        true
    }.getOrDefault(false)

    /** Re-evaluate a live notification only after an explicit retry, never restore a dismissal. */
    @Synchronized fun retry(ctx:Context):Boolean=runCatching{
        val prefs=state(ctx)
        val token=prefs.getString("token",null)?:return false
        val key=prefs.getString(tracking,null)?:return false
        val book=Store.get(ctx).state.value?:return false
        val now=System.currentTimeMillis()
        val l=book.liveTarget(key,now)?:return false
        if(!ctx.notificationsOK() || !supportsChip(ctx) || current(ctx)==null ||
            status(ctx).actual!=Presentation.NORMAL || now>=prefs.getLong("until",0))return false
        val table=book.active()
        post(ctx,table,l,now,token,true,display(table,l,now))
        true
    }.getOrDefault(false)

    private data class Display(val detail:String,val next:Long?,val phase:String?)
    private fun display(t:Term,l:Lesson,now:Long):Display{
        val zone=ZoneId.systemDefault()
        val local=Instant.ofEpochMilli(now).atZone(zone)
        val moment=t.moment(t.lessons(),local.toLocalDate(),local.hour*60+local.minute,l.trackingKey(t))
        // Some promoted cards only render two lines. Put the destination before optional metadata.
        val phase=moment.segment?.label
        val detail=if(phase!=null){
            val room=l.course.visibleRoom(t)
            listOf(phase, room, l.course.timeRange(t), if(l.moved)"已调课" else "")
                .filter{it.isNotBlank()}.joinToString(" · ") + (moment.preview?.let{"\n$it"}?:"")
        }else if(moment.preview==null)description(t,l) else {
            val current=listOf(l.course.timeRange(t),l.course.visibleRoom(t),if(l.moved)"已调课" else "")
            current.filter{it.isNotBlank()}.joinToString(" · ")+"\n"+moment.preview
        }
        val next=moment.nextChange?.let{l.date.atStartOfDay().plusMinutes(it.toLong()).atZone(zone).toInstant().toEpochMilli()}
        return Display(detail,next,phase)
    }

    private fun schedule(ctx:Context,window:LessonWindow,now:Long,display:Display){
        // Use non-waking alarms. The chronometer and expiry are managed by Android.
        val at=minOf(window.nextTick(now)?:window.end,display.next?.takeIf{it>now}?:window.end)
        val am=ctx.getSystemService(AlarmManager::class.java)
        val pi=tickIntent(ctx)
        if(ctx.exactOK()){
            try{am.setExact(AlarmManager.RTC,at,pi);return}catch(_:SecurityException){ /* permission changed */ }
        }
        am.set(AlarmManager.RTC,at,pi)
    }

    private fun post(ctx:Context,t:Term,l:Lesson,now:Long,token:String,initial:Boolean,display:Display){
        val window=l.window(t)
        val unpin=PendingIntent.getBroadcast(ctx,0,Intent(ctx,TrackAction::class.java)
            .setData(uri("unpin",token)),flags)
        val swipe=PendingIntent.getBroadcast(ctx,0,Intent(ctx,TrackAction::class.java)
            .setData(uri("swipe",token)),flags)
        val line=listOfNotNull(display.phase,l.course.visibleRoom(t),l.course.timeRange(t)).filter{it.isNotBlank()}.joinToString(" · ")
        val builder=base(ctx).setContentTitle(l.course.name).setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(display.detail))
            .setWhen(window.end).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setSubText("距下课").setTimeoutAfter((window.end-now).coerceAtLeast(1)).setOngoing(true)
            .setProgress(100,window.percent(now),false)
            .setDeleteIntent(swipe).setContentIntent(open(ctx,t,l))
            .addAction(R.drawable.ic_notification,"停止追踪",unpin)
            .setSilent(true)
        val nm=manager(ctx)
        val prefs=state(ctx)
        val eligible=Build.VERSION.SDK_INT>=36 && supportsChip(ctx) &&
            (nm.getNotificationChannel(channel)?.importance?:0)>NotificationManager.IMPORTANCE_MIN &&
            (initial || prefs.getBoolean("promotionRequested",false))
        // Leave shortCriticalText unset so a promoted chip can use the live system countdown.
        // Probe a local candidate independently of permission. Never post it without eligibility.
        val candidate=builder.setRequestPromotedOngoing(Build.VERSION.SDK_INT>=36).build()
        val structure=if(Build.VERSION.SDK_INT>=36)runCatching{candidate.hasPromotableCharacteristics()}.getOrNull() else null
        var request=eligible && structure==true
        if(request){
            request=runCatching{nm.notify(tag,id,candidate)}.isSuccess
        }
        if(!request)nm.notify(tag,id,builder.setRequestPromotedOngoing(false).build())
        prefs.getString("token",null)?.takeIf{it!=token}?.let{TrialStore.finish(ctx,it,TrialEnd.SWITCHED,now)}
        prefs.edit{
            putString(tracking,l.trackingKey(t));putString("token",token);putLong("until",window.end)
            putBoolean("promotionRequested",request)
            if(structure!=null)putBoolean("promotable",structure) else remove("promotable")
        }
        val ordinary="c-${t.id}-${l.key}"
        nm.cancel(ordinary,ordinary.hashCode())
        nm.cancel("live:$ordinary",ordinary.hashCode())
        schedule(ctx,window,now,display)
    }

    @Synchronized fun reconcile(ctx:Context,book:Book,allowed:Boolean,now:Long){
        val prefs=state(ctx)
        val key=prefs.getString(tracking,null)?:return
        val token=prefs.getString("token",null)?:return stop(ctx)
        val lesson=if(allowed)book.liveTarget(key,now) else null
        val t=book.active()
        if(now>=prefs.getLong("until",0L))return stop(ctx,token,TrialEnd.FINISHED)
        if(lesson==null){
            val row=t.lessons().find{it.trackingKey(t)==key}
            val reason=when{
                !allowed -> TrialEnd.BLOCKED
                !key.startsWith(t.id+"/") -> TrialEnd.TABLE
                row!=null && row.date.toString() in book.prefs.muteDates -> TrialEnd.MUTED
                row!=null || t.lessons().any{it.key==key.removePrefix(t.id+"/").substringBeforeLast('/')} -> TrialEnd.MOVED
                else -> TrialEnd.CANCELLED
            }
            return stop(ctx,token,reason)
        }
        val note=runCatching{current(ctx)}.getOrElse{return}?:return stop(ctx,token,TrialEnd.UNKNOWN)
        val window=lesson.window(t)
        val display=display(t,lesson,now)
        if(note.`when`!=window.end || note.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()!=lesson.course.name ||
            note.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()!=display.detail ||
            note.extras.getInt(Notification.EXTRA_PROGRESS)!=window.percent(now) ||
            prefs.getBoolean("promotionRequested",false) && !supportsChip(ctx)){
            runCatching{post(ctx,t,lesson,now,token,false,display)}.onFailure{return stop(ctx,token,TrialEnd.UNKNOWN)}
        }else schedule(ctx,window,now,display)
        TrialStore.record(ctx,token,t,lesson,now)
    }

    fun isProgress(intent:Intent)=intent.action==tick
}
