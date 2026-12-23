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
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.qingke.timetable.BuildConfig
import app.qingke.timetable.update.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable fun UpdateNotice(b:Board){
    val u=b.updates
    if(!u.notice)return
    val info=u.release?:return
    AlertDialog(
        onDismissRequest={u.notice=false},
        title={Text("晴课 ${info.version} 可用")},
        text={Text(info.message.ifBlank{"查看版本详情后决定是否下载。"},maxLines=6,overflow=TextOverflow.Ellipsis)},
        dismissButton={TextButton(onClick={u.notice=false}){Text("稍后再说")}},
        confirmButton={Button(onClick={u.notice=false;b.open(Section.UPDATES)}){Text("查看更新")}}
    )
}

@Composable fun UpdateScreen(b:Board){
    val ctx=LocalContext.current
    val u=b.updates
    val phase=u.phase
    val info=u.release
    var allowed by remember {mutableStateOf(false)}
    LifecycleResumeEffect(ctx){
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
                Phase.CHECKING -> "正在检查更新…"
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
                    if(phase==Phase.DOWNLOADING)LinearProgressIndicator(progress={u.progress},modifier=Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick=u::cancel){Text("取消")}
                }
                Phase.READY->{
                    Hint(if(allowed)"请在 Android 安装界面确认升级。" else "请在系统设置中允许晴课安装应用，返回后再点「安装更新」。")
                    Button(onClick={u.install(ctx)},Modifier.fillMaxWidth()){Text(if(allowed)"安装更新" else "允许安装")}
                }
                else->{
                    Button(onClick={if(info==null)u.check(true) else u.download()},Modifier.fillMaxWidth()){
                        Text(if(info==null)"立即检查" else if(phase==Phase.FAILED)"重新下载" else "下载更新")
                    }
                    if(info!=null){
                        Hint("下载后会核对文件大小、SHA-256、应用标识、版本和签名。安装由你确认。")
                        Row {
                            TextButton(onClick={u.check(true)}){Text("重新检查")}
                            TextButton(onClick={u.skip();b.back();b.say("已跳过该版本的自动提示")}){Text("跳过此版本")}
                        }
                    }
                }
            }
            if(u.checked>0)Hint("上次成功检查  "+Instant.ofEpochMilli(u.checked).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
        }
        Panel {
            Toggle("自动检查更新",u.automatic,"打开应用时检查，每 24 小时最多一次。",u::setAuto)
            Hint("仅向 GitHub 请求公开版本信息，不上传课表、截图或 API 密钥。下载需手动确认。")
            HorizontalDivider(color=colors.outlineVariant)
            TextButton(onClick={
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW,"$RELEASES/latest".toUri())) }
                    .onFailure{b.say("请使用浏览器访问 github.com/$PROJECT/releases")}
            }){Text("打开 GitHub 发布页");Glyph(Mark.Right,size=16)}
        }
    }
}
