package app.qingke.timetable.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.core.graphics.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.qingke.timetable.R
import app.qingke.timetable.core.*
import app.qingke.timetable.data.WallpaperFiles
import kotlinx.coroutines.*
import kotlin.math.roundToInt

private val artIds=listOf(R.drawable.paper_mist,R.drawable.paper_koi,R.drawable.paper_sea,R.drawable.paper_pine)
private val artNames=listOf("远山","游鱼","晴海","松间","素纸")

@Composable internal fun paperBitmap(preset:Int,local:String="",small:Boolean=false):Bitmap? {
    val app=LocalContext.current.applicationContext
    return key(preset,local,small){
        val bitmap by produceState<Bitmap?>(null){
            value=withContext(Dispatchers.IO){
                val photo=if(local.isNotBlank())WallpaperFiles.read(app,local) else null
                photo ?: artIds.getOrNull(preset)?.let{res->
                    BitmapFactory.decodeResource(app.resources,res,BitmapFactory.Options().apply{
                        inScaled=false
                        inSampleSize=if(small)4 else 1
                    })
                }
            }
        }
        bitmap
    }
}

private fun blurBitmap(image:Bitmap,amount:Int):Bitmap {
    val scale=minOf(1f,640f/maxOf(image.width,image.height))
    val w=(image.width*scale).roundToInt().coerceAtLeast(1)
    val h=(image.height*scale).roundToInt().coerceAtLeast(1)
    val small=image.scale(w,h,true)
    val pixels=IntArray(w*h)
    small.getPixels(pixels,0,w,0,0,w,h)
    soften(pixels,w,h,amount)
    return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
}

@Composable fun PaperBackdrop(style:Style,pending:Bitmap?=null){
    val p=style.paper
    val photo=style.photoVisible
    val dim=LocalDim.current
    val surface=colors.background
    val texture=colors.onBackground.copy(alpha=if(photo).023f else if(dim).045f else .054f)
    val raw=if(photo && pending!=null)pending else paperBitmap(p.preset,if(photo)style.wallpaper else "")
    val image=key(raw){
        val soft by produceState(raw,p.blur){
            if(raw==null || p.blur==0){value=raw;return@produceState}
            delay(65)
            val output=withContext(Dispatchers.Default){blurBitmap(raw,p.blur)}
            ensureActive()
            value=output
        }
        remember(soft){soft?.asImageBitmap()}
    }
    val filter=remember(photo,dim,p.brightness){
        val amount=if(photo)p.brightness/100f else if(dim)-.8f else 1f
        val offset=if(dim && !photo)221f else 0f
        ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
            amount,0f,0f,0f,offset, 0f,amount,0f,0f,offset,
            0f,0f,amount,0f,offset, 0f,0f,0f,1f,0f)))
    }
    Canvas(Modifier.fillMaxSize().clip(androidx.compose.ui.graphics.RectangleShape)){
        drawRect(surface)
        if(image!=null && size.width>=1 && size.height>=1){
            val frame=p.frame(image.width,image.height,size.width.roundToInt(),size.height.roundToInt(),photo)
            drawImage(image,dstOffset=IntOffset(frame.left,frame.top),
                dstSize=IntSize(frame.width,frame.height),alpha=p.strength/100f,
                colorFilter=filter,filterQuality=FilterQuality.Low)
            if(photo)drawRect(Brush.verticalGradient(
                0f to surface.copy(alpha=.93f),.19f to surface.copy(alpha=.54f),
                .48f to surface.copy(alpha=.12f),1f to surface.copy(alpha=.42f)))
        }
        if(p.texture){
            val step=5.dp.toPx().roundToInt().coerceAtLeast(1)
            val stroke=maxOf(1f,density*.32f)
            for(x in 0..size.width.toInt() step step)drawLine(texture,Offset(x.toFloat(),0f),Offset(x.toFloat(),size.height),stroke)
            for(y in 0..size.height.toInt() step step)drawLine(texture,Offset(0f,y.toFloat()),Offset(size.width,y.toFloat()),stroke)
        }
        if(p.texture || !photo)drawRect(Brush.verticalGradient(
            0f to surface.copy(alpha=.92f),.16f to surface.copy(alpha=.3f),.55f to Color.Transparent))
    }
}

