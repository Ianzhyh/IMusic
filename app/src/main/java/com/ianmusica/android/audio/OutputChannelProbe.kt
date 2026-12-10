package com.ianmusica.android.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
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

    private fun probe(): Int {
        val ctx = context ?: return DEFAULT_CHANNELS
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return DEFAULT_CHANNELS
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return DEFAULT_CHANNELS

        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        if (devices.isEmpty()) return DEFAULT_CHANNELS

        // AudioDeviceInfo 不直接暴露声道数，用「类型 + 能力」推断：
        // HDMI / USB / 线路输出可能支持多声道，听筒/扬声器/蓝牙 A2DP 按立体声处理。
        val maxChannels = devices.maxOfOrNull { device ->
            when (device.type) {
                AudioDeviceInfo.TYPE_HDMI,
                AudioDeviceInfo.TYPE_HDMI_ARC,
                AudioDeviceInfo.TYPE_HDMI_EARC,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_LINE_ANALOG,
                AudioDeviceInfo.TYPE_LINE_DIGITAL,
                -> MULTICHANNEL_CAPABLE

                else -> DEFAULT_CHANNELS
            }
        } ?: DEFAULT_CHANNELS

        return maxChannels.coerceAtLeast(DEFAULT_CHANNELS)
    }

    companion object {
        /** 立体声：绝大多数手机/平板外放与耳机。 */
        const val DEFAULT_CHANNELS = 2

        /** 可能支持多声道的输出类型给一个足够放 7.1(12ch) 的上限。 */
        private const val MULTICHANNEL_CAPABLE = 12
    }
}
