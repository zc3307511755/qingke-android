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

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions

private val light = lightColorScheme(
    primary=Color(0xFF191917),onPrimary=Color.White,primaryContainer=Color(0xFFE6E5DF),onPrimaryContainer=Color(0xFF171714),
    secondary=Color(0xFF575751),secondaryContainer=Color(0xFFE7E6E0),onSecondaryContainer=Color(0xFF1A1A18),
    background=Color(0xFFF8F7F3),onBackground=Color(0xFF191918),surface=Color(0xFFFFFEFB),onSurface=Color(0xFF191918),
    surfaceVariant=Color(0xFFECEBE6),onSurfaceVariant=Color(0xFF5F5F58),outline=Color(0xFF78786E),
    outlineVariant=Color(0xFFDDDBD3),surfaceContainer=Color(0xFFF2F1EC),surfaceContainerHigh=Color.White,
    surfaceContainerLow=Color(0xFFF7F6F1),surfaceContainerHighest=Color(0xFFE4E3DC),inverseSurface=Color(0xFF21211F),inverseOnSurface=Color.White,
    inversePrimary=Color(0xFFFFE0A1),surfaceTint=Color.Transparent,error=Color(0xFFA12B2D))
private val dark = darkColorScheme(
    primary=Color(0xFFF7F6F0),onPrimary=Color(0xFF1B1B18),primaryContainer=Color(0xFF393934),onPrimaryContainer=Color(0xFFF8F7EF),
    secondary=Color(0xFFD6D5CD),secondaryContainer=Color(0xFF3E3D39),onSecondaryContainer=Color(0xFFF1F0E7),
    background=Color(0xFF151513),onBackground=Color(0xFFF7F6F0),surface=Color(0xFF232320),onSurface=Color(0xFFF7F6F0),
    surfaceVariant=Color(0xFF353530),onSurfaceVariant=Color(0xFFC9C8BF),outline=Color(0xFF98988F),
    outlineVariant=Color(0xFF42423E),surfaceContainer=Color(0xFF232320),surfaceContainerHigh=Color(0xFF33332F),
    surfaceContainerLow=Color(0xFF1E1E1A),surfaceContainerHighest=Color(0xFF484844),inverseSurface=Color(0xFFF8F7EF),inverseOnSurface=Color(0xFF141411),
    inversePrimary=Color(0xFF614211),surfaceTint=Color.Transparent,error=Color(0xFFFFB4AB))
val colors:ColorScheme @Composable get()=MaterialTheme.colorScheme
val muted:Color @Composable get()=colors.onSurfaceVariant
val brand:Color @Composable get()=colors.primary
val LocalDim=staticCompositionLocalOf { false }

@Composable fun QingTheme(dim:Boolean,content:@Composable ()->Unit) {
    CompositionLocalProvider(LocalDim provides dim) { MaterialTheme(colorScheme=if(dim) dark else light,content=content) }
}

data class Ink(val fill:Color,val text:Color)
private val baseInk=listOf(
    0xFFDAD6EB to 0xFF443C62,0xFFC1DCED to 0xFF23445A,0xFFC9DFC7 to 0xFF25462C,
    0xFFF5D0B4 to 0xFF673A23,0xFFEDCAC9 to 0xFF602F34,0xFFF8DD97 to 0xFF3B2E17,
    0xFFF1E0FF to 0xFF723199,0xFFE6F1CE to 0xFF416311,0xFFFFE2DF to 0xFF983128,
    0xFFFFF1C4 to 0xFF7C5011,0xFFE1E9F8 to 0xFF304B85,0xFFDAF0ED to 0xFF115957
).map { Ink(Color(it.first),Color(it.second)) }

fun paintFor(index:Int,palette:Int,dim:Boolean,monochrome:Boolean=false):Ink {
    if(monochrome)return if(dim) Ink(Color(0xFF393936),Color(0xFFF6F5F1)) else Ink(Color(0xFFE7E6E0),Color(0xFF21211F))
    val base=baseInk[index.mod(baseInk.size)]
    val swatch=when(palette) {
        1 -> Ink(lerp(base.fill,Color.White,.48f),base.text)
        2 -> Ink(lerp(base.fill,base.text,.17f),lerp(base.text,Color.Black,.28f))
        3 -> Ink(lerp(base.fill,Color(0xFFBFEADD),.63f),lerp(base.text,Color(0xFF005445),.55f))
        else -> base
    }
    return if(dim) Ink(lerp(Color(0xFF0D1B20),swatch.text,.54f),swatch.fill) else swatch
}
@Composable fun ink(index:Int,palette:Int=0)=paintFor(index,palette,LocalDim.current)

