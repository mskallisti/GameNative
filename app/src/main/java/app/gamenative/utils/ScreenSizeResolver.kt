package app.gamenative.utils

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import com.winlator.container.Container
import timber.log.Timber

/**
 * Resolves a container's "auto" screen size at launch from the display the game will be shown on,
 * so one container runs 4:3 on a 4:3 handheld and 16:9 when the same device is on a TV (forced
 * display size) or shows the game on an external display.
 */
object ScreenSizeResolver {

    /** 16:9 for "auto": 1080p, so a TV or external display gets a sharp desktop; games can still pick a lower resolution in their own settings. */
    const val AUTO_SIZE_16_9 = "1920x1080"

    /** Picks the preset whose aspect ratio is closest to a [width] x [height] display. */
    @JvmStatic
    fun presetForDisplay(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return Container.DEFAULT_SCREEN_SIZE_16_9
        val aspectRatio = maxOf(width, height).toFloat() / minOf(width, height).toFloat()
        return when {
            aspectRatio < 1.5f -> Container.DEFAULT_SCREEN_SIZE_4_3
            aspectRatio < 1.7f -> Container.DEFAULT_SCREEN_SIZE_16_10
            else -> AUTO_SIZE_16_9
        }
    }

    /**
     * The size a launch runs at. A fixed stored size is never changed. "auto" takes the preset that
     * matches the display's shape, so it only differs from the last session's size when the screen
     * setup changed (Nova alone vs TV vs external display).
     */
    @JvmStatic
    fun sizeForLaunch(storedSize: String, displayWidth: Int, displayHeight: Int): String =
        if (storedSize.equals(Container.SCREEN_SIZE_AUTO, ignoreCase = true)) {
            presetForDisplay(displayWidth, displayHeight)
        } else {
            storedSize
        }

    /** Sets the session's screen size on [container] when it is stored as "auto"; no-op otherwise. */
    @JvmStatic
    fun resolveForLaunch(context: Context, container: Container) {
        if (!container.isAutoScreenSize) return
        val size = targetDisplaySize(context, container)
        val preset = if (size != null) sizeForLaunch(container.storedScreenSize, size.x, size.y) else PluviaAppDefaults.screenSize()
        container.setResolvedScreenSize(preset)
        Timber.i("Screen size auto -> %s (display %s)", preset, size?.let { "${it.x}x${it.y}" } ?: "unknown")
    }

    /**
     * The size of the display the game is drawn on, as Android reports it to apps: the window's own
     * display (which carries any forced size, e.g. a TV output mode), or the external display when
     * the container shows the game there.
     */
    private fun targetDisplaySize(context: Context, container: Container): Point? = runCatching {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val activity = context.findActivity()
        val own: Display? = when {
            activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> activity.display
            activity != null -> @Suppress("DEPRECATION") activity.windowManager.defaultDisplay
            else -> displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        }
        val target = if (container.isExternalDisplaySwap) {
            displayManager?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
                ?.firstOrNull { it.displayId != own?.displayId && it.name != "HiddenDisplay" } ?: own
        } else {
            own
        }
        target?.let { d -> Point().also { @Suppress("DEPRECATION") d.getRealSize(it) } }
    }.onFailure { Timber.w(it, "Could not read the launch display size") }.getOrNull()

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

/** Indirection so [ScreenSizeResolver] stays testable without the Application instance. */
internal object PluviaAppDefaults {
    fun screenSize(): String = runCatching { app.gamenative.PluviaApp.getDefaultScreenSize() }
        .getOrDefault(Container.DEFAULT_SCREEN_SIZE_16_9)
}
