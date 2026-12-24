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

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.qingke.timetable.BuildConfig
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay


@Composable fun App(board:Board) {
    val book by board.data.collectAsStateWithLifecycle()
    val dim=when(book?.prefs?.dark){1->false;2->true;else->isSystemInDarkTheme()}
    val view=LocalView.current
    SideEffect {
        val window=(view.context as? Activity)?.window
        if(window!=null) WindowCompat.getInsetsController(window,view).apply {
            isAppearanceLightStatusBars=!dim
            isAppearanceLightNavigationBars=!dim
        }
    }

    val owner=LocalLifecycleOwner.current
    LaunchedEffect(owner){
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED){
            while(true){
                val now=java.time.LocalDateTime.now()
                board.dayChanged(now.toLocalDate())
                board.minute=now.hour*60+now.minute
                delay(60000L-System.currentTimeMillis()%60000L)
            }
        }
    }
    QingTheme(dim) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
                val state=book
                if(!board.loaded || state==null) {
                    val error=board.problem
                    if(error==null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                    else Column(Modifier.padding(24.dp).align(Alignment.Center)) {
                        Text(error)
                        Button(onClick=board::load){Text("重试")}
                    }
                } else {
                    Box(Modifier.widthIn(max=960.dp).fillMaxSize()) { Content(board,state) }
                    board.undo?.let { item->
                        Snackbar(Modifier.align(Alignment.BottomCenter).padding(horizontal=12.dp).padding(bottom=if(board.pages.isEmpty())78.dp else 12.dp),
                            action={ TextButton(onClick={board.restore(item)}){Text("撤销",color=colors.inversePrimary)} }
                        ){Text(item.text)}
                    }
                    if(board.busy) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                }
            }
        }
    }
}

@Composable private fun Content(b:Board,book:Book) {
    val t=book.active()
    val entries=remember(t) { t.lessons() }
    val page=b.pages.lastOrNull()
    BackHandler(enabled=page!=null || b.tab!=1) { if(page!=null)b.back() else b.tab=1 }
    key(page,t.id) {
        when(page) {
            is EditCourse -> CourseEditor(b,t,page)
            is EditTerm -> TermEditor(b,book,page)
            Section.UPDATES -> UpdateScreen(b)
            Section.CLOUD -> CloudConfig(b)
            Section.FILES -> FilesPage(b,book)
            Section.IMPORT -> ImportMenu(b,book)
            is WidgetView -> {
                val term=book.terms.firstOrNull{it.id==page.id}?:t
                val rows=term.lessons().filter{if(page.week)term.week(it.date)==term.week(b.today) else it.date==b.today}
                Form(term.name,b::back){
                    if(rows.isEmpty())Hint("暂无课程")
                    rows.groupBy{it.date}.forEach{(date,items)->
                        Panel(date.pretty()) {
                            items.forEach{row-> Text(row.course.name+"  "+row.course.timeRange(term)+"  "+row.course.room) }
                        }
                    }
                    Button(onClick={b.commit(after={b.home(term)}){it.select(term.id)}}){Text("切换到这张课表")}
                }
            }
            is SchoolPage -> SchoolUi(b,page)
            is Scan -> ScanPage(b,page)
            is Preview -> ImportPreview(b,page)
            is EditAgenda -> EventEditor(b,page)
            Section.NOTIFY -> Notifications(b,book)
            is Change -> Changes(b,t,page.lesson)
            Section.MANAGE -> Manage(b,t)
            Section.STYLE -> Appearance(b,t)
            Section.TIMES -> TimeEditor(b,t)
            Section.TABLES -> Tables(b,book)
            null -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when(b.tab) {
                        0 -> Daily(b,book,entries)
                        1 -> Timetable(b,t,entries)
                        2 -> Profile(b,book)
                    }
                }
                Navigation(b)
            }
        }
    }
    if(page==null && b.details.isEmpty() && !b.chooseWeek)UpdateNotice(b)
    if(b.details.isNotEmpty())LessonSheet(b,t)
    if(b.chooseWeek)WeekSheet(b,t,entries)
}

