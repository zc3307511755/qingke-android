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
import java.time.ZoneId

class TrackAction:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        val data=intent.data ?: return
        when(data.host){
            "unpin" -> LessonNotice.stop(context,data.lastPathSegment.orEmpty())
            "dismiss" -> {
                val key=data.lastPathSegment?:return
                if(!key.startsWith("live:c-"))return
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
        append(l.course.room.ifBlank{"地点待定"})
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
    fun standard(ctx:Context,t:Term,a:Alert,now:Long,end:Long):Notification{
        val l=requireNotNull(a.lesson)
        return base(ctx).setContentTitle(a.title).setContentText(a.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(description(t,l)))
            .setContentIntent(open(ctx,t,l)).setAutoCancel(true).setWhen(a.millis())
            .setTimeoutAfter(if(a.finish)600000L else (end-now).coerceAtLeast(1)).build()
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

    private fun stamp(t:Term,l:Lesson)=listOf(t.id,l.key,l.date,l.course.start(t),l.course.end(t),
        l.course.name,l.course.room,l.course.teacher,ZoneId.systemDefault().id).joinToString("|")
    fun pinned(ctx:Context,t:Term,l:Lesson)=state(ctx).getString(tracking,null)==stamp(t,l)
    fun supportsChip(ctx:Context)=Build.VERSION.SDK_INT>=36 &&
        runCatching{manager(ctx).canPostPromotedNotifications()}.getOrDefault(false)
    @Synchronized fun stop(ctx:Context,token:String?=null){
        if(token!=null && token!=state(ctx).getString("token",null))return
        state(ctx).edit{remove(tracking);remove("token");remove("until")}
        manager(ctx).cancel(tag,id)
    }
    private fun valid(t:Term,l:Lesson,now:Long):Boolean{
        val zone=ZoneId.systemDefault()
        return now>=l.start(t).atZone(zone).toInstant().toEpochMilli() &&
            now<l.end(t).atZone(zone).toInstant().toEpochMilli()
    }
    /** This entry point is called only from a tap on an ongoing lesson. Never promote a future alert. */
    @Synchronized fun pin(ctx:Context,book:Book,l:Lesson):Boolean=runCatching{
        val t=book.active()
        val now=System.currentTimeMillis()
        if(!ctx.notificationsOK() || !valid(t,l,now) || l.date.toString() in book.prefs.muteDates ||
            t.lessons().none{it==l})return false
        val end=l.end(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        ensureChannel(ctx)
        val token=newId()
        val unpin=PendingIntent.getBroadcast(ctx,0,Intent(ctx,TrackAction::class.java)
            .setData(uri("unpin",token)),flags)
        val builder=base(ctx).setContentTitle(l.course.name)
            .setContentText(listOf(l.course.room,l.course.timeRange(t)).filter{it.isNotBlank()}.joinToString(" · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(description(t,l)))
            .setWhen(end).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setSubText("距下课").setTimeoutAfter(end-now).setOngoing(true)
            .setDeleteIntent(unpin).setContentIntent(open(ctx,t,l))
            .addAction(R.drawable.ic_notification,"停止追踪",unpin)
        if(supportsChip(ctx))builder.setRequestPromotedOngoing(true)
        manager(ctx).notify(tag,id,builder.build())
        state(ctx).edit{putString(tracking,stamp(t,l));putString("token",token);putLong("until",end)}
        true
    }.getOrDefault(false)
    @Synchronized fun reconcile(ctx:Context,book:Book,allowed:Boolean,now:Long){
        val key=state(ctx).getString(tracking,null)?:return
        val t=book.active()
        if(!allowed || now>=state(ctx).getLong("until",0) ||
            manager(ctx).activeNotifications.none{it.tag==tag} ||
            t.lessons().none{valid(t,it,now) && it.date.toString() !in book.prefs.muteDates && stamp(t,it)==key}){
            stop(ctx)
        }
    }
}
