package app.qingke.timetable.system

import android.app.NotificationManager
import android.os.Build
import app.qingke.timetable.BuildConfig

enum class Presentation(val label:String){
    IDLE("未追踪"), NORMAL("普通通知"), PROMOTED("系统已提升"), UNKNOWN("暂无法确认")
}

fun isVivoDevice(brand:String,manufacturer:String)=listOf(brand,manufacturer).any{
    it.equals("vivo",true) || it.equals("iqoo",true)
}

data class TrackingReport(
    val actual:Presentation,val requested:Boolean,val permitted:Boolean,val structure:Boolean?,val channelLevel:Int?
){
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
            listOf("OriginOS 原子岛 · 晴课未获专用场景授权。请以手机实际显示为准。") else emptyList()
    }
}