@Composable fun courseInk(index:Int,style:Style,active:Boolean=false):Ink {
    if(active && style.paper.monochrome)return Ink(brand,colors.onPrimary)
    return paintFor(index,style.palette,LocalDim.current,style.paper.monochrome)
}

enum class Mark(val path:String) {
    Upload("M12 16V3M7 8L12 3L17 8M4 13V19Q4 21 6 21H18Q20 21 20 19V13"),
    Arrows("M7 9L12 4L17 9M7 15L12 20L17 15"),
    Gear("M10 2L9.3 4.6L7.3 5.5L4.8 4.4L2.5 8.4L4.5 10.2V13.7L2.5 15.6L4.8 19.6L7.3 18.5L9.3 19.4L10 22H14L14.7 19.4L16.7 18.5L19.2 19.6L21.5 15.6L19.5 13.7V10.2L21.5 8.4L19.2 4.4L16.7 5.5L14.7 4.6L14 2ZM16 12A4 4 0 1 1 8 12A4 4 0 1 1 16 12Z"),
    Calendar("M5 5H19Q21 5 21 7V19Q21 21 19 21H5Q3 21 3 19V7Q3 5 5 5ZM3 10H21M7 3V7M17 3V7M8 15L11 18L16 13"),
    Grid("M5 4H19Q21 4 21 6V18Q21 20 19 20H5Q3 20 3 18V6Q3 4 5 4ZM3 9H21M3 14.5H21M9 9V20M15 9V20"),
    Me("M16 7.5A4 4 0 1 1 8 7.5A4 4 0 1 1 16 7.5M4 21C4 12 20 12 20 21"),
    Plus("M5 12H19M12 5V19"), Minus("M5 12H19"),Close("M6 6L18 18M18 6L6 18"),
    Import("M12 3V15M7 10L12 15L17 10M4 15V19Q4 21 6 21H18Q20 21 20 19V15"),
    Share("M9 12A3 3 0 1 1 3 12A3 3 0 1 1 9 12M21 5A3 3 0 1 1 15 5A3 3 0 1 1 21 5M21 19A3 3 0 1 1 15 19A3 3 0 1 1 21 19M8.7 10.7L15.3 6.3M8.7 13.3L15.3 17.7"),
    Right("M9 5L16 12L9 19"),Left("M15 5L8 12L15 19"),Down("M6 9L12 15L18 9"),
    Back("M20 12H4M11 5L4 12L11 19"),Check("M4 12L10 18L20 6"),
    Clock("M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12M12 7V12L15.5 14.5"),
    Book("M20 20H6Q3 20 3 17V6Q3 3 6 3H20V16H6Q3 16 3 18M18 16V20M8 7H15M8 11H12"),
    Layers("M2 8L12 3L22 8L12 13ZM2 12L12 17L22 12M2 16L12 21L22 16"),
    Swap("M3 8H20L16 4M21 16H4L8 20"),
    Adjust("M3 7H7M13 7H21M3 17H12M18 17H21M13 7A3 3 0 1 1 7 7A3 3 0 1 1 13 7M18 17A3 3 0 1 1 12 17A3 3 0 1 1 18 17"),
    Edit("M4 15L16 3Q17 2 18 3L21 6Q22 7 21 8L9 20L3 21ZM14 5L19 10M13 21H21"),
    Delete("M3 6H21M9 6V3H15V6M5 6L6 20Q6 21 7 21H17Q18 21 18 20L19 6M10 10V17M14 10V17"),
    Alarm("M4 17Q6 15 6 9C6 1 18 1 18 9Q18 15 20 17ZM10 20Q12 23 14 20M12 2V3"),
    Image("M5 3H19Q21 3 21 5V19Q21 21 19 21H5Q3 21 3 19V5Q3 3 5 3ZM3 17L8 12L12 16L17 10L21 14M10 8A1.5 1.5 0 1 1 7 8A1.5 1.5 0 1 1 10 8"),
    File("M5 3H14L20 9V21H5ZM14 3V9H20M9 13H16M9 17H14"),
    Cloud("M8 18H7C0 18 1 9 6 9C8 1 18 3 18 10C24 10 23 18 18 18H16M12 21V11M9 14L12 11L15 14"),
    Info("M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12M12 11V16M12 7.5V8"),
    Place("M12 21Q4 13 4 9A8 8 0 1 1 20 9Q20 13 12 21ZM15 9A3 3 0 1 1 9 9A3 3 0 1 1 15 9"),
    School("M2 8L12 3L22 8L12 13ZM6 10V17L12 20L18 17V10M22 8V15"),
    Stars("M10 4Q11 12 19 13Q11 14 10 22Q9 14 1 13Q9 12 10 4ZM19 2V8M16 5H22"),
    Widgets("M3 4H10V11H3ZM14 4H21V11H14ZM3 15H10V21H3ZM14 18H21M17.5 14.5V21.5"),
    Undo("M3 10H14C23 10 23 20 14 20H10M8 5L3 10L8 15"),
    Copy("M9 9H21V21H9ZM5 15H3V3H15V5"),
    Search("M18 10.5A7.5 7.5 0 1 1 3 10.5A7.5 7.5 0 1 1 18 10.5M16 16L21 21");
    val vector:ImageVector by lazy {
        ImageVector.Builder(name,24.dp,24.dp,24f,24f).apply {
            addPath(PathParser().parsePathString(path).toNodes(),stroke=SolidColor(Color.Black),
                strokeLineWidth=1.8f,strokeLineCap=StrokeCap.Round,strokeLineJoin=StrokeJoin.Round)
        }.build()
    }
}
@Composable fun Glyph(mark:Mark,label:String?=null,tint:Color=LocalContentColor.current,size:Int=22) {
    Icon(mark.vector,label,Modifier.size(size.dp),tint=tint)
}
@Composable fun Action(mark:Mark,label:String,tint:Color=colors.onSurface,run:()->Unit) {
    IconButton(onClick=run) { Glyph(mark,label,tint,23) }
}

