package app.gamenative.utils

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.winlator.container.Container
import com.winlator.container.ContainerData
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// One container, several displays: a 4:3 handheld, the same handheld on a 16:9 TV (forced display
// size) or showing the game on an external 16:9 screen. "auto" picks the size per launch.
@RunWith(RobolectricTestRunner::class)
class AutoScreenSizeTest {

    @Test
    fun `a 4 by 3 panel gets the 4 by 3 preset in either orientation`() {
        assertEquals(Container.DEFAULT_SCREEN_SIZE_4_3, ScreenSizeResolver.presetForDisplay(960, 1280))
        assertEquals(Container.DEFAULT_SCREEN_SIZE_4_3, ScreenSizeResolver.presetForDisplay(1280, 960))
    }

    @Test
    fun `a 16 by 9 display gets the 16 by 9 preset`() {
        assertEquals(ScreenSizeResolver.AUTO_SIZE_16_9, ScreenSizeResolver.presetForDisplay(1080, 1920))
        assertEquals(ScreenSizeResolver.AUTO_SIZE_16_9, ScreenSizeResolver.presetForDisplay(3840, 2160))
    }

    @Test
    fun `a 16 by 10 display gets the 16 by 10 preset`() {
        assertEquals(Container.DEFAULT_SCREEN_SIZE_16_10, ScreenSizeResolver.presetForDisplay(2560, 1600))
    }

    @Test
    fun `an unreadable display falls back to 16 by 9`() {
        assertEquals(Container.DEFAULT_SCREEN_SIZE_16_9, ScreenSizeResolver.presetForDisplay(0, 0))
    }

    @Test
    fun `auto on the screen it was last used on keeps the same size`() {
        // Nova alone, launched twice: 4:3 both times, nothing changes.
        assertEquals(Container.DEFAULT_SCREEN_SIZE_4_3, ScreenSizeResolver.sizeForLaunch("auto", 960, 1280))
        assertEquals(Container.DEFAULT_SCREEN_SIZE_4_3, ScreenSizeResolver.sizeForLaunch("auto", 960, 1280))
    }

    @Test
    fun `auto changes size only when the screen setup changes`() {
        assertEquals(Container.DEFAULT_SCREEN_SIZE_4_3, ScreenSizeResolver.sizeForLaunch("auto", 960, 1280))
        assertEquals(ScreenSizeResolver.AUTO_SIZE_16_9, ScreenSizeResolver.sizeForLaunch("auto", 1080, 1920))
    }

    @Test
    fun `a fixed size is never changed, whatever the display`() {
        assertEquals("1280x960", ScreenSizeResolver.sizeForLaunch("1280x960", 1080, 1920))
        assertEquals("800x600", ScreenSizeResolver.sizeForLaunch("800x600", 960, 1280))
    }

    @Test
    fun `the resolved size is used for the session but auto is what gets saved`() {
        val container = Container("STEAM_1")
        container.screenSize = Container.SCREEN_SIZE_AUTO
        assertTrue(container.isAutoScreenSize)

        container.setResolvedScreenSize(Container.DEFAULT_SCREEN_SIZE_16_9)
        assertEquals(Container.DEFAULT_SCREEN_SIZE_16_9, container.screenSize)
        assertEquals(Container.SCREEN_SIZE_AUTO, container.storedScreenSize)
        installFakePrefManager(FakeDataStore()).use {
            assertEquals(Container.SCREEN_SIZE_AUTO, ContainerUtils.toContainerData(container).screenSize)
        }
    }

    @Test
    fun `setting a fixed size drops a resolved one`() {
        val container = Container("STEAM_1")
        container.screenSize = Container.SCREEN_SIZE_AUTO
        container.setResolvedScreenSize(Container.DEFAULT_SCREEN_SIZE_16_9)
        container.screenSize = "800x600"
        assertFalse(container.isAutoScreenSize)
        assertEquals("800x600", container.screenSize)
    }

    @Test
    fun `an intent screen size overrides the container's`() {
        val base = ContainerData(screenSize = Container.DEFAULT_SCREEN_SIZE_4_3)
        val merged = IntentLaunchManager.mergeConfigurations(base, intentConfig(JSONObject().put("screenSize", "1280x720")))
        assertEquals("1280x720", merged.screenSize)
    }

    @Test
    fun `an intent without a screen size keeps the container's, even one that isn't the device default`() {
        val base = ContainerData(screenSize = "1920x1080")
        val merged = IntentLaunchManager.mergeConfigurations(base, intentConfig(JSONObject().put("showFPS", true)))
        assertEquals("1920x1080", merged.screenSize)
    }

    @Test
    fun `an intent override keeps the fields its schema doesn't cover`() {
        val base = ContainerData(
            screenSize = Container.DEFAULT_SCREEN_SIZE_4_3,
            wineVersion = "proton-10.0-arm64ec-2",
            containerVariant = Container.BIONIC,
        )
        val merged = IntentLaunchManager.mergeConfigurations(base, intentConfig(JSONObject().put("screenSize", "1280x720")))
        assertEquals("proton-10.0-arm64ec-2", merged.wineVersion)
        assertEquals(Container.BIONIC, merged.containerVariant)
    }

    private fun intentConfig(config: JSONObject): ContainerData {
        // Fields whose parse defaults read PrefManager / the device; given here so the parser needs neither.
        if (!config.has("cpuList")) config.put("cpuList", "0,1,2,3")
        if (!config.has("cpuListWoW64")) config.put("cpuListWoW64", "0,1,2,3")
        if (!config.has("suspendPolicy")) config.put("suspendPolicy", "manual")
        val intent = Intent("app.gamenative.LAUNCH_GAME")
            .putExtra("app_id", 400)
            .putExtra("container_config", config.toString())
        return IntentLaunchManager.parseLaunchIntent(intent, ApplicationProvider.getApplicationContext())!!.containerConfig!!
    }
}
