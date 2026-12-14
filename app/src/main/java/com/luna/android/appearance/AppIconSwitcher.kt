package com.luna.android.appearance

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

enum class AppIcon(val aliasName: String, val label: String) {
    LILAC("icon.IconLilac", "Lilac"),
    MONO("icon.IconMono", "Mono"),
    GLOW("icon.IconGlow", "Glow")
}

object AppIconSwitcher {
    // Alias classes live in the namespace, not in the applicationId (the applicationId is com.luna.android.sideload).
    private const val NAMESPACE = "com.luna.android"

    fun aliasClassName(icon: AppIcon): String = "$NAMESPACE.${icon.aliasName}"

    @Synchronized
    fun current(context: Context): AppIcon = try {
        val packageManager = context.packageManager
        val states = AppIcon.values().associateWith { icon ->
            packageManager.getComponentEnabledSetting(component(context, icon))
        }
        states.entries.firstOrNull { it.value == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
            ?.key ?: AppIcon.LILAC
    } catch (_: IllegalArgumentException) {
        AppIcon.LILAC
    }

    @Synchronized
    fun apply(context: Context, icon: AppIcon): Boolean {
        val packageManager = context.packageManager
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                val settings = AppIcon.values().map { candidate ->
                    val state = if (candidate == icon) {
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    } else {
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    }
                    PackageManager.ComponentEnabledSetting(
                        component(context, candidate),
                        state,
                        PackageManager.DONT_KILL_APP,
                    )
                }
                packageManager.setComponentEnabledSettings(settings)
            } else {
                packageManager.setComponentEnabledSetting(
                    component(context, icon),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
                for (other in AppIcon.values()) {
                    if (other == icon) continue
                    packageManager.setComponentEnabledSetting(
                        component(context, other),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
            true
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * Android cannot paint a photo onto the launcher icon, so the photo lives in a pinned shortcut
     * (which targets MainActivity directly). Disabling every alias then hides the stock icon.
     * Undo with [apply].
     */
    @Synchronized
    fun hideAllLauncherIcons(context: Context): Boolean = try {
        for (icon in AppIcon.values()) {
            context.packageManager.setComponentEnabledSetting(
                component(context, icon),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        true
    } catch (_: IllegalArgumentException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun component(context: Context, icon: AppIcon): ComponentName =
        ComponentName(context.packageName, aliasClassName(icon))
}
