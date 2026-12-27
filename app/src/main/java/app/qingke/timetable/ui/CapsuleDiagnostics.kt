package app.qingke.timetable.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.qingke.timetable.system.*
import kotlinx.coroutines.delay

@Composable private fun report(refresh:Int=0):TrackingReport{
    val ctx=LocalContext.current
    val key=trackedKey()
    var snapshot by remember(key){mutableStateOf(LessonNotice.status(ctx))}
    var resume by remember{mutableIntStateOf(0)}
    LifecycleResumeEffect(Unit){
        resume++
        onPauseOrDispose{}
    }
    LaunchedEffect(key,refresh,resume){
        // NotificationManager may return before the system has ranked the newly posted notification.
        if(key!=null)delay(400)
        snapshot=LessonNotice.status(ctx)
    }
    return snapshot
}

@Composable internal fun TrackingStatus(){
    val state=report()
    val ctx=LocalContext.current
    val vivo=isVivoDevice(Build.BRAND,Build.MANUFACTURER)
    var dialog by remember{mutableStateOf(false)}
    Hint(state.advice(ctx.notificationsOK()))
    Chip(if(vivo)"原子岛诊断" else "实时通知诊断"){dialog=true}
    if(dialog) AlertDialog(
        onDismissRequest={dialog=false},
        title={Text(if(vivo)"原子岛诊断" else "实时通知诊断")},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            TrackingDiagnostics(ctx.notificationsOK(),true)
        }},
        confirmButton={TextButton(onClick={dialog=false}){Text("完成")}}
    )
}

@Composable private fun TrialTimeline(saved:ClassTrial,vivo:Boolean,update:(ClassTrial?)->Unit){
    val ctx=LocalContext.current
    val now=System.currentTimeMillis()
    var expanded by remember(saved.started){mutableStateOf<String?>(null)}
    Text("分段实测",fontWeight=FontWeight.Bold)
    Hint("左侧为计划时刻，下方为实际处理时间。点开已到的阶段可补记，未观察请留空。")
    saved.phases.forEach{row->
        val phase=row.phase
        val open=expanded==phase.key
        val ready=phase.at<=now
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
            .background(if(open)colors.primaryContainer else colors.surfaceVariant)
            .clickable(enabled=ready){expanded=if(open)null else phase.key}
            .padding(horizontal=12.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Text(row.label,Modifier.weight(1f),fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                Text(if(!ready)"待开始" else if(open)"收起" else "补记",fontSize=13.sp,color=brand)
            }
            if(ready){
                Text(row.system(now),fontSize=13.sp)
                Text(row.observations(),fontSize=13.sp,color=colors.onSurfaceVariant)
            }
        }
        if(open && ready){
            Text("桌面与通知栏",fontWeight=FontWeight.Medium)
            VisibleSurface.entries.filter{vivo || it!=VisibleSurface.ISLAND}.chunked(2).forEach{group->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    group.forEach{option->
                        Chip(option.title,row.seen==option,Modifier.weight(1f)){
                            TrialStore.mark(ctx,saved.started,option.takeUnless{it==row.seen},phase)
                            update(TrialStore.read(ctx))
                        }
                    }
                }
            }
            Text("锁屏",fontWeight=FontWeight.Medium)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                LockView.entries.forEach{option->
                    Chip(option.title,row.lock==option,Modifier.weight(1f)){
                        TrialStore.markLock(ctx,saved.started,phase,option.takeUnless{it==row.lock})
                        update(TrialStore.read(ctx))
                    }
                }
            }
            Hint("再次点击可取消选择。目测结果只保存在本机。")
        }
    }
    if(saved.ended)Hint("追踪结束 · ${saved.reason?.title?:"原因未知"}。请以屏幕实际消失时间为准。")
}