@Composable fun Header(title:String,sub:String="",back:(()->Unit)?=null,actions:@Composable RowScope.()->Unit={}) {
    Row(Modifier.fillMaxWidth().padding(start=if(back!=null)4.dp else 20.dp,end=6.dp).heightIn(min=64.dp),verticalAlignment=Alignment.CenterVertically) {
        if(back!=null)Action(Mark.Back,"返回",run=back)
        Column(Modifier.weight(1f).padding(vertical=10.dp)) {
            Text(title,fontSize=if(back==null)29.sp else 21.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
            if(sub.isNotBlank()) Text(sub,fontSize=13.sp,color=muted,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        actions()
    }
}

@Composable fun Form(title:String,back:()->Unit,save:(()->Unit)?=null,label:String="保存",body:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxSize().background(colors.background)) {
        Header(title,back=back) {
            if(save!=null)Button(onClick=save,contentPadding=PaddingValues(horizontal=16.dp,vertical=8.dp)){ Text(label,fontWeight=FontWeight.SemiBold,fontSize=15.sp) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=32.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp),content=body)
    }
}
@Composable fun Panel(title:String="",pad:Int=16,body:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(colors.surface).padding(pad.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(title.isNotEmpty())Text(title,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
        body()
    }
}
@Composable fun Hint(text:String,error:Boolean=false) {
    Text(text,color=if(error)colors.error else muted,fontSize=14.sp,lineHeight=21.sp)
}
@Composable fun Menu(mark:Mark,title:String,sub:String="",danger:Boolean=false,go:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=go).padding(horizontal=15.dp,vertical=10.dp).heightIn(min=35.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        val tone=if(danger)colors.error else brand
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(tone.copy(alpha=.067f)),contentAlignment=Alignment.Center){
            Glyph(mark,tint=tone,size=20)
        }
        Column(Modifier.weight(1f)) {
            Text(title,fontWeight=FontWeight.Medium,fontSize=16.sp,color=if(danger)colors.error else colors.onSurface)
            if(sub.isNotBlank())Text(sub,color=muted,fontSize=13.sp,lineHeight=19.sp)
        }
        Glyph(Mark.Right,tint=muted,size=16)
    }
}

@Composable fun Options(items:List<String>,value:Int,modifier:Modifier=Modifier,select:(Int)->Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surfaceVariant).padding(3.dp)) {
        items.forEachIndexed { i,title ->
            val chosen=i==value
            Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if(chosen)colors.surface else Color.Transparent)
                .selectable(selected=chosen,role=Role.Tab){select(i)}.heightIn(min=44.dp).padding(3.dp),contentAlignment=Alignment.Center) {
                Text(title,textAlign=TextAlign.Center,fontSize=14.sp,lineHeight=18.sp,color=if(chosen)brand else muted,
                    fontWeight=if(chosen)FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
@Composable fun Toggle(title:String,value:Boolean,sub:String="",change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!value) },verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title,fontSize=15.sp)
            if(sub.isNotBlank())Hint(sub)
        }
        Switch(value,onCheckedChange=change)
    }
}

