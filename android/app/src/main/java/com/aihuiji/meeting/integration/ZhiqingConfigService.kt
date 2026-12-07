package com.aihuiji.meeting.integration

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import com.aihuiji.meeting.container
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Exported bindable IPC endpoint for 联想智擎 managed AI config.
 * Bind alone must not open an Activity, start a meeting, or request the microphone.
 */
class ZhiqingConfigService : Service() {
    private lateinit var applier: ZhiqingConfigApplier
    private var workerThread: HandlerThread? = null
    private var worker: Handler? = null

    private val binder = object : IZhiqingConfigService.Stub() {
        override fun getStatus(): String {
            ZhiqingCallerAuth.requireAuthorized(this@ZhiqingConfigService)
            return runSerial { applier.statusJson() }
        }

        override fun apply(requestJson: String?): String {
            ZhiqingCallerAuth.requireAuthorized(this@ZhiqingConfigService)
            return runSerial { applier.applyJson(requestJson) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val c = applicationContext.container
        applier = ZhiqingConfigApplier(c.zhiqingManaged, c.settings, c.tokens)
        val thread = HandlerThread("zhiqing-config", Process.THREAD_PRIORITY_BACKGROUND).also {
            it.start()
            workerThread = it
            worker = Handler(it.looper)
        }
        Log.i(TAG, "service created")
    }

    override fun onBind(intent: Intent?): IBinder {
        // Explicit component bind only — no meeting / mic side effects.
        return binder
    }

    override fun onDestroy() {
        workerThread?.quitSafely()
        workerThread = null
        worker = null
        super.onDestroy()
    }

    /** Protocol: synchronous Binder calls run on a worker; receiving side serialises. */
    private fun <T> runSerial(block: () -> T): T {
        val handler = worker
        if (handler == null || Looper.myLooper() == handler.looper) {
            return block()
        }
        val task = FutureTask(Callable { block() })
        if (!handler.post(task)) {
            return block()
        }
        return try {
            task.get(30, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.w(TAG, "worker failed: ${e.javaClass.simpleName}")
            throw e
        }
    }

    companion object {
        private const val TAG = "ZhiqingConfigService"
        const val COMPONENT_CLASS = "com.aihuiji.meeting.integration.ZhiqingConfigService"
        /** First versionCode that ships IPC v1. */
        const val MIN_VERSION_CODE_IPC_V1 = 61207001
    }
}
