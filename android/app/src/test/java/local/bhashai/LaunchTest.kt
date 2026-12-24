package local.bhashai

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class LaunchTest {
    @Test fun onboardingAndNavigation(){
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity=controller.get()
            val model=ViewModelProvider(activity)[Model::class.java]
            val looper=shadowOf(Looper.getMainLooper())
            repeat(59){looper.idleFor(Duration.ofMillis(100));Thread.sleep(20)}
            assertEquals("auth", model.stage.value)
            assertEquals(0,activity.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE)
            assertEquals(39,model.languages.size)
            model.setLanguage("hi")
            assertEquals("अनुवाद",model.tr("Translate"))
            for(stage in listOf("auth","main")){
                model.stage.value=stage
                looper.idleFor(Duration.ofMillis(700))
                assertNotNull(activity.window.decorView)
            }
            for(page in listOf("history","plan","colleges","packs","main")){
                model.page=page
                looper.idleFor(Duration.ofMillis(500))
            }
        } finally {controller.pause().stop().destroy()}
    }
}
