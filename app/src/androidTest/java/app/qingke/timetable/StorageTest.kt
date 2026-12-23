package app.qingke.timetable

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import app.qingke.timetable.core.*
import app.qingke.timetable.data.LocalDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StorageTest {
    @Test fun realReopenRollbackAndDelete()=runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val file="storage-test-${newId()}.db"
        fun open()=Room.databaseBuilder(ctx,LocalDatabase::class.java,file).build()
        val term=Term(startDate="2026-09-07")
        val c=Course(name="高数",room="A101",weeks=listOf(1,3))
        val book=Book(listOf(term.copy(courses=listOf(c)),Term(name="另一学期").example()),listOf(Agenda(title="社团面试")))
        val changed=book.withTerm(book.active().copy(courses=listOf(c.copy(room="B505"))))
        try {
            val initial=open()
            try {
                val db=initial
                assertNull(db.readBook())
                db.writeBook(book)
                assertEquals(book,db.readBook())
                db.writeBook(changed)
                assertEquals(changed,db.readBook())
            } finally { initial.close() }
            val db=open()
            try {
                assertEquals(changed,db.readBook())
                val aborted=runCatching { db.withTransaction { db.writeBook(book); error("测试中断") } }
                assertTrue(aborted.isFailure)
                assertEquals(changed,db.readBook())
                val deleted=changed.withTerm(changed.active().dropCourses(setOf(c.id)))
                db.writeBook(deleted)
                assertEquals(deleted,db.readBook())
                assertEquals(12,db.readBook()!!.terms.last().courses.size)
            } finally { db.close() }
        } finally { ctx.deleteDatabase(file) }
        Unit
    }
}