@Composable private fun Swatches(draft:PaperDraft){
    val s=draft.style
    val density=LocalDensity.current
    val wide=density.fontScale>1.27f
    val scroll=if(wide)Modifier.horizontalScroll(rememberScrollState()) else Modifier
    Row(Modifier.fillMaxWidth().then(scroll).selectableGroup(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        artNames.forEachIndexed{i,label->
            val picked=!s.photoVisible && s.paper.preset==i
            val shape=RoundedCornerShape(12.dp)
            val size=if(wide)Modifier.width(maxOf(70.dp,with(density){34.sp.toDp()})) else Modifier.weight(1f)
            Column(size.clip(shape).selectable(selected=picked,role=Role.RadioButton){
                draft.style=s.selectPaper(i)
            },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)){
                Box(Modifier.fillMaxWidth().height(68.dp)
                    .border(if(picked)2.dp else 1.dp,if(picked)brand else colors.outlineVariant,shape)
                    .padding(if(picked)4.dp else 1.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xfff9f8f3))){
                    paperBitmap(i,small=true)?.let{
                        Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,alignment=Alignment.BottomCenter)
                    }
                    if(picked)Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp).background(brand,CircleShape),
                        contentAlignment=Alignment.Center){Glyph(Mark.Check,tint=colors.onPrimary,size=14)}
                }
                Text(label,fontSize=13.sp,maxLines=1,color=if(picked)brand else muted,fontWeight=if(picked)FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun Meter(label:String,n:Int,lo:Int,hi:Int,suffix:String="%",onValue:(Int)->Unit){
    Column{
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text(label,Modifier.weight(1f),fontSize=15.sp)
            Text("$n$suffix",color=muted,fontSize=14.sp)
        }
        Slider(value=n.toFloat(),onValueChange={onValue(it.roundToInt())},
            thumb={
                Box(Modifier.size(20.dp).shadow(3.dp,CircleShape)
                    .background(Color.White,CircleShape).border(.7.dp,Color(0x24000000),CircleShape))
            },track={
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.outlineVariant)){
                    Box(Modifier.fillMaxWidth((n-lo).toFloat()/(hi-lo)).fillMaxHeight().background(brand))
                }
            },
            valueRange=lo.toFloat()..hi.toFloat(),modifier=Modifier.semantics{
                contentDescription=label;stateDescription="$n$suffix"
            })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PaperSheet(b:Board,draft:PaperDraft){
    val ctx=LocalContext.current
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
        if(uri!=null)b.choosePhoto(draft,uri)
    }
    val s=draft.style
    val p=s.paper
    val edit={next:Paper->draft.style=s.copy(paper=next)}
    val enabled=!draft.loading && !b.busy
    val large=LocalDensity.current.fontScale>1.4f
    val scroll=rememberScrollState()
    val sheet=rememberModalBottomSheetState(skipPartiallyExpanded=true,confirmValueChange={
        it!=SheetValue.Hidden || !b.busy
    })
    ModalBottomSheet(onDismissRequest=b::cancelPaper,sheetState=sheet,
        containerColor=colors.surface,scrimColor=Color.Transparent,dragHandle=null){
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp).padding(bottom=6.dp)){
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top=8.dp).width(36.dp).height(4.dp)
                .background(colors.outlineVariant,CircleShape))
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(4.dp)){
                TextButton(onClick=b::cancelPaper,enabled=!b.busy,contentPadding=PaddingValues(4.dp)){Text("取消")}
                if(!large)Text("自定义背景",fontWeight=FontWeight.Bold,fontSize=18.sp,
                    modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                else Spacer(Modifier.weight(1f))
                TextButton(onClick={draft.preview=!draft.preview},contentPadding=PaddingValues(4.dp)){
                    Text(if(draft.preview)"调整" else "预览")
                }
                Button(onClick={b.applyPaper(draft)},enabled=enabled,contentPadding=PaddingValues(horizontal=14.dp,vertical=6.dp)){
                    Text("完成",fontWeight=FontWeight.Bold)
                }
            }
            if(!enabled)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(!draft.preview)Column(Modifier.fillMaxWidth().fillMaxHeight(if(large).69f else .54f)
                .verticalScroll(scroll).padding(horizontal=3.dp).padding(bottom=16.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(if(large)"背景" else "选择背景",Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                    TextButton(onClick={draft.clear(true)},enabled=enabled){
                        Glyph(Mark.Undo,size=16);Spacer(Modifier.width(5.dp));Text("恢复默认")
                    }
                }
                Swatches(draft)
                Button(enabled=enabled,onClick={
                    runCatching{picker.launch("image/*")}.onFailure{b.say("无法打开相册，请检查系统文件选择器")}
                },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){
                    Glyph(Mark.Image,size=20);Spacer(Modifier.width(8.dp))
                    Text(if(draft.loading)"正在读取图片…" else if(s.wallpaper.isBlank())"从相册选择图片" else "更换图片")
                }
                if(s.wallpaper.isNotBlank()){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                            .selectable(selected=s.photoVisible,enabled=enabled){edit(p.copy(usePhoto=true))}
                            .heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(9.dp)){
                            val thumb=draft.image ?: key(s.wallpaper){
                                val bitmap by produceState<Bitmap?>(null){
                                    value=withContext(Dispatchers.IO){
                                        WallpaperFiles.read(ctx,s.wallpaper,small=true)
                                    }
                                }
                                bitmap
                            }
                            thumb?.let{Image(it.asImageBitmap(),null,Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)),contentScale=ContentScale.Crop)}
                            Text(if(s.photoVisible)if(large)"已选" else "正在使用照片" else if(large)"选用" else "使用已选照片",fontSize=14.sp)
                        }
                        TextButton(onClick={draft.clear(false)},enabled=enabled){Text("移除图片",color=colors.error)}
                    }
                }
                HorizontalDivider(color=colors.outlineVariant)
                Meter("背景可见度",p.strength,0,100){edit(p.copy(strength=it))}
                Meter("背景模糊",p.blur,0,22,""){edit(p.copy(blur=it))}
                Meter("课程卡片不透明度",s.opacity,35,100){draft.style=s.copy(opacity=it)}
                Toggle("黑白课程卡片",p.monochrome,"关闭后使用课程原来的颜色"){edit(p.copy(monochrome=it))}
                Toggle("方格纸纹理",p.texture){edit(p.copy(texture=it))}
                if(s.photoVisible){
                    HorizontalDivider(color=colors.outlineVariant)
                    Text("照片取景",fontWeight=FontWeight.SemiBold)
                    Hint("照片铺满屏幕后，可移动超出边缘的部分。放大图片可增加移动范围。")
                    Meter("图片亮度",p.brightness,45,145){edit(p.copy(brightness=it))}
                    Meter("图片缩放",p.zoom,100,220){edit(p.copy(zoom=it))}
                    Meter("左右取景",p.x,0,100){edit(p.copy(x=it))}
                    Meter("上下取景",p.y,0,100){edit(p.copy(y=it))}
                    OutlinedButton(onClick={edit(p.centered())}){Text("重置取景和亮度")}
                }
                Hint("点「完成」保存到「${draft.term.name}」。照片仅保存在本机，不随课表分享或备份。")
            }
        }
    }
}
