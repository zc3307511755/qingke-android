package app.qingke.timetable.data

import android.content.Context
import androidx.room.*
import app.qingke.timetable.core.*
import com.google.gson.GsonBuilder
import com.google.gson.Strictness
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

val json = GsonBuilder().setStrictness(Strictness.STRICT).disableHtmlEscaping().create()

@Entity(tableName="terms")
data class TermRecord(@PrimaryKey val id:String, val position:Int, val header:String)
@Entity(tableName="slots", primaryKeys=["termId","id"],
    foreignKeys=[ForeignKey(entity=TermRecord::class,parentColumns=["id"],childColumns=["termId"],onDelete=ForeignKey.CASCADE)])
data class SlotRecord(val termId:String,val id:String,val position:Int,val body:String)
@Entity(tableName="agenda")
data class AgendaRecord(@PrimaryKey val id:String,val position:Int,val body:String)
@Entity(tableName="settings")
data class SettingsRecord(@PrimaryKey val key:Int=1,val body:String)

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM terms ORDER BY position") suspend fun headers():List<TermRecord>
    @Query("SELECT * FROM slots ORDER BY termId, position") suspend fun slots():List<SlotRecord>
    @Query("SELECT * FROM agenda ORDER BY position") suspend fun agenda():List<AgendaRecord>
    @Query("SELECT body FROM settings WHERE `key`=1") suspend fun prefs():String?
    @Insert suspend fun putTerms(records:List<TermRecord>)
    @Insert suspend fun putSlots(records:List<SlotRecord>)
    @Insert suspend fun putAgenda(records:List<AgendaRecord>)
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun putPrefs(record:SettingsRecord)
    @Query("DELETE FROM terms") suspend fun clearTables()
    @Query("DELETE FROM agenda") suspend fun clearAgenda()
}

@Database(entities=[TermRecord::class,SlotRecord::class,AgendaRecord::class,SettingsRecord::class],version=1,exportSchema=true)
abstract class LocalDatabase:RoomDatabase() {
    abstract fun schedule():ScheduleDao
    suspend fun readBook():Book? = withTransaction {
        val dao=schedule()
        val raw=dao.prefs()
        val headers=dao.headers()
        if(raw==null && headers.isEmpty() && dao.agenda().isEmpty()) return@withTransaction null
        checkNotNull(raw) { "本地设置缺失，已保留原数据库" }
        val grouped=dao.slots().groupBy { it.termId }
        val terms=headers.map { record ->
            val term=json.fromJson(record.header,Term::class.java)
            check(term.id==record.id)
            term.copy(courses=grouped[record.id].orEmpty().map {
                json.fromJson(it.body,Course::class.java).also { c -> check(c.id==it.id) }
            })
        }
        Book(terms,dao.agenda().map { json.fromJson(it.body,Agenda::class.java) },json.fromJson(raw,Preferences::class.java)).checked()
    }

    // Replacement runs in a single transaction. No rows survive a failed import.
    suspend fun writeBook(next:Book) {
        next.checked()
        val terms=next.terms.mapIndexed { i,t -> TermRecord(t.id,i,json.toJson(t.copy(courses=emptyList()))) }
        val slots=next.terms.flatMap { t -> t.courses.mapIndexed { i,c -> SlotRecord(t.id,c.id,i,json.toJson(c)) } }
        val events=next.agenda.mapIndexed { i,a -> AgendaRecord(a.id,i,json.toJson(a)) }
        val prefs=SettingsRecord(body=json.toJson(next.prefs))
        withTransaction {
            val dao=schedule()
            dao.clearTables()
            dao.clearAgenda()
            dao.putTerms(terms)
            dao.putSlots(slots)
            dao.putAgenda(events)
            dao.putPrefs(prefs)
        }
    }
}

/** One owner for UI, widgets and broadcast receivers in the application process. */
class Store private constructor(context:Context) {
    private val db=Room.databaseBuilder(context.applicationContext,LocalDatabase::class.java,"qingke.sqlite").build()
    private val lock=Mutex()
    private val value=MutableStateFlow<Book?>(null)
    val state=value.asStateFlow()

    private val newBook=java.util.concurrent.atomic.AtomicBoolean(false)
    fun takeFirstRun()=newBook.getAndSet(false)
    private suspend fun loadLocked():Book {
        value.value?.let { return it }
        val book=db.readBook() ?: Book().also { db.writeBook(it);newBook.set(true) }
        value.value=book
        return book
    }

    suspend fun load()=withContext(Dispatchers.IO) { lock.withLock { loadLocked() } }
    suspend fun update(transform:(Book)->Book):Book = withContext(Dispatchers.IO) {
        lock.withLock {
            val current=loadLocked()
            val next=transform(current)
            if(next!=current) {
                db.writeBook(next)
                value.value=next
            }
            next
        }
    }

    companion object {
        @Volatile private var instance:Store?=null
        fun get(context:Context):Store=instance ?: synchronized(this) {
            instance ?: Store(context).also { instance=it }
        }
    }
}
