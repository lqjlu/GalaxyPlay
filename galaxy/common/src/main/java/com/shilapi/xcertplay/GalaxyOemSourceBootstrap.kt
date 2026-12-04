package com.shilapi.xcertplay

import android.content.Context
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** 小窗来源目录与播放器会话分离：应用进程启动即声明来源，不依赖手机连接或播放状态。 */
internal object GalaxyOemSourceBootstrap {
    private val started = AtomicBoolean()
    private val confirmed = AtomicBoolean()

    /** 广播接收器用它持有待处理结果，避免 SDK 就绪前进程被回收。 */
    private const val READY_TIMEOUT_MILLIS = 5_000L

    fun start(context: Context, onFinished: () -> Unit = {}) {
        val app = context.applicationContext
        if (!started.compareAndSet(false, true)) {
            onFinished()
            return
        }
        Thread({
            try {
                runCatching { ensure(app) }.onFailure {
                    L7DebugLog.record("MediaCenter: sourceBootstrap failureType=${it.javaClass.simpleName}")
                }
            } finally {
                runCatching { onFinished() }
            }
        }, "galaxy-source-bootstrap").apply { isDaemon = true }.start()
    }

    /** 返回是否已确认写入成功；未在超时内就绪时保持静默，等下次进程启动再补。 */
    internal fun ensure(
        context: Context,
        sdkLoader: (() -> L7VendorSdk.Loaded)? = null,
        serviceEvidence: () -> Int? = { L7VendorServiceProbe.inspect(context.applicationContext)["mediaProviderEasSupport"]?.toIntOrNull() },
        log: (String) -> Unit = L7DebugLog::record,
    ): Boolean {
        val app = context.applicationContext
        val sdk = sdkLoader?.invoke() ?: GalaxyMediaSdk.load(app)
        val apiClass = Class.forName(L7ReflectiveMediaCenter.API, true, sdk.loader)
        val infoClass = Class.forName(L7ReflectiveMediaCenter.INFO, false, sdk.loader)
        val source = L7MediaSourcePolicy.resolve(serviceEvidence(), infoClass)
        val api = apiClass.getMethod("get", Context::class.java).invoke(null, app)
            ?: throw IllegalStateException("SDK_API_EMPTY")
        val ready = CountDownLatch(1)
        val callbackClass = Class.forName("com.ecarx.eas.sdk.ECarXApiClient\$Callback", false, sdk.loader)
        val callback = Proxy.newProxyInstance(sdk.loader, arrayOf(callbackClass)) { proxy, method, args ->
            when (method.name) {
                "onAPIReady" -> {
                    if (args?.firstOrNull() == true && confirmed.compareAndSet(false, true)) {
                        val result = GalaxyOemSourceRegistration.ensure(app, api, apiClass, source) { true }
                        log("MediaCenter: sourceBootstrap=$result source=$source")
                    }
                    ready.countDown()
                    null
                }
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "GalaxySourceBootstrapCallback"
                else -> null
            }
        }
        apiClass.getMethod("init", Context::class.java, callbackClass).invoke(api, app, callback)
        if (!ready.await(READY_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
            log("MediaCenter: sourceBootstrap=NOT_READY")
        }
        return confirmed.get()
    }
}
