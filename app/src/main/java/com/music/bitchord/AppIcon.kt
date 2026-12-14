package com.music.bitchord

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** One choice per finish. Keep old launcher components valid across upgrades. */
enum class AppIcon(
    val alias: String,
    val iconRes: Int,
    val labelRes: Int,
    vararg legacy: String,
) {
    Default("LauncherDefault", R.mipmap.ic_launcher, R.string.app_icon_default),
    Monochrome("LauncherMonochrome", R.mipmap.ic_monochrome, R.string.app_icon_monochrome),
    LiquidGlass("LauncherGlassLight", R.mipmap.ic_liquid_glass, R.string.app_icon_liquid_glass,
        "LauncherSamsungGlass", "LauncherPixelGlass",
    ),
    LiquidGlassDark("LauncherGlassDark", R.mipmap.ic_liquid_glass_dark, R.string.app_icon_liquid_glass_dark,
        "LauncherSamsungGlassDark", "LauncherPixelGlassDark",
    ),
    LiquidGlassClear("LauncherGlassClear", R.mipmap.ic_liquid_glass_clear, R.string.app_icon_liquid_glass_clear,
        "LauncherSamsungGlassClear", "LauncherPixelGlassClear",
    ),
    LiquidGlassClearDark("LauncherGlassClearDark", R.mipmap.ic_liquid_glass_clear_dark, R.string.app_icon_liquid_glass_clear_dark,
        "LauncherSamsungGlassClearDark", "LauncherPixelGlassClearDark",
    ),
    NeonSilver("LauncherNeonSilver", R.mipmap.ic_neon_silver, R.string.app_icon_neon_silver,
        "LauncherSamsungNeonSilver", "LauncherPixelNeonSilver",
    ),
    NeonCyan("LauncherNeonCyan", R.mipmap.ic_neon_cyan, R.string.app_icon_neon_cyan,
        "LauncherSamsungNeonCyan", "LauncherPixelNeonCyan",
    ),
    NeonViolet("LauncherNeonViolet", R.mipmap.ic_neon_violet, R.string.app_icon_neon_violet,
        "LauncherSamsungNeonViolet", "LauncherPixelNeonViolet",
    );

    private val aliases = listOf(alias, *legacy)

    companion object {
        private fun Context.launcher(name: String) = ComponentName(packageName, "com.music.bitchord.$name")

        fun current(context: Context): AppIcon {
            val pm = context.packageManager
            return entries.firstOrNull { icon ->
                icon.aliases.any { name ->
                    pm.getComponentEnabledSetting(context.launcher(name)) ==
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                }
            } ?: Default
        }

        fun apply(context: Context, icon: AppIcon) {
            val pm = context.packageManager
            // Enable the new entry first, then retire any active legacy entry.
            pm.setComponentEnabledSetting(
                context.launcher(icon.alias),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            entries.flatMap { it.aliases }.filter { it != icon.alias }.forEach { name ->
                pm.setComponentEnabledSetting(
                    context.launcher(name),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