@Composable internal fun TrackingDiagnostics(enabled:Boolean,compact:Boolean=false,device:Boolean=isVivoDevice(Build.BRAND,Build.MANUFACTURER)){
    val ctx=LocalContext.current
    val activity=LocalActivity.current
    var trial by remember{mutableStateOf(TrialStore.read(ctx))}
    DisposableEffect(ctx){
        val prefs=ctx.getSharedPreferences("class_trial",0)
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,_->trial=TrialStore.read(ctx)}
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    var copyPreview by remember{mutableStateOf<String?>(null)}
    var departed by remember{mutableLongStateOf(0L)}
    var before by remember{mutableStateOf("")}
    var comparison by remember{mutableStateOf("")}
    LifecycleResumeEffect(Unit){
        TrialStore.returnToApp(ctx)
        trial=TrialStore.read(ctx)
        if(departed!=0L){
            val seconds=(SystemClock.elapsedRealtime()-departed)/1000
            departed=0L
            val after=LessonNotice.status(ctx).observation(ctx.notificationsOK())
            comparison="离开应用 $seconds 秒 · $before → $after"
        }
        onPauseOrDispose{}
    }
    var refresh by remember{mutableIntStateOf(0)}
    var preview by remember{mutableStateOf(false)}
    var details by remember{mutableStateOf(false)}
    var result by remember{mutableStateOf("")}
    var seen by remember{mutableStateOf<VisibleSurface?>(null)}
    var history by remember{mutableStateOf(emptyList<String>())}
    val snapshot=report(refresh)
    val active=snapshot.actual!=Presentation.IDLE
    val status=snapshot.observation(enabled)
    LaunchedEffect(status,trial?.started){
        if(history.lastOrNull()!=status)history=(history+status).takeLast(6)
        seen=trial?.takeUnless{it.ended}?.seen
        result=""
    }
    if(!compact){
        HorizontalDivider()
        Text(if(device)"实时通知与原子岛" else "课程实时通知",fontWeight=FontWeight.Bold)
    }
    if(!device)Hint(snapshot.advice(enabled))
    if(device){
        Text("OriginOS · 实机对照",fontWeight=FontWeight.Bold)
        Text(snapshot.originPath(enabled),color=brand,fontWeight=FontWeight.Medium)
        Hint("晴课暂未获得专用课程场景授权。")
        if(active && trial?.ended!=false)Hint("用「保存对照并回桌面」开始记录。课后从「我的 → 提醒与桌面组件 → 查看诊断」补记。")
        Hint(if(active)"请单独观察晴课。原子岛与普通状态栏胶囊分开记录，以你实际看到的位置为准。" else "在设置搜索「原子岛」，检查原子通知。可先观察系统计时器，再停止计时，用晴课追踪正在上的课。")
    }
    if(active){
        if(activity!=null){
            Chip("回桌面实测",trial?.ended==false,Modifier.fillMaxWidth()){
                before=LessonNotice.status(ctx).observation(ctx.notificationsOK())
                departed=SystemClock.elapsedRealtime()
                comparison=""
                seen=null
                result=""
                if(!runCatching{activity.moveTaskToBack(true)}.getOrDefault(false)){
                    departed=0L
                    result="请手动回到桌面，观察后从最近任务返回。"
                }
            }
        }
        Hint("观察桌面或锁屏，再从最近任务返回晴课查看前后对照。")
        if(comparison.isNotBlank())Text(comparison,color=brand,fontSize=14.sp)
        if(trial?.ended!=false || trial?.phases?.isEmpty()==true){
            Text("回到桌面后，看到了什么？",fontWeight=FontWeight.Medium)
            Hint(if(trial?.ended==false)"目测结果保存于本机，可随时清除。" else "普通对照只保留在当前页面。")
            val options=VisibleSurface.entries.filter{device || it!=VisibleSurface.ISLAND}
            options.chunked(2).forEach{group->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    group.forEach{choice->Chip(choice.title,seen==choice,Modifier.weight(1f)){
                        seen=if(seen==choice)null else choice
                        trial?.takeUnless{it.ended}?.let{TrialStore.mark(ctx,it.started,seen);trial=TrialStore.read(ctx)}
                        result=""
                    }}
                }
            }
            seen?.let{Hint(snapshot.surfaceAdvice(it,enabled,device))}
        }
    }
    if(active && snapshot.actual==Presentation.NORMAL && snapshot.permitted && snapshot.structure==true){
        Chip("重新检测本堂"){
            result=if(LessonNotice.retry(ctx))"已重新申请，请以实际显示为准。" else "当前追踪已变化，请刷新状态。"
            refresh++
        }
    }
    if(active && activity!=null && trial?.ended!=false){
        HorizontalDivider()
        Text("本堂实测",fontWeight=FontWeight.Bold)
        Hint("自愿开启，按上课、课间、复课和下课记录通知状态。仅存本机，24 小时后失效。")
        Chip(if(trial==null)"保存对照并回桌面" else "重新实测并替换记录",true,Modifier.fillMaxWidth()){
            if(TrialStore.begin(ctx)){
                departed=SystemClock.elapsedRealtime()
                before=status
                seen=null
                comparison=""
                trial=TrialStore.read(ctx)
                result=if(runCatching{activity.moveTaskToBack(true)}.getOrDefault(false))"" else "请手动回桌面后再返回。"
            }else result="请在正在进行的课程中开始追踪。"
        }
    }
    trial?.let{saved->
        if(saved.phases.isEmpty())Hint(saved.summary())
        else {
            TrialTimeline(saved,device){trial=it}
            Hint("实测仅在本机保留 24 小时。复制前可预览全部记录。")
        }
        if(saved.ended && saved.phases.isEmpty()){
            Hint("补记刚才实际看到的位置")
            VisibleSurface.entries.filter{device || it!=VisibleSurface.ISLAND}.chunked(2).forEach{group->
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    group.forEach{surface->Chip(surface.title,saved.seen==surface,Modifier.weight(1f)){
                        TrialStore.mark(ctx,saved.started,surface.takeUnless{it==saved.seen})
                        trial=TrialStore.read(ctx)
                    }}
                }
            }
        }
        Chip("清除实测记录"){
            TrialStore.clear(ctx)
            trial=null
            seen=null
            comparison=""
            result="已清除本机实测记录"
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Chip("刷新状态",modifier=Modifier.weight(1f)){trial=TrialStore.read(ctx);refresh++;result=""}
        Chip("复制诊断",modifier=Modifier.weight(1f)){
            val fresh=LessonNotice.status(ctx)
            val granted=ctx.notificationsOK()
            val observation=seen.takeIf{fresh.observation(granted)==status}
            val saved=TrialStore.read(ctx)
            trial=saved
            val current=fresh.summary(granted,history,observation)
            copyPreview=listOfNotNull(if(saved?.ended==false)current.substringBeforeLast("\n用户目测") else current,
                comparison.takeIf{saved==null},saved?.summary()).filter{it.isNotBlank()}.joinToString("\n")
            refresh++
        }
    }
    copyPreview?.let{body->
        AlertDialog(onDismissRequest={copyPreview=null},title={Text("复制前预览")},
            text={Column(Modifier.verticalScroll(rememberScrollState())){Text(body)}},
            confirmButton={TextButton(onClick={
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("晴课实时通知",body))
                copyPreview=null
                result="已复制诊断，不含课程、教室与备注。"
            }){Text("确认复制")}},
            dismissButton={TextButton(onClick={copyPreview=null}){Text("取消")}})
    }
    if(result.isNotBlank())Hint(result)
    Chip(if(details)"收起技术信息" else "展开技术信息",details){details=!details}
    if(details){
        snapshot.lines(enabled).forEach{Hint(it)}
        if(history.size>1)Hint("本次查看 · "+history.joinToString(" → "))
        val power=ctx.getSystemService(android.os.PowerManager::class.java)
        val apps=ctx.getSystemService(android.app.ActivityManager::class.java)
        Hint("省电模式 · "+(if(power.isPowerSaveMode)"已开启" else "未开启")+
            "    后台限制 · "+(if(Build.VERSION.SDK_INT>=28 && apps.isBackgroundRestricted)"受限" else "未检测到"))
    }
    val channel=snapshot.channelLevel==android.app.NotificationManager.IMPORTANCE_NONE ||
        snapshot.channelLevel==android.app.NotificationManager.IMPORTANCE_MIN || seen==VisibleSurface.NONE
    val promotion=!channel && enabled && Build.VERSION.SDK_INT>=36
    Chip(if(channel)"课程通知设置" else if(promotion)"实时通知设置" else "应用通知设置"){
        val general=Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName)
        val intent=when{
            channel -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID,"lessons")
            promotion -> Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName)
            else -> general
        }
        runCatching{ctx.startActivity(intent)}.onFailure{
            result="系统未提供独立入口，请在应用通知设置中查看。"
            runCatching{ctx.startActivity(general)}
        }
    }
    if(!compact)Chip("胶囊预览"){preview=true}
    if(preview)CapsulePreview{preview=false}
}

