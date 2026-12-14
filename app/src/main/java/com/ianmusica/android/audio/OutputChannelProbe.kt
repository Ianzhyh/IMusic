package com.ianmusica.android.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 探测设备**当前实际能输出**的声道数。
 *
 * 为什么需要它：臻品全景声 7.1 的文件实测是 **12 声道 Ogg Vorbis**，
 * 而手机/平板的音频 HAL 通常只有 2 声道（`Channel count: 2`）。
 * 12→2 的降混在设备上会直接出杂音 —— 这是输出能力不足，不是文件损坏。
 *
 * 与其把 7.1 永久禁掉（那样接了 HDMI 功放的场景也一起没了），
 * 不如在运行时按真实输出能力判断：
 * - 立体声耳机 / 手机外放 → 2 声道 → 7.1 不可用，自动落到 5.1；
 * - HDMI / USB 多声道外接 → 声道数够 → 7.1 正常可用。
 *
 * 结果缓存：输出设备可能在播放中切换（插拔耳机），所以提供 [invalidate]。
 */
@Singleton
class OutputChannelProbe @Inject constructor(
    @ApplicationContext private val context: Context?,
) {

    /**
     * 测试用构造：直接给定固定声道数，不触碰系统 AudioManager。
     *
     * 单测环境里没有真实 `AudioDeviceInfo`，用它可以稳定覆盖
     * 「立体声设备」与「多声道设备」两条分支。
     */
    internal constructor(fixedChannels: Int) : this(context = null) {
        cached = fixedChannels
    }

    @Volatile
    private var cached: Int? = null

    private val callbackRegistered = AtomicBoolean(false)

    /**
     * 当前输出设备的最大声道数。
     *
     * 取所有已连接输出设备里的最大值：即使是立体声手机，
     * 插上支持多声道的 HDMI 后也应允许高声道档位。
     * 探测失败时保守返回 2（立体声）。
     */
    fun currentOutputChannels(): Int {
        cached?.let { return it }
        val resolved = runCatching { probe() }.getOrDefault(DEFAULT_CHANNELS)
        cached = resolved
        return resolved
    }

    /** 输出设备变化后调用，让下次读取重新探测。 */
    fun invalidate() {
        cached = null
    }

    private fun ensureDeviceCallbackRegistered(am: AudioManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (!callbackRegistered.compareAndSet(false, true)) return
        runCatching {
            am.registerAudioDeviceCallback(
                object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                        invalidate()
                    }

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                        invalidate()
                    }
                },
                null,
            )
        }
    }

    private fun probe(): Int {
        val ctx = context ?: return DEFAULT_CHANNELS
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return DEFAULT_CHANNELS
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return DEFAULT_CHANNELS

        ensureDeviceCallbackRegistered(am)
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        if (devices.isEmpty()) return DEFAULT_CHANNELS

        // 优先使用 API 23+ 真实暴露的 device.channelCounts（避免把双声道 USB-C / 3.5mm 耳机误判为 12 声道）；
        // 仅在系统驱动未上报 channelCounts 时，才对明确面向多声道功放的 HDMI/数字线路做兜底放行。
        val maxChannels = devices.maxOfOrNull { device ->
            inferDeviceChannels(device.type, device.channelCounts)
        } ?: DEFAULT_CHANNELS

        return maxChannels.coerceAtLeast(DEFAULT_CHANNELS)
    }

    companion object {
        /** 立体声：绝大多数手机/平板外放与耳机。 */
        const val DEFAULT_CHANNELS = 2

        /** 可能支持多声道的输出类型给一个足够放 7.1(12ch) 的上限。 */
        private const val MULTICHANNEL_CAPABLE = 12

        /** 纯函数推断单个输出设备支持的最大声道数（便于纯 JVM 单元测试覆盖）。 */
        internal fun inferDeviceChannels(deviceType: Int, reportedChannelCounts: IntArray): Int {
            val reportedMax = reportedChannelCounts.maxOrNull()
            if (reportedMax != null && reportedMax > 0) {
                return reportedMax.coerceAtLeast(DEFAULT_CHANNELS)
            }
            return when (deviceType) {
                AudioDeviceInfo.TYPE_HDMI,
                AudioDeviceInfo.TYPE_HDMI_ARC,
                AudioDeviceInfo.TYPE_HDMI_EARC,
                AudioDeviceInfo.TYPE_LINE_DIGITAL,
                -> MULTICHANNEL_CAPABLE

                else -> DEFAULT_CHANNELS
            }
        }
    }
}
