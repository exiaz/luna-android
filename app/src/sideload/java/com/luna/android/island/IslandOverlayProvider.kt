package com.luna.android.island

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.roundToInt

object IslandOverlayProvider {
    fun isAvailable(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun create(context: Context, callbacks: IslandCallbacks): IslandOverlay =
        SideloadIslandOverlay(context.applicationContext, callbacks)
}

private class SideloadIslandOverlay(
    private val context: Context,
    callbacks: IslandCallbacks,
) : IslandOverlay {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val state = mutableStateOf(IslandState())
    private var callbacks: IslandCallbacks? = callbacks
    private var attached: AttachedIsland? = null
    private var unavailable = false

    override fun update(state: IslandState) {
        mainHandler.post {
            val actions = callbacks ?: return@post
            if (state.mode == IslandMode.HIDDEN) {
                removeView()
            } else if (!unavailable) {
                if (!IslandOverlayProvider.isAvailable(context)) {
                    removeView()
                    return@post
                }
                this.state.value = state
                if (attached == null) addView(actions)
            }
        }
    }

    override fun hide() = update(IslandState())

    override fun release() {
        mainHandler.post {
            callbacks = null
            removeView()
        }
    }

    private fun addView(actions: IslandCallbacks) {
        val owner = IslandViewOwner()
        if (!tryWindowOperation {
            val windowContext = overlayContext(context)
            val manager = windowContext.getSystemService(WindowManager::class.java)
                ?: throw WindowManager.InvalidDisplayException()
            val animationsEnabled = ValueAnimator.areAnimatorsEnabled()
            val view = ComposeView(windowContext).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent { IslandOverlayContent(state.value, actions, animationsEnabled) }
            }
            manager.addView(view, overlayLayout(windowContext, manager))
            attached = AttachedIsland(manager, view, owner)
            owner.resume()
        }) {
            if (attached == null) owner.destroy() else removeView()
        }
    }

    private fun removeView() {
        state.value = IslandState()
        val window = attached ?: return
        attached = null
        try {
            tryWindowOperation { window.manager.removeViewImmediate(window.view) }
        } finally {
            window.owner.destroy()
        }
    }

    private inline fun tryWindowOperation(operation: () -> Unit): Boolean {
        try {
            operation()
            return true
        } catch (_: WindowManager.BadTokenException) {
        } catch (_: WindowManager.InvalidDisplayException) {
        } catch (_: IllegalStateException) {
        } catch (_: IllegalArgumentException) {
        } catch (_: SecurityException) {
        }
        unavailable = true
        return false
    }
}

private class AttachedIsland(
    val manager: WindowManager,
    val view: ComposeView,
    val owner: IslandViewOwner,
)

private class IslandViewOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry get() = savedStateController.savedStateRegistry

    init {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun resume() {
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

private fun overlayContext(context: Context): Context {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return context
    val display = context.getSystemService(DisplayManager::class.java)
        ?.getDisplay(Display.DEFAULT_DISPLAY) ?: throw WindowManager.InvalidDisplayException()
    return context.createDisplayContext(display)
        .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
}

private fun overlayLayout(context: Context, manager: WindowManager) =
    WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        y = overlayTop(context, manager)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
    }

@Suppress("DEPRECATION")
private fun overlayTop(context: Context, manager: WindowManager): Int {
    val resources = context.resources
    val density = resources.displayMetrics.density
    val topCutoutBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val (cutout, displayWidth) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = manager.currentWindowMetrics
            val displayCutout = metrics.windowInsets.displayCutout ?: context.display?.cutout
            displayCutout to metrics.bounds.width()
        } else {
            manager.defaultDisplay.cutout to resources.displayMetrics.widthPixels
        }
        cutout?.boundingRectTop
            ?.takeIf { displayWidth / 2 in it.left until it.right }
            ?.bottom
    } else {
        null
    }
    val gap = (4 * density).roundToInt()
    if (topCutoutBottom != null) return (topCutoutBottom - gap).coerceAtLeast(0)

    val statusBarHeight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        manager.currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
    } else {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        if (id == 0) 0 else resources.getDimensionPixelSize(id)
    }
    return if (statusBarHeight > 0) statusBarHeight + gap else (8 * density).roundToInt()
}
