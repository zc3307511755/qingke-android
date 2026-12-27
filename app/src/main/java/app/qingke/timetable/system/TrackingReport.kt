package app.qingke.timetable.system

import android.app.NotificationManager
import android.os.Build
import app.qingke.timetable.BuildConfig

enum class Presentation(val label:String){
    IDLE("未追踪"), NORMAL("普通通知"), PROMOTED("系统已提升"), UNKNOWN("暂无法确认")
}

fun isVivoDevice(brand:String,manufacturer:String)=listOf(brand,manufacturer).any{
    it.trim().equals("vivo",true) || it.trim().equals("iqoo",true)
}

data class TrackingReport(
    val actual:Presentation,val requested:Boolean,val permitted:Boolean,val structure:Boolean?,val channelLevel:Int?
){
    fun advice(enabled:Boolean,api:Int=Build.VERSION.SDK_INT):String=when{
        !enabled || channelLevel==NotificationManager.IMPORTANCE_NONE -> "通知已关闭 · 请在系统通知设置中允许晴课和课程提醒。"
        actual==Presentation.IDLE -> "上课后点「追踪」，再回到桌面观察状态栏。"
        actual==Presentation.UNKNOWN -> "暂无法确认 · 请下拉查看通知，稍后点刷新。"
        actual==Presentation.PROMOTED -> "Android 已提升 · 请回桌面观察实际显示位置。"
        api<36 -> "普通通知 · 当前系统可下拉查看倒计时。"
        channelLevel==NotificationManager.IMPORTANCE_MIN -> "普通通知 · 请检查课程通知类别的重要程度。"
        !permitted -> "普通通知 · 实时通知未开放或已关闭，请检查系统设置。"
        structure==false -> "普通通知 · 系统未通过实时样式检查，请下拉查看。"
        !requested -> "普通通知 · 点「重新检测本堂」申请实时显示。"
        else -> "普通通知 · 系统暂未提升这条通知，下拉仍可查看倒计时。"
    }

    /** The OS promotion flag cannot identify an OriginOS display surface. */
    fun originPath(enabled:Boolean):String=when{
        !enabled || channelLevel==NotificationManager.IMPORTANCE_NONE -> "仅应用内和组件 · 课程通知已关闭"
        actual==Presentation.IDLE -> "尚未追踪 · 上课后可开始本堂实测"
        actual==Presentation.UNKNOWN -> "系统状态未知 · 请核对通知栏"
        actual==Presentation.PROMOTED -> "Android 已提升 · 原子岛需目测确认"
        !permitted -> "普通通知 · 实时通知权限未开放"
        structure==false -> "普通通知 · 未满足系统样式要求"
        else -> "普通通知 · 系统未提升"
    }

    fun lines(enabled:Boolean):List<String>{
        val level=when(channelLevel){
            null -> "首次使用时创建"
            NotificationManager.IMPORTANCE_NONE -> "已关闭"
            NotificationManager.IMPORTANCE_MIN -> "最低，仅普通通知"
            else -> "可用"
        }
        val access=when{
            Build.VERSION.SDK_INT<36 -> "当前 Android 版本仅使用普通通知"
            permitted -> "允许申请"
            else -> "未开放或已关闭"
        }
        val shape=when(structure){true->"符合";false->"不符合";null->"尚未确认"}
        return listOf(
            "晴课 ${BuildConfig.VERSION_NAME} · ${Build.BRAND} ${Build.MODEL}",
            "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT} · ${Build.DISPLAY.take(80)}",
            "通知及类别 · ${if(enabled)"可用" else "已关闭"}   课程渠道 · $level",
            "实时通知权限 · $access",
            "通知结构 · $shape   提升请求 · ${if(requested)"已请求" else "未请求"}",
            "实际状态 · ${actual.label}"
        )+if(isVivoDevice(Build.BRAND,Build.MANUFACTURER))
            listOf("OriginOS 原子岛 · 晴课未获专用场景授权。请以手机实际显示为准。",originPath(enabled)) else emptyList()
    }
}

/** Local observations are explicit user reports, never inferred from Android flags. */
enum class VisibleSurface(val title:String){
    ISLAND("原子岛"),CHIP("状态栏胶囊"),SHADE("仅通知栏"),NONE("没有看到")
}

/** What a person saw is independent of both Android ranking and OEM approval. */
fun TrackingReport.surfaceAdvice(surface:VisibleSurface,enabled:Boolean,vivo:Boolean):String=when{
    !enabled || channelLevel==NotificationManager.IMPORTANCE_NONE -> "请先允许晴课的课程通知。"
    surface==VisibleSurface.ISLAND && vivo -> "已记录你看到原子岛。请核对能否展开，以及整堂下课后是否消失。"
    surface==VisibleSurface.CHIP && vivo -> "已记录状态栏胶囊。可在系统设置搜索「原子岛」，查看原子通知支持的服务。"
    surface==VisibleSurface.CHIP -> "轻点胶囊可查看课堂进度，整堂结束后应自动消失。"
    actual==Presentation.PROMOTED && vivo -> "Android 已提升，本次未观察到原子岛。请核对系统支持的服务，反复申请权限无法开通厂商场景。"
    surface==VisibleSurface.NONE -> "请先下拉通知栏，再检查课程通知类别和锁屏可见性。"
    actual==Presentation.NORMAL -> "普通通知仍可显示倒计时。请检查实时通知设置。"
    else -> "请核对课堂通知与锁屏显示设置。"
}

fun TrackingReport.observation(enabled:Boolean):String=when{
    !enabled -> "通知已关闭"
    actual==Presentation.IDLE -> "未追踪"
    actual==Presentation.UNKNOWN -> "暂无法确认"
    else -> (if(requested)"已请求" else "未请求")+" · "+actual.label
}

fun TrackingReport.summary(enabled:Boolean,history:List<String>,observed:VisibleSurface?):String {
    val recent=(history+observation(enabled)).fold(emptyList<String>()){acc,value->
        if(acc.lastOrNull()==value)acc else acc+value
    }.takeLast(6)
    return (lines(enabled)+listOf("本次查看 · "+recent.joinToString(" → "),
        "用户目测 · "+(observed?.title?:"未记录"))).joinToString("\n")
}
