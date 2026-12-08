package com.ianmusica.android.playback.vendor

import android.util.Log

/**
 * 厂商适配的统一日志出口。
 *
 * 没有真机验证条件时，日志是唯一能确认「负载发出去了、发了什么、有没有降级」的手段，
 * 所以所有 adapter 都必须走这里，用同一个 tag 方便 `adb logcat -s IanVendor:V` 过滤。
 */
object VendorLog {

    const val TAG = "IanVendor"

    /** 调试日志开关，由 `AppPreferences` 的厂商调试开关写入。 */
    @Volatile
    var verbose: Boolean = false

    fun d(vendor: VendorId, message: String) {
        if (verbose) Log.d(TAG, "[${vendor.name}] $message")
    }

    fun i(vendor: VendorId, message: String) {
        Log.i(TAG, "[${vendor.name}] $message")
    }

    fun w(vendor: VendorId, message: String, error: Throwable? = null) {
        if (error != null) Log.w(TAG, "[${vendor.name}] $message", error) else Log.w(TAG, "[${vendor.name}] $message")
    }
}
