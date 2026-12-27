package app.qingke.timetable.core

import java.time.LocalDateTime

/** Only the interactive single-lesson save supplies this snapshot. Restores, undo,
 * term switches and alarm redelivery must never synthesize a missed reminder. */
data class SingleMove(val before:Term,val after:Term) {
    fun catchUp(book:Book,now:LocalDateTime):Alert? {
        val p=book.prefs
        if(!p.remind || p.countdown || p.advance<=0 || book.active()!=after ||
            before.id!=after.id || after.shifts.size!=before.shifts.size+1 ||
            after.shifts.dropLast(1)!=before.shifts)return null
        val edit=after.shifts.last()
        if(edit.kind!=ShiftKind.SINGLE)return null
        val key="${edit.slot}@${edit.originalWeek}"
        val old=before.lessons().firstOrNull{it.key==key}?:return null
        val lead=p.advance.toLong()
        if(!old.start(before).minusMinutes(lead).isAfter(now))return null
        val lesson=after.lessons().firstOrNull{it.key==key}?:return null
        val start=lesson.start(after)
        if(start<=now || start.minusMinutes(lead)>now)return null
        // Keep mute dates, room privacy and identifiers identical to scheduled alerts.
        return book.copy(agenda=emptyList()).alerts(start.minusMinutes(lead))
            .firstOrNull{!it.finish && it.lesson?.key==key}
    }
}
