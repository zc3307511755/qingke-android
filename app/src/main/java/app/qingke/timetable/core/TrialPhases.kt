package app.qingke.timetable.core

import java.time.ZoneId

enum class PhaseType(val title:String) {
    START("上课"), RECESS("课间"), RESUME("复课"), END("下课")
}
data class TrialPhase(val type:PhaseType,val at:Long) {
    val key get()="${type.name}@$at"
}

/** Same boundaries as the lesson clock, with no identity, room or course metadata. */
fun Lesson.phases(t:Term,zone:ZoneId=ZoneId.systemDefault()):List<TrialPhase> {
    val window=window(t,zone)
    fun at(minute:Int)=date.atStartOfDay().plusMinutes(minute.toLong()).atZone(zone).toInstant().toEpochMilli()
    return buildList {
        add(TrialPhase(PhaseType.START,window.start))
        if(course.customStart<0 && course.customEnd<0 && course.first>=1 && course.last<=t.periods.size){
            for(n in course.first until course.last){
                val end=t.periods[n-1].end
                val resume=t.periods[n].start
                if(end<resume){
                    add(TrialPhase(PhaseType.RECESS,at(end)))
                    add(TrialPhase(PhaseType.RESUME,at(resume)))
                }
            }
        }
        add(TrialPhase(PhaseType.END,window.end))
    }
}

enum class TrialEnd(val title:String) {
    FINISHED("正常下课"), STOPPED("手动停止"), DISMISSED("用户划走"),
    CANCELLED("停课或删除"), MOVED("上课时段已变更"), SWITCHED("切换追踪"),
    TABLE("切换课表"), MUTED("当日免打扰"), BLOCKED("通知已关闭"),
    REBOOT("设备重启"), UNKNOWN("原因未知")
}