@Composable private fun Navigation(b:Board) {
    HorizontalDivider(color=colors.outlineVariant,thickness=.6.dp)
    Row(Modifier.fillMaxWidth().background(colors.surface).navigationBarsPadding().padding(vertical=6.dp)) {
        val icons=listOf(Mark.Calendar,Mark.Grid,Mark.Me)
        listOf("日程","课表","我的").forEachIndexed { i,label ->
            val active=b.tab==i
            val tint=if(active)brand else muted
            Column(Modifier.weight(1f).clickable { b.tab=i }.padding(vertical=2.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.size(62.dp,32.dp).clip(CircleShape).background(if(active)colors.primaryContainer else Color.Transparent),
                    contentAlignment=Alignment.Center) { Glyph(icons[i],tint=tint,size=22) }
                Spacer(Modifier.height(2.dp))
                Text(label,fontSize=12.sp,lineHeight=16.sp,color=tint,fontWeight=if(active)FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable private fun ProfileGroup(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surface).padding(4.dp),
        content=content)
}

@Composable fun Profile(b:Board,book:Book) {
    val t=book.active()
    Column(Modifier.fillMaxSize().background(colors.background)) {
        Header("我的") {
            TextButton(onClick={ b.updates.notice=false; b.open(Section.UPDATES) }) {
                Glyph(Mark.Import,size=17)
                Spacer(Modifier.width(5.dp))
                Text(when(b.updates.phase){
                    app.qingke.timetable.update.Phase.READY -> "继续安装"
                    app.qingke.timetable.update.Phase.DOWNLOADING -> "下载中"
                    else -> if(b.updates.release!=null)"有新版本" else "检查更新"
                })
            }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=28.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.primaryContainer)
                .clickable { b.open(Section.TABLES) }.padding(20.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Glyph(Mark.Layers,tint=colors.onPrimaryContainer)
                    Text("  ${t.name}",Modifier.weight(1f),fontSize=20.sp,fontWeight=FontWeight.Bold,color=colors.onPrimaryContainer)
                    Glyph(Mark.Right,tint=colors.onPrimaryContainer,size=18)
                }
                Spacer(Modifier.height(10.dp))
                Text("${t.startDate} 开学   ·   ${t.weekCount} 周   ·   ${t.courses.map { it.name }.distinct().size} 门课",
                    color=colors.onPrimaryContainer,fontSize=14.sp)
            }
            ProfileGroup {
                Menu(Mark.Layers,"课表管理","新建、切换和管理学期"){ b.open(Section.TABLES) }
                Menu(Mark.Calendar,"学期设置","开学日期、周数、每周首日"){ b.open(EditTerm(t)) }
                Menu(Mark.Clock,"作息时间","每天 ${t.periods.size} 节课"){ b.open(Section.TIMES) }
            }
            ProfileGroup {
                Menu(Mark.Book,"课程管理","分组、编辑与批量删除"){b.open(Section.MANAGE)}
                Menu(Mark.Swap,"调休与撤销","移动、互换或取消整天课程"){b.open(Change())}
                Menu(Mark.Adjust,"课表外观","周末列、背景和课程卡片"){b.open(Section.STYLE)}
            }
            ProfileGroup {Menu(Mark.Alarm,"提醒与桌面组件","通知权限、提前时间和组件绑定"){b.open(Section.NOTIFY)}}
            ProfileGroup {
                Menu(Mark.Import,"导入课程"){b.open(Section.IMPORT)}
                Menu(Mark.Cloud,"云端 AI 设置","可选 · 使用自己的服务和密钥"){b.open(Section.CLOUD)}
                Menu(Mark.Share,"分享与备份","个人备份、分享文件、ICS 日历"){b.open(Section.FILES)}
            }
            Panel("显示模式") {
                Options(listOf("跟随系统","浅色","深色"),book.prefs.dark) { mode ->
                    b.commit(after={}) { it.copy(prefs=it.prefs.copy(dark=mode)) }
                }
            }
            Text("晴课  ${BuildConfig.VERSION_NAME}  ·  数据保存在本机",Modifier.fillMaxWidth(),textAlign=TextAlign.Center,color=muted,fontSize=12.sp)
        }
    }
}
