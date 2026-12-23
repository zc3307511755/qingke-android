package app.qingke.timetable

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.qingke.timetable.update.verifyInstaller
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val ctx=runner.targetContext

    @Test fun rejectSameBuildAndExposeOnlyContentUri(){
        val installed=File(ctx.applicationInfo.sourceDir)
        val target=File(ctx.cacheDir,"updates/probe.apk")
        target.parentFile!!.mkdirs()
        try {
            installed.copyTo(target,overwrite=true)
            val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".files",target)
            assertEquals("content",uri.scheme)
            assertEquals("application/vnd.android.package-archive",ctx.contentResolver.getType(uri))
            assertThrows(IllegalArgumentException::class.java){verifyInstaller(ctx,target,BuildConfig.VERSION_NAME)}
        }finally{target.delete()}
    }

    @Test fun updateTogglePersists(){
        check(BuildConfig.DEBUG)
        val device=UiDevice.getInstance(runner)
        val prefs=ctx.getSharedPreferences("updates",Context.MODE_PRIVATE)
        val old=prefs.getBoolean("auto",true)
        fun click(label:String){
            checkNotNull(device.wait(Until.findObject(By.text(label)),6000)){"未找到 $label"}.click()
            device.waitForIdle(450)
        }
        try{
            ActivityScenario.launch(MainActivity::class.java).use{
                click("我的")
                click("检查更新")
                click("自动检查更新")
                assertEquals(!old,prefs.getBoolean("auto",old))
                click("自动检查更新")
                assertEquals(old,prefs.getBoolean("auto",!old))
            }
        }finally{prefs.edit().putBoolean("auto",old).apply()}
    }
}
