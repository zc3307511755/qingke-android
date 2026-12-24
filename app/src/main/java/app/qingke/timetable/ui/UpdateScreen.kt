package app.qingke.timetable.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.qingke.timetable.core.*
import java.time.LocalDate


import android.content.Intent
import android.app.NotificationManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.qingke.timetable.BuildConfig
import app.qingke.timetable.update.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable fun UpdateNotice(b:Board){
    val u=b.updates
    val info=u.release?:return
    val working=u.phase==Phase.DOWNLOADING
    val ready=u.phase==Phase.READY
    var hidden by remember(info.version,u.phase){mutableStateOf(false)}
    if(!u.notice && ((!working && !ready) || hidden))return
    LaunchedEffect(info.version){u.markSeen()}
    Column(Modifier.padding(horizontal=14.dp,vertical=3.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(colors.surface).border(.8.dp,colors.outlineVariant,RoundedCornerShape(16.dp))
        .clickable{u.notice=false;b.open(Section.UPDATES)}){
        Row(Modifier.padding(start=12.dp),verticalAlignment=Alignment.CenterVertically){
            Glyph(if(ready)Mark.Check else Mark.Import,tint=brand,size=20)
            val title=when{
                ready -> "晴课 ${info.version} 已校验"
                working -> if(u.progress>=1f)"正在校验安装包" else "下载更新  ${(u.progress*100).toInt()}%"
                else -> "晴课 ${info.version} 可用"
            }
            Text(title,Modifier.padding(horizontal=8.dp).weight(1f),fontSize=14.sp,
                fontWeight=FontWeight.SemiBold,color=brand)
            Text(if(ready)"继续安装" else if(working)"查看进度" else "查看更新",color=brand,fontSize=14.sp)
            Action(Mark.Close,"稍后再说",brand){u.notice=false;hidden=true}
        }
        if(working)LinearProgressIndicator(progress={u.progress},modifier=Modifier.fillMaxWidth())
    }
}

private fun stamp(at:Long)=Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

@Composable fun UpdateScreen(b:Board){
    val ctx=LocalContext.current
    val u=b.updates
    val phase=u.phase
    val info=u.release
    LaunchedEffect(info){if(info!=null){u.notice=false;u.markSeen()}}
    val manager=ctx.getSystemService(NotificationManager::class.java)
    fun canNotify()=manager.areNotificationsEnabled() && manager.getNotificationChannel("versions")?.importance!=NotificationManager.IMPORTANCE_NONE
    var notify by remember{mutableStateOf(canNotify())}
    val ask=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){accepted->
        notify=canNotify()
        if(accepted && notify)u.enableBackground(true)
        else b.say("需要通知权限才能提醒新版本")
    }
    var allowed by remember {mutableStateOf(false)}
    LifecycleResumeEffect(ctx){
        notify=canNotify()
        allowed=ctx.packageManager.canRequestPackageInstalls()
        onPauseOrDispose {}
    }
    Form("检查更新",b::back){
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.primaryContainer).padding(22.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Glyph(Mark.Grid,tint=colors.onPrimaryContainer,size=25)
                Text("  晴课  ${BuildConfig.VERSION_NAME}",fontWeight=FontWeight.Bold,fontSize=21.sp,color=colors.onPrimaryContainer)
            }
            Text(when(phase){
                Phase.IDLE -> "检查 GitHub 上的最新正式版"
                Phase.CHECKING -> "正在检查版本和安装包…"
                Phase.CURRENT -> "已是最新版本"
                Phase.AVAILABLE -> "发现新版本 ${info?.version}"
                Phase.DOWNLOADING -> if(u.progress>=1f)"正在校验安装包…" else "正在下载  ${(u.progress*100).toInt()}%"
                Phase.READY -> "安装包已通过校验"
                Phase.FAILED -> if(info==null)"检查失败" else "更新未完成"
            },color=colors.onPrimaryContainer)
        }
        Panel {
            if(info!=null){
                Text("晴课 ${info.version}   ·   ${"%.1f".format(info.size/1048576.0)} MB",fontWeight=FontWeight.Bold)
                if(info.message.isNotBlank()){
                    var expanded by remember(info){mutableStateOf(false)}
                    var clipped by remember(info){mutableStateOf(false)}
                    Text(info.message,lineHeight=23.sp,fontSize=15.sp,maxLines=if(expanded)Int.MAX_VALUE else 6,
                        overflow=TextOverflow.Ellipsis,onTextLayout={if(!expanded)clipped=it.hasVisualOverflow})
                    if(clipped)TextButton(onClick={expanded=!expanded}){Text(if(expanded)"收起" else "展开更新说明")}
                }
            }
            if(u.error.isNotEmpty())Hint(u.error,true)
            when(phase){
                Phase.CHECKING,Phase.DOWNLOADING->{
                    if(phase==Phase.DOWNLOADING){
                        LinearProgressIndicator(progress={u.progress},modifier=Modifier.fillMaxWidth())
                        Hint("已下载 %.1f / %.1f MB".format(u.received/1048576.0,(info?.size?:0L)/1048576.0))
                    }
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick=u::cancel){Text("取消")}
                }
                Phase.READY->{
                    Hint(if(allowed)"可重新打开此页继续安装。请在 Android 安装界面确认升级。" else "请在系统设置中允许晴课安装应用，返回后再点「安装更新」。")
                    Button(onClick={u.install(ctx)},Modifier.fillMaxWidth()){Text(if(allowed)"安装更新" else "允许安装")}
                    TextButton(onClick={u.check(true)}){Text("重新检查版本")}
                }
                else->{
                    Button(onClick={if(info==null)u.check(true) else u.download()},Modifier.fillMaxWidth()){
                        Text(if(info==null)"立即检查" else if(phase==Phase.FAILED)"重新下载" else "下载更新")
                    }
                    if(info!=null){
                        Hint("下载后会核对文件大小、SHA-256、应用标识、版本和签名。安装由你确认。")
                        Row {
                            TextButton(onClick={u.check(true)}){Text("重新检查")}
                            if(u.skipped==info.version){
                                TextButton(onClick={u.undoSkip();b.say("已恢复此版本的更新提醒")}){Text("恢复此版提醒")}
                            }else TextButton(onClick={u.skip();b.back();b.say("已跳过该版本的自动提示")}){Text("跳过此版本")}
                        }
                    }
                }
            }
            if(u.checked>0)Hint("上次成功检查  "+stamp(u.checked))
        }
        Panel {
            Toggle("自动检查更新",u.automatic,"打开应用时检查。成功后间隔 24 小时，失败后 30 分钟可自动重试。",u::setAuto)
            if(u.automatic){
                if(phase!=Phase.CHECKING && phase!=Phase.DOWNLOADING){
                    val now=System.currentTimeMillis()
                    val next=u.nextCheck(now)
                    Hint(if(next>now)"下次可自动检查  ${stamp(next)}" else "下次回到应用时可自动检查")
                }
                Toggle("后台检查并通知",u.background,"联网后由系统择时检查，新版本只通知一次。"){on->
                    when {
                        !on || notify -> u.enableBackground(on)
                        Build.VERSION.SDK_INT>=33 -> ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else -> b.say("请先开启系统通知")
                    }
                }
                if(!notify)TextButton(onClick={
                    runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,ctx.packageName)) }
                        .onFailure{b.say("请在系统设置中打开通知")}
                }){Text("前往系统通知设置")}
            }
            Hint("仅向 GitHub 请求公开版本信息，不上传课表、照片或 API 密钥。下载和安装需手动确认。")
            HorizontalDivider(color=colors.outlineVariant)
            TextButton(onClick={
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW,"$RELEASES/latest".toUri())) }
                    .onFailure{b.say("请使用浏览器访问 github.com/$PROJECT/releases")}
            }){Text("打开 GitHub 发布页");Glyph(Mark.Right,size=16)}
        }
        if(info==null)Panel("本版更新"){
            Hint(androidx.compose.ui.res.stringResource(app.qingke.timetable.R.string.changes_current))
        }
    }
}