@Composable fun Field(title:String,value:String,modifier:Modifier=Modifier,number:Boolean=false,multi:Boolean=false,change:(String)->Unit) {
    OutlinedTextField(value,onValueChange=change,label={Text(title)},singleLine=!multi,minLines=if(multi)2 else 1,
        keyboardOptions=KeyboardOptions(keyboardType=if(number) KeyboardType.Number else KeyboardType.Text),
        modifier=modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),
        colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=colors.outlineVariant))
}
@Composable fun Chip(title:String,selected:Boolean=false,modifier:Modifier=Modifier,onClick:()->Unit) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(if(selected)colors.primaryContainer else colors.surfaceVariant)
        .semantics{this.selected=selected}.clickable(onClick=onClick).heightIn(min=44.dp).padding(horizontal=11.dp,vertical=5.dp),contentAlignment=Alignment.Center) {
        Text(title,color=if(selected)colors.onPrimaryContainer else colors.onSurface,fontSize=14.sp,fontWeight=FontWeight.Medium,textAlign=TextAlign.Center)
    }
}

@Composable fun Stepper(title:String,value:Int,range:IntRange,suffix:String="",change:(Int)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f),fontSize=15.sp)
        IconButton(onClick={change(value-1)},enabled=value>range.first){ Glyph(Mark.Minus,"减少$title",size=18) }
        Text("$value$suffix",fontWeight=FontWeight.Bold,fontSize=16.sp)
        IconButton(onClick={change(value+1)},enabled=value<range.last){ Glyph(Mark.Plus,"增加$title",size=18) }
    }
}

@Composable fun DateField(title:String,date:LocalDate,agenda:Boolean=false,change:(LocalDate)->Unit) {
    val context=LocalContext.current
    val stack=androidx.compose.ui.platform.LocalDensity.current.fontScale>1.18f
    Column(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable {
        DatePickerDialog(context,{_,y,m,d->change(LocalDate.of(y,m+1,d))},date.year,date.monthValue-1,date.dayOfMonth).show()
    },verticalArrangement=Arrangement.Center) {
        if(agenda){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Text(if(date.year==LocalDate.now().year)date.pretty() else "${date.year}年${date.pretty()}",
                    Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=15.sp)
                if(!stack)Text(title,color=muted,fontSize=13.sp)
                Glyph(Mark.Calendar,tint=brand,size=17)
            }
            if(stack)Text(title,color=muted,fontSize=13.sp)
            return@Column
        }
        if(stack)Text(title,fontSize=15.sp)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(!stack)Text(title,Modifier.weight(1f),fontSize=15.sp)
            Text("$date  ${dayName(date.dayOfWeek.value)}",if(stack)Modifier.weight(1f) else Modifier,color=brand,fontWeight=FontWeight.Medium)
            Glyph(Mark.Calendar,tint=brand,size=19)
        }
    }
}

@Composable fun TimeChip(minutes:Int,title:String="",modifier:Modifier=Modifier,change:(Int)->Unit) {
    val context=LocalContext.current
    Chip(title+timeText(minutes),modifier=modifier) {
        TimePickerDialog(context,{_,h,m-> change(h*60+m) },minutes/60,minutes%60,true).show()
    }
}

@Composable fun Confirm(title:String,message:String,label:String="删除",dismiss:()->Unit,action:()->Unit) {
    AlertDialog(onDismissRequest=dismiss,title={Text(title)},text={Text(message)},dismissButton={TextButton(onClick=dismiss){Text("取消")}},
        confirmButton={TextButton(onClick={dismiss();action()}) { Text(label,color=if(label=="删除")colors.error else brand) }})
}