/** Local interaction sample only. No real lesson, alarm or notification is created. */
@Composable private fun CapsulePreview(close:()->Unit){
    var expanded by remember{mutableStateOf(false)}
    AlertDialog(onDismissRequest=close,title={Text("课中胶囊预览")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(15.dp)){
            Hint("应用内示意 · 轻点胶囊切换收起和展开。")
            Surface(onClick={expanded=!expanded},color=colors.inverseSurface,contentColor=colors.inverseOnSurface,
                modifier=Modifier.align(Alignment.CenterHorizontally),
                shape=if(expanded)RoundedCornerShape(24.dp) else CircleShape){
                Column(Modifier.padding(horizontal=18.dp,vertical=if(expanded)17.dp else 12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        Glyph(Mark.Clock,tint=colors.inverseOnSurface,size=18)
                        Text("管理学",Modifier.weight(1f,fill=expanded),fontSize=16.sp,fontWeight=FontWeight.Bold)
                        Text("32:00",fontSize=17.sp,fontWeight=FontWeight.Bold)
                    }
                    if(expanded){
                        Text("东 402   ·   08:25–09:40",fontSize=14.sp)
                        LinearProgressIndicator(progress={43f/75f},modifier=Modifier.fillMaxWidth(),
                            color=colors.inverseOnSurface,trackColor=colors.inverseOnSurface.copy(alpha=.22f))
                        Text("距下课 32 分钟",fontSize=13.sp)
                    }
                }
            }
            Hint("使用示例数据，不发送通知。实际状态栏位置和样式由系统决定，预览不表示设备已支持原子岛。")
        }
    },confirmButton={TextButton(onClick=close){Text("关闭")}})
}
