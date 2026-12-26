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

@Composable internal fun TrackingDiagnostics(enabled:Boolean,compact:Boolean=false,device:Boolean=isVivoDevice(Build.BRAND,Build.MANUFACTURER)){
    val ctx=LocalContext.current
    val activity=LocalActivity.current
    var departed by remember{mutableLongStateOf(0L)}
    var before by remember{mutableStateOf("")}
    var comparison by remember{mutableStateOf("")}
    LifecycleResumeEffect(Unit){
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
    LaunchedEffect(status){
        if(history.lastOrNull()!=status)history=(history+status).takeLast(6)
        seen=null
        result=""
    }
    if(!compact){
        HorizontalDivider()
        Text(if(device)"实时通知与原子岛" else "课程实时通知",fontWeight=FontWeight.Bold)
    }
    Hint(snapshot.advice(enabled))
    if(device){
        Text("OriginOS · 实机对照",fontWeight=FontWeight.Bold)
        Hint("晴课暂未获得专用课程场景授权。系统提升标志仅代表 Android 状态。")
        Hint(if(active)"请单独观察晴课。原子岛与普通状态栏胶囊分开记录，以你实际看到的位置为准。" else "在设置搜索「原子岛」，检查原子通知。可先观察系统计时器，再停止计时，用晴课追踪正在上的课。")
    }
    if(active){
        if(activity!=null){
            Chip("回桌面实测",true,Modifier.fillMaxWidth()){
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
        Text("回到桌面后，看到了什么？",fontWeight=FontWeight.Medium)
        Hint("可选填，仅保留在当前诊断页。返回时会重新读取系统状态。")
        val options=VisibleSurface.entries.filter{device || it!=VisibleSurface.ISLAND}
        options.chunked(2).forEach{group->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                group.forEach{choice->Chip(choice.title,seen==choice,Modifier.weight(1f)){
                    seen=if(seen==choice)null else choice
                    result=""
                }}
            }
        }
        if(seen==VisibleSurface.NONE || seen==VisibleSurface.SHADE){
            Hint(if(device)"先检查晴课的通知类别和锁屏显示。若系统已提升但未见原子岛，可能受场景准入或系统版本限制。"
                else "检查通知类别及锁屏显示。即使允许实时通知，系统也可能只显示普通通知。")
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Chip("刷新状态",modifier=Modifier.weight(1f)){refresh++;result=""}
        Chip("复制诊断",modifier=Modifier.weight(1f)){
            val fresh=LessonNotice.status(ctx)
            val granted=ctx.notificationsOK()
            val observation=seen.takeIf{fresh.observation(granted)==status}
            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                ClipData.newPlainText("晴课实时通知",listOf(fresh.summary(granted,history,observation),comparison).filter{it.isNotBlank()}.joinToString("\n")))
            refresh++
            result="已复制机型、系统构建和通知状态，不含课程、教室与备注。"
        }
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
    val promotion=enabled && Build.VERSION.SDK_INT>=36
    Chip(if(promotion)"实时通知设置" else "应用通知设置"){
        val general=Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName)
        val intent=if(promotion)Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName) else general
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
