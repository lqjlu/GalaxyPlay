package com.shilapi.xcertplay

/** 详细功能按一级入口分组，旧入口仍可跳转到对应分类。 */
internal object L7Routes {
    val settings = setOf("settings", "settings-vehicle", "settings-auth", "settings-connection", "settings-display",
        "settings-audio", "settings-general", "settings-permissions", "settings-other",
        "settings-about", "settings-debug", "settings-debug-environment", "settings-debug-carplay", "settings-debug-full", "settings-debug-results", "settings-debug-history", "settings-logs", "settings-debug-scenario", "settings-debug-steering", "settings-debug-voice", "settings-debug-codec", "settings-debug-media", "settings-debug-navigation",
        "settings-connection-wireless", "settings-connection-usb", "settings-debug-performance")
    private val aliases = mapOf("connection" to "settings-connection", "diagnostics" to "settings-debug",
        "settings-diagnostics" to "settings-debug", "settings-debug-logs" to "settings-logs", "about" to "settings-about",
        "preferences" to "settings-vehicle", "app-settings" to "settings-general", "other" to "settings-other")
    private val roots = setOf("home", "wireless-recovery")
    fun normalize(page: String): String = aliases[page] ?: if (page in settings || page in roots) page else "home"
    fun navigation(page: String) = normalize(page).let { if (it in settings) "settings" else it }
    fun isDebug(page: String) = normalize(page).startsWith("settings-debug")
    /** 一级入口本身不再提供「返回设置」，二级页才显示返回。 */
    fun topLevel(page: String) = normalize(page) in setOf("settings", "settings-vehicle", "settings-connection",
        "settings-general", "settings-other")
    /** 页面所属的一级入口，用于左栏选中态。 */
    fun navigationItem(page: String): String = normalize(page).let {
        when {
            it == "settings-vehicle" -> "preferences"
            it == "settings-connection" || it == "settings-connection-wireless" || it == "settings-connection-usb" ||
                it == "settings-auth" -> "connection"
            it == "settings-general" || it == "settings-display" || it == "settings-audio" -> "app-settings"
            it in settings -> "other"
            else -> "home"
        }
    }
    fun back(page: String) = normalize(page).let {
        when {
            it.startsWith("settings-connection-") -> "settings-connection"
            it == "settings-auth" -> "settings-connection"
            it == "settings-debug" -> "settings-other"
            it == "settings-debug-carplay" -> "settings-debug-environment"
            isDebug(it) -> "settings-debug"
            it == "settings-permissions" || it == "settings-logs" || it == "settings-about" -> "settings-other"
            it == "settings-display" || it == "settings-audio" -> "settings-general"
            else -> "home"
        }
    }
    fun destination(current: String, selected: String, previousSettings: String): String =
        if (selected != "settings") normalize(selected)
        else if (normalize(current) in settings) "settings"
        else normalize(previousSettings).takeIf { it in settings } ?: "settings"
}
