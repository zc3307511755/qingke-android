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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.shadow
import app.qingke.timetable.update.Phase
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.qingke.timetable.BuildConfig
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay


@Composable fun App(board:Board,animateStart:Boolean=false) {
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
            var started by remember(animateStart) { mutableStateOf(!animateStart || !android.animation.ValueAnimator.areAnimatorsEnabled()) }
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
                val state=book
                if(!board.loaded || state==null) {
                    val error=board.problem
                    if(error==null && started) CircularProgressIndicator(Modifier.align(Alignment.Center))
                    else if(error!=null)Column(Modifier.padding(24.dp).align(Alignment.Center)) {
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
            if(!started && board.problem==null)InkArrival(board.loaded){started=true}
        }
    }
}

@Composable private fun Content(b:Board,book:Book) {
    val t=book.active()
    val entries=remember(t) { t.lessons() }
    val move=(b.pages.lastOrNull() as? Change)?.takeIf{it.lesson!=null}
    val page=if(move==null)b.pages.lastOrNull() else b.pages.getOrNull(b.pages.lastIndex-1)
    BackHandler(enabled=move!=null || page!=null || b.tab!=1) { if(move!=null || page!=null)b.back() else b.tab=1 }
    key(page,t.id) {
        when(page) {
            is EditCourse -> CourseEditor(b,t,page)
            is EditTerm -> TermEditor(b,book,page)
            Section.WELCOME -> FirstTerm(b,t)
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
            is MatchSheet -> MatchScreen(b,page)
            is Preview -> ImportPreview(b,page)
            is EditAgenda -> EventEditor(b,page)
            Section.NOTIFY -> Notifications(b,book)
            is Change -> Changes(b,t)
            Section.MANAGE -> Manage(b,t)
            Section.STYLE -> Appearance(b,t)
            Section.TIMES -> TimeEditor(b,t)
            Section.TABLES -> Tables(b,book)
            null -> {
                val preview=b.paper
                val shown=if(preview==null)t else t.copy(style=preview.style)
                Box(Modifier.fillMaxSize()){
                    PaperBackdrop(shown.style,preview?.image)
                    Column(Modifier.fillMaxSize()) {
                        val density=androidx.compose.ui.platform.LocalDensity.current
                        val window=androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
                        val compact=window.height/density.density<510f
                        if(!compact)PaperTools(b,t)
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when(b.tab) {
                                0 -> Daily(b,book,entries,shown)
                                1 -> Timetable(b,shown,entries)
                                2 -> Profile(b,book)
                            }
                        }
                        if(b.details.isEmpty() && !b.chooseWeek && preview==null)UpdateNotice(b)
                        Navigation(b,t,compact)
                    }
                }
            }
        }
    }
    b.paper?.let{PaperSheet(b,it)}
    if(move!=null)key(move){ChangeSheet(b,t,checkNotNull(move.lesson),move.target)}
    if(b.details.isNotEmpty())key(t.id,b.details.map{it.key}){LessonSheet(b,t)}
    if(b.chooseWeek)WeekSheet(b,t,entries)
}

@Composable private fun PaperTools(b:Board,t:Term) {
    Row(Modifier.fillMaxWidth().padding(start=17.dp,end=7.dp,top=5.dp,bottom=3.dp),
        verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.weight(1f).padding(end=6.dp)){
            Icon(androidx.compose.ui.res.painterResource(app.qingke.timetable.R.drawable.ic_qingke),
                contentDescription="晴课",modifier=Modifier.widthIn(max=137.dp).fillMaxWidth().aspectRatio(3.8f),tint=brand)
        }
        Action(Mark.Import,"导入课程"){b.open(Section.IMPORT)}
        Action(Mark.Upload,"分享与备份"){b.open(Section.FILES)}
        Action(Mark.Image,"自定义背景"){b.editPaper(t)}
        Action(Mark.Gear,"课表外观设置"){b.open(Section.STYLE)}
    }
}

