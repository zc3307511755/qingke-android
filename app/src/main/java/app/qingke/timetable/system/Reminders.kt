package app.qingke.timetable.system

import android.app.*
import android.content.*
import android.os.Build
import androidx.core.content.edit
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.qingke.timetable.MainActivity
import app.qingke.timetable.core.*
import app.qingke.timetable.data.Store
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*

fun Context.exactOK()=Build.VERSION.SDK_INT<31 || getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
fun Context.notificationsOK()=NotificationManagerCompat.from(this).areNotificationsEnabled() &&
    getSystemService(NotificationManager::class.java).getNotificationChannel("lessons")?.importance!=NotificationManager.IMPORTANCE_NONE

fun openApp(ctx:Context,id:Int,tab:Int=1,term:String="",focusNow:Boolean=false):PendingIntent=PendingIntent.getActivity(ctx,id,
    Intent(ctx,MainActivity::class.java).putExtra("tab",tab).putExtra("term",term).putExtra("focusNow",focusNow).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

class ReminderReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action !in setOf(null,Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_DATE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED","qingke.rollover","android.app.action.NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED"))return
        val result=goAsync()
        scope.launch {
            try {
                if(intent.action==Intent.ACTION_BOOT_COMPLETED)LessonNotice.stop(context,reason=TrialEnd.REBOOT)
                TrialStore.read(context)
                refresh(context,intent.getLongExtra("due",0L))
            }
            finally {result.finish()}
        }
    }
    companion object {
        private val lock=Mutex()
        private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        fun reload(ctx:Context,move:SingleMove?=null){scope.launch{refresh(ctx.applicationContext,move=move)}}
        suspend fun refresh(ctx:Context,trigger:Long=0,move:SingleMove?=null)=lock.withLock {
            runCatching {
                val book=Store.get(ctx).load()
                val now=System.currentTimeMillis()
                val manager=ctx.getSystemService(AlarmManager::class.java)
                val storage=ctx.getSharedPreferences("alarms",Context.MODE_PRIVATE)
                val due=storage.getLong("due",0)
                // A queued alarm may arrive after a move or undo has already replaced it.
                if(trigger>0 && trigger!=due)return@runCatching
                val valid=due>0 && due<=now && now-due<3600000
                val enabled=book.prefs.remind && book.prefs.countdown && book.prefs.advance>0
                val since=if(enabled)now-book.prefs.advance*60000L else now
                val baseline=if(valid)minOf(due,since) else since
                val zone=ZoneId.systemDefault()
                // Repeat-event lookup needs its original time range; a wider course window must not hide the next agenda entry.
                val rows=book.alerts(LocalDateTime.ofInstant(Instant.ofEpochMilli(if(valid)due else now),zone))
                val live=if(enabled)book.copy(agenda=emptyList()).alerts(LocalDateTime.ofInstant(Instant.ofEpochMilli(baseline),zone))
                    .filter{!it.finish && it.millis()<=now && it.starts!!.atZone(zone).toInstant().toEpochMilli()>now} else emptyList()
                val nm=ctx.getSystemService(NotificationManager::class.java)
                val old=nm.activeNotifications.filter{it.tag?.startsWith("live:")==true}.associateBy{it.tag}
                val allowed=ctx.notificationsOK()
                val table=book.active()
                val local=LocalDateTime.ofInstant(Instant.ofEpochMilli(now),zone)
                val extra=if(allowed)move?.catchUp(book,local) else null
                LessonNotice.reconcile(ctx,Store.get(ctx).state.value?:book,allowed,now)
                val wanted=if(allowed)live.mapTo(hashSetOf()){ "live:"+it.key } else emptySet()
                // A posted, ordinary alert may outlive a subsequent edit or cancellation.
                val shown=nm.activeNotifications.filter{it.tag?.let{key->key.startsWith("c-") || key.startsWith("end-")}==true}
                if(shown.isNotEmpty()){
                    val recent=book.copy(agenda=emptyList()).alerts(LocalDateTime.ofInstant(Instant.ofEpochMilli(now-2*86400000L),zone))
                        .filter{it.millis()<=now}.associateBy{it.key}
                    shown.forEach{n->
                        val row=recent[n.tag]
                        val lesson=row?.lesson
                        if(!allowed || row==null || lesson==null || (row.millis()!=n.notification.`when` && (row.finish || row.starts?.isAfter(local)!=true)) ||
                            (!row.finish && (enabled || LessonNotice.pinned(ctx,table,lesson)))){
                            nm.cancel(n.tag,n.id)
                            return@forEach
                        }
                        val end=lesson.end(table).atZone(zone).toInstant().toEpochMilli()
                        if((!row.finish && now>=end) || (row.finish && now-row.millis()>=600000)){
                            nm.cancel(n.tag,n.id)
                        }else if(row.millis()!=n.notification.`when` || row.message!=n.notification.extras.getString(Notification.EXTRA_TEXT)
                            || row.title!=n.notification.extras.getString(Notification.EXTRA_TITLE)
                            || LessonNotice.description(table,lesson)!=n.notification.extras.getString(Notification.EXTRA_BIG_TEXT)){
                            // Only replace a still-visible alert. Never replay an already dismissed alert.
                            if(nm.activeNotifications.any{it.key==n.key}){
                                runCatching{nm.notify(n.tag,n.id,LessonNotice.standard(ctx,table,row,now,end,silent=true))}
                                    .onSuccess{storage.edit{putLong("posted:${row.key}",row.millis())}}
                                    .onFailure{nm.cancel(n.tag,n.id)}
                            }
                        }
                    }
                }
                old.forEach{(tag,n)->if(tag !in wanted)nm.cancel(tag,n.id)}
                if((valid || live.isNotEmpty() || extra!=null) && allowed) {
                    nm.createNotificationChannel(NotificationChannel("lessons","课前与日程提醒",NotificationManager.IMPORTANCE_HIGH))
                    live.forEach { alert->
                        val target=alert.starts!!.atZone(zone).toInstant().toEpochMilli()
                        val tag="live:"+alert.key
                        if(storage.getString("dismiss:$tag",null)==target.toString() || storage.getString("dismiss:${alert.key}",null)==alert.millis().toString())return@forEach
                        val prior=old[tag]?.notification
                        if(prior?.`when`==target && prior.extras.getString(Notification.EXTRA_TITLE)==alert.title &&
                            prior.extras.getString(Notification.EXTRA_TEXT)==alert.message &&
                            prior.extras.getString(Notification.EXTRA_BIG_TEXT)==LessonNotice.description(table,alert.lesson!!))return@forEach
                        val key=alert.key.hashCode()
                        fun builder()=NotificationCompat.Builder(ctx,"lessons")
                            .setSmallIcon(app.qingke.timetable.R.drawable.ic_notification)
                            .setWhen(target).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                            .setTimeoutAfter((target-System.currentTimeMillis()).coerceAtLeast(1L))
                            .setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_REMINDER)
                        val safe=builder().setContentTitle("晴课 · 距上课").setContentText("解锁查看课程信息").build()
                        val countdown=builder().setContentTitle(alert.title).setContentText(alert.message)
                            .setSubText("距上课").setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                            .setPublicVersion(safe).setContentIntent(LessonNotice.open(ctx,table,alert.lesson!!))
                            .setStyle(NotificationCompat.BigTextStyle().bigText(LessonNotice.description(table,alert.lesson)))
                            .setDeleteIntent(LessonNotice.dismiss(ctx,tag,target))
                            .setSilent(!valid || alert.millis()<due).build()
                        runCatching{nm.notify(tag,key,countdown)}
                    }
                    val dueNow=rows.filter { valid && (!enabled || it.event || it.finish) && it.millis() in due..now }
                    (dueNow+listOfNotNull(extra)).distinctBy{it.key}.forEach { alert->
                        val key=alert.key.hashCode()
                        if(alert.lesson!=null){
                            val end=alert.lesson.end(table).atZone(zone).toInstant().toEpochMilli()
                            if(!alert.finish && LessonNotice.pinned(ctx,table,alert.lesson))return@forEach
                            if(!alert.finish && now>=end || alert.finish && now-alert.millis()>600000L)return@forEach
                            val posted="posted:${alert.key}"
                            if(storage.getLong(posted,0)==alert.millis())return@forEach
                            if(alert.key==extra?.key && (storage.contains(posted) || storage.contains("dismiss:${alert.key}") ||
                                storage.contains("dismiss:live:${alert.key}") ||
                                shown.any{it.tag==alert.key} || Store.get(ctx).state.value?.active()!=table))return@forEach
                            val note=LessonNotice.standard(ctx,table,alert,now,end)
                            runCatching{nm.notify(alert.key,key,note)}.onSuccess{storage.edit{putLong(posted,alert.millis())}}
                            return@forEach
                        }
                        val notification=NotificationCompat.Builder(ctx,"lessons")
                            .setContentTitle(alert.title).setContentText(alert.message)
                            .setSmallIcon(app.qingke.timetable.R.drawable.ic_notification)
                            .setContentIntent(openApp(ctx,key,0)).setAutoCancel(true).setOnlyAlertOnce(true)
                            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
                        runCatching { nm.notify(alert.key,key,notification) }
                    }
                }
                val prune=storage.edit()
                storage.all.forEach{(k,value)->
                    if((k.startsWith("dismiss:")||k.startsWith("posted:")) &&
                        (value.toString().toLongOrNull()?:0)<now-2*86400000L)prune.remove(k)
                }
                prune.apply()
                val next=rows.firstOrNull{it.millis()>now}?.millis() ?: 0L
                val pending=PendingIntent.getBroadcast(ctx,12,Intent(ctx,ReminderReceiver::class.java).putExtra("due",next),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                manager.cancel(pending)
                storage.edit().putLong("due",next).putLong("refreshed",now).commit()
                if(next>0) {
                    try {
                        if(ctx.exactOK())manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,pending)
                        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,pending)
                    }catch(_:SecurityException){manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,pending)}
                }
                Widgets.drawAll(ctx,book)
            }.onFailure {android.util.Log.w("QingKe","刷新失败 "+it.javaClass.simpleName)}
            Unit
        }
    }
}
