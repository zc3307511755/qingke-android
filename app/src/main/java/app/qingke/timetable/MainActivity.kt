package app.qingke.timetable

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.qingke.timetable.ui.*

class MainActivity:ComponentActivity() {
    private companion object {
        var firstActivity=true
    }
    private var showArrival by androidx.compose.runtime.mutableStateOf(false)
    override fun onPause(){
        showArrival=false
        super.onPause()
    }
    override fun onResume(){
        super.onResume()
        app.qingke.timetable.system.TrialStore.returnToApp(this)
        board.updates.resume()
        board.dayChanged(java.time.LocalDate.now())
        app.qingke.timetable.system.ReminderReceiver.reload(this)
    }
    override fun onNewIntent(intent:android.content.Intent){
        super.onNewIntent(intent)
        showArrival=false
        route(intent)
    }
    private fun route(i:android.content.Intent) {
        if(i.action==app.qingke.timetable.update.OPEN_UPDATE){
            board.pending=3
            if(board.loaded)board.route()
            return
        }
        if(!i.hasExtra("tab"))return
        board.pendingLesson=i.getStringExtra("lesson").orEmpty()
        board.pendingTerm=i.getStringExtra("term").orEmpty()
        // Launchers can keep a 1.9 Today widget's PendingIntent until the first redraw.
        val legacyToday=i.getIntExtra("tab",1)==0 && board.pendingTerm.isNotEmpty() && board.pendingLesson.isEmpty()
        board.pendingFocus=i.getBooleanExtra("focusNow",legacyToday)
        board.pending=i.getIntExtra("tab",1).coerceIn(0,2)
        if(board.loaded)board.route()
    }
    private val board:Board by viewModels()
    override fun onCreate(savedInstanceState:Bundle?) {
        setTheme(R.style.AppTheme)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if(savedInstanceState==null) route(intent)
        showArrival=firstActivity && savedInstanceState==null && intent.action==android.content.Intent.ACTION_MAIN
        firstActivity=false
        setContent { App(board,showArrival) }
    }
}
