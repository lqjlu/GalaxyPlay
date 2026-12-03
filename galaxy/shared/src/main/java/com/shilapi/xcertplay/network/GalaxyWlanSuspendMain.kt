package com.shilapi.xcertplay.network

import android.os.IBinder
import android.os.Process
import java.lang.reflect.InvocationTargetException
import kotlin.system.exitProcess

/**
 * Shell-UID helper：停用/恢复车机 STA 已保存网络的自动连接。
 *
 * Android 10 起 `WifiManager.disableNetwork`/`enableNetwork` 对普通应用直接返回 false——它们
 * 需要 NETWORK_SETTINGS 签名权限，而该权限只在 manifest 声明、无法被普通签名获得。本 helper
 * 经已授权的本地 adb 以 shell 用户运行，反射调用 IWifiManager 的同名方法，shell 持有该权限。
 *
 * 只切换单条已保存网络的选择状态，不关闭 Wi-Fi 射频，P2P 组不受影响。
 */
object GalaxyWlanSuspendMain {
    const val HEADER = "GALAXY_WLAN_SUSPEND_V1"
    internal const val DISABLE = "disable"
    internal const val ENABLE = "enable"
    private const val SHELL_PACKAGE = "com.android.shell"
    private const val DEADLINE_MS = 8_000L
    private const val SHELL_UID = 2000
    private const val ROOT_UID = 0

    @JvmStatic fun main(args: Array<String>) {
        // 卡住的 Binder 调用不能留下特权进程。
        Thread({ Thread.sleep(DEADLINE_MS); exitProcess(2) }, "galaxy-wlan-suspend-deadline")
            .apply { isDaemon = true; start() }
        val result = try { execute(args) } catch (_: Throwable) { "FAILED" }
        println("$HEADER|$result")
        exitProcess(0)
    }

    private fun execute(args: Array<String>): String {
        val uid = Process.myUid()
        require(uid == ROOT_UID || uid == SHELL_UID)
        require(args.size == 2)
        val wifi = connect() ?: return "UNSUPPORTED"
        // 普通应用读到的 WifiInfo 在 Android 10+ 被脱敏（networkId=-1/0），调用方传来的值不可信；
        // netId 非正数时由 shell 身份自行解析当前网络。
        val requested = args[1].toIntOrNull() ?: -1
        val netId = if (args[0] == DISABLE && requested < 0) currentNetId(wifi) else requested
        if (netId < 0 && !args[0].startsWith("legacy-")) return "FAILED"
        // 固定签名反射：Android 11 起两个方法都带 packageName，早期版本没有。
        val disable = find(wifi, "disableNetwork", Int::class.javaPrimitiveType, String::class.java)
        val enable = find(wifi, "enableNetwork", Int::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType, String::class.java)
        return try {
            val ok = when (args[0]) {
                DISABLE -> disable?.let { call(it, wifi, netId, SHELL_PACKAGE) } ?: return "UNSUPPORTED"
                ENABLE -> enable?.let { call(it, wifi, netId, false, SHELL_PACKAGE) } ?: return "UNSUPPORTED"
                // 诊断用：只切 WifiConnectivityManager，不碰网络配置。
                "legacy-pause", "legacy-restore" -> {
                    val setter = find(wifi, "enableWifiConnectivityManager", Boolean::class.javaPrimitiveType)
                        ?: return "UNSUPPORTED"
                    call(setter, wifi, args[0] == "legacy-restore")
                    return "DONE|netId=0"
                }
                else -> return "FAILED"
            }
            if (ok) "DONE|netId=$netId" else "FAILED|netId=$netId"
        } catch (_: SecurityException) {
            "DENIED"
        }
    }

    /**
     * 当前已连接网络的 netId。
     *
     * WifiInfo 在 Android 10+ 对任何非系统身份都可能脱敏（实测 shell 下 networkId 仍不可用），
     * 因此改为读取已配置网络里 isCurrentNetwork=true 的那条。必须用 WifiConfiguration.netId，
     * 不能用 Network.netId——后者是网络栈 agent id（实测 101），disableNetwork 会失败。
     */
    private fun currentNetId(wifi: Any): Int {
        val list = runCatching {
            wifi.javaClass.getMethod("getConfiguredNetworks", String::class.java)
                .invoke(wifi, SHELL_PACKAGE) as? List<*>
        }.getOrNull().orEmpty()
        for (config in list) {
            if (config == null) continue
            val current = runCatching {
                config.javaClass.getField("isCurrentNetwork").getBoolean(config)
            }.getOrDefault(false)
            if (!current) continue
            val id = runCatching { config.javaClass.getField("networkId").getInt(config) }.getOrNull()
            if (id != null && id >= 0) return id
        }
        return fromDumpsys()
    }

    /** 最后兜底：shell 身份直接读 dumpsys，取当前已连接网络的配置 id。 */
    private fun fromDumpsys(): Int {
        val text = runCatching {
            val process = Runtime.getRuntime().exec(
                arrayOf("sh", "-c", "dumpsys wifi 2>/dev/null | grep -m1 'Current connected network'"))
            process.inputStream.bufferedReader().readText().also { process.waitFor() }
        }.getOrNull() ?: return -1
        return Regex("Current connected network:\\s*(\\d+)").find(text)
            ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1
    }

    private fun call(method: java.lang.reflect.Method, wifi: Any, vararg args: Any): Boolean {
        method.isAccessible = true
        return try {
            method.invoke(wifi, *args) as? Boolean ?: false
        } catch (failure: InvocationTargetException) {
            throw failure.targetException
        }
    }

    private fun find(wifi: Any, name: String, vararg types: Class<*>?): java.lang.reflect.Method? =
        wifi.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.contentEquals(types) }

    private fun connect(): Any? {
        val service = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "wifi") as? IBinder ?: return null
        return Class.forName("android.net.wifi.IWifiManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, service)
    }
}