@Composable private fun Navigation(b:Board,t:Term,compact:Boolean) {
    var menu by remember{mutableStateOf(false)}
    val darkInk=Color(0xFF151514)
    val lightPaper=Color(0xFFFAF9F5)
    val density=androidx.compose.ui.platform.LocalDensity.current
    val squeezed=androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width/density.density < 360f
    val stacked=density.fontScale>1.34f || squeezed && density.fontScale>1.15f
    val button=if(compact || squeezed)52.dp else 57.dp
    val keyline=Modifier.border(.8.dp,Color.White.copy(alpha=.27f),CircleShape)
    Box(Modifier.fillMaxWidth().padding(horizontal=if(squeezed)10.dp else 17.dp,vertical=if(compact)2.dp else 8.dp),contentAlignment=Alignment.Center){
        Row(Modifier.widthIn(max=560.dp).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(if(squeezed)7.dp else 10.dp)){
            Row(Modifier.weight(1f).shadow(4.dp,CircleShape).background(darkInk,CircleShape).then(keyline)
                .selectableGroup().padding(if(squeezed)4.dp else 5.dp)){
                val icons=listOf(Mark.Calendar,Mark.Grid,Mark.Me)
                listOf("日程","课表","我的").forEachIndexed { i,label ->
                    val active=b.tab==i
                    val tint=if(active)darkInk else lightPaper
                    val item=Modifier.weight(1f).clip(CircleShape).background(if(active)lightPaper else Color.Transparent)
                        .selectable(selected=active,role=Role.Tab,onClick={b.tab=i}).heightIn(min=if(compact || squeezed)44.dp else 48.dp)
                    @Composable fun symbol(){
                        Box{
                            Glyph(icons[i],tint=tint,size=if(squeezed)17 else 19)
                            if(i==2 && b.updates.release!=null)
                                Box(Modifier.align(Alignment.TopEnd).size(7.dp).background(Color(0xFFEC695B),CircleShape))
                        }
                    }
                    @Composable fun caption(){
                        Text(label,fontSize=if(squeezed || stacked)13.sp else 14.sp,lineHeight=17.sp,
                            color=tint,maxLines=1,fontWeight=if(active)FontWeight.Bold else FontWeight.Medium)
                    }
                    if(stacked)Column(item.padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        symbol();caption()
                    }else Row(item,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
                        symbol()
                        Spacer(Modifier.width(if(squeezed)3.dp else 6.dp))
                        caption()
                    }
                }
            }
            fun newEvent(){ b.open(EditAgenda(Agenda(date=b.date.toString()),true)) }
            Box{
                IconButton(onClick={
                    when(b.tab){
                        0->newEvent()
                        1->b.open(EditCourse(t.newCourse()))
                        else->menu=true
                    }
                },modifier=Modifier.size(button).shadow(4.dp,CircleShape).background(darkInk,CircleShape).then(keyline)){
                    Glyph(Mark.Plus,when(b.tab){0->"添加日程";1->"添加课程";else->"新建"},lightPaper,30)
                }
                DropdownMenu(menu,{menu=false}){
                    DropdownMenuItem(text={Text("添加课程")},onClick={menu=false;b.open(EditCourse(t.newCourse()))})
                    DropdownMenuItem(text={Text("添加日程")},onClick={menu=false;newEvent()})
                    DropdownMenuItem(text={Text("新建课表")},onClick={menu=false;b.open(EditTerm(Term(name="新学期"),true))})
                }
            }
        }
    }
}

@Composable private fun ProfileGroup(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp)).background(colors.surface.copy(alpha=.91f)).border(.7.dp,colors.onSurface.copy(alpha=.1f),RoundedCornerShape(19.dp)).padding(4.dp),
        content=content)
}

@Composable fun Profile(b:Board,book:Book) {
    val t=book.active()
    Column(Modifier.fillMaxSize()) {
        Header("我的") {
            TextButton(onClick={ b.updates.notice=false; b.open(Section.UPDATES) }) {
                Glyph(Mark.Import,size=17)
                Spacer(Modifier.width(5.dp))
                Text(when(b.updates.phase){
                    Phase.READY -> "继续安装"
                    Phase.DOWNLOADING -> "下载中"
                    else -> if(b.updates.release!=null)"有新版本" else "检查更新"
                })
            }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=28.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            val week=t.week(b.today)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surface.copy(alpha=.93f))
                .clickable { b.open(Section.TABLES) }.padding(18.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(14.dp)){
                Box(contentAlignment=Alignment.Center){
                    CircularProgressIndicator(progress={week.coerceIn(0,t.weekCount).toFloat()/t.weekCount},
                        modifier=Modifier.size(58.dp),color=brand,strokeWidth=5.dp,trackColor=colors.primaryContainer)
                    if(week in 1..t.weekCount)Text(week.toString(),fontSize=20.sp,fontWeight=FontWeight.Bold,color=brand)
                    else Glyph(Mark.Calendar,tint=brand)
                }
                Column(Modifier.weight(1f)){
                    Text(t.name,fontSize=20.sp,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
                    val status=when{week<1 -> "${t.startDate} 开学";week>t.weekCount -> "学期已结束";else->"第 $week / ${t.weekCount} 周"}
                    Hint("$status  ·  ${t.courses.map{it.name}.distinct().size} 门课")
                }
                Glyph(Mark.Right,tint=muted,size=16)
            }
            ProfileGroup {
                Menu(Mark.Image,"自定义背景","选照片、调整透明度和纸张纹理"){b.editPaper(t)}
                Menu(Mark.Layers,"课表管理"){ b.open(Section.TABLES) }
                Menu(Mark.Calendar,"学期设置","${t.startDate} 开学"){ b.open(EditTerm(t)) }
                Menu(Mark.Clock,"作息时间","每天 ${t.periods.size} 节课"){ b.open(Section.TIMES) }
            }
            ProfileGroup {
                Menu(Mark.Book,"课程管理"){b.open(Section.MANAGE)}
                Menu(Mark.Swap,"调休与撤销"){b.open(Change())}
                Menu(Mark.Adjust,"课表外观"){b.open(Section.STYLE)}
            }
            ProfileGroup {Menu(Mark.Alarm,"提醒与桌面组件",if(book.prefs.remind)"提前 ${book.prefs.advance} 分钟" else "课前提醒未开启"){b.open(Section.NOTIFY)}}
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
            Text("晴课  ${BuildConfig.VERSION_NAME}  ·  数据保存在本机",Modifier.fillMaxWidth().background(colors.surface.copy(alpha=.82f),CircleShape).padding(9.dp),textAlign=TextAlign.Center,color=muted,fontSize=12.sp)
        }
    }
}
