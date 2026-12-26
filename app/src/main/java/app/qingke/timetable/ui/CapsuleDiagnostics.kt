package app.qingke.timetable.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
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
    var snapshot by remember{mutableStateOf(LessonNotice.status(ctx))}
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
    Hint(when(state.actual){
        Presentation.PROMOTED -> "系统已提升 · 请查看状态栏和通知栏。下课自动结束。"
        Presentation.NORMAL -> "普通通知 · 下拉通知栏查看倒计时。下课自动结束。"
        else -> "请下拉通知栏查看倒计时，暂无法确认系统展示状态。"
    })
}

@Composable internal fun TrackingDiagnostics(enabled:Boolean){
    val ctx=LocalContext.current
    var refresh by remember{mutableIntStateOf(0)}
    var preview by remember{mutableStateOf(false)}
    var result by remember{mutableStateOf("")}
    val snapshot=report(refresh)
    val device=isVivoDevice(Build.BRAND,Build.MANUFACTURER)
    val lines=snapshot.lines(enabled)
    HorizontalDivider()
    Text(if(device)"实时通知与原子岛" else "课程实时通知",fontWeight=FontWeight.Bold)
    lines.forEach{Hint(it)}
    if(device){
        Hint("在系统设置中搜索「原子岛」，检查原子通知和晴课的通知权限。部分系统只提供普通通知。Android 提升标志无法确认厂商原子岛是否显示。")
    }
    if(snapshot.actual==Presentation.IDLE)Hint("上课时点课表底部「追踪」，然后回到此处查看结果。测试通知不会申请提升。")
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
        Chip("刷新状态"){refresh++;result=""}
        Chip("胶囊预览"){preview=true}
        Chip("复制诊断"){
            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                ClipData.newPlainText("晴课实时通知",lines.joinToString("\n")))
            result="已复制设备和通知状态，不含课程、教室与备注。"
        }
    }
    if(Build.VERSION.SDK_INT>=36){
        Chip("实时通知设置"){
            val intent=Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName)
            runCatching{ctx.startActivity(intent)}.onFailure{
                result="系统未提供独立入口，请在应用通知设置中查看。"
                runCatching{ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName))}
            }
        }
    }
    if(result.isNotBlank())Hint(result)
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
