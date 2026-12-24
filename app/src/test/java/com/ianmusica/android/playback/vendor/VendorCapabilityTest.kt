package com.ianmusica.android.playback.vendor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 厂商判定直接决定「在这台机器上注册哪些 adapter」，判错等于白做。
 * 这里只测纯字符串归一化，`Build` 的读取在 coordinator 里。
 */
class VendorCapabilityTest {

    @Test
    fun `小米三品牌都归一化为小米`() {
        assertEquals(setOf(VendorId.XIAOMI), VendorCapability.detect("Xiaomi", "Xiaomi", 35))
        assertEquals(setOf(VendorId.XIAOMI), VendorCapability.detect("Xiaomi", "Redmi", 35))
        assertEquals(setOf(VendorId.XIAOMI), VendorCapability.detect("Xiaomi", "POCO", 35))
    }

    @Test
    fun `vivo 与 iqoo 同时注册原子岛与音乐卡片`() {
        assertEquals(
            setOf(VendorId.VIVO_SUPERX, VendorId.VIVO_MUSIC_CARD),
            VendorCapability.detect("vivo", "vivo", 35),
        )
        assertEquals(
            setOf(VendorId.VIVO_SUPERX, VendorId.VIVO_MUSIC_CARD),
            VendorCapability.detect("vivo", "iQOO", 35),
        )
    }

    @Test
    fun `OPPO 一加 realme 归为锁屏歌词且不误判小米`() {
        assertEquals(
            setOf(VendorId.OPLUS_LOCK_SCREEN_LYRICS),
            VendorCapability.detect("OPPO", "OPPO", 35),
        )
        assertEquals(
            setOf(VendorId.OPLUS_LOCK_SCREEN_LYRICS),
            VendorCapability.detect("OnePlus", "OnePlus", 35),
        )
        assertEquals(
            setOf(VendorId.OPLUS_LOCK_SCREEN_LYRICS),
            VendorCapability.detect("realme", "realme", 35),
        )
        assertFalse(VendorId.XIAOMI in VendorCapability.detect("OPPO", "OPPO", 35))
    }

    @Test
    fun `魅族只有实况通知`() {
        assertEquals(setOf(VendorId.MEIZU), VendorCapability.detect("Meizu", "Meizu", 35))
    }

    @Test
    fun `Android 16 才注册 Live Update`() {
        assertFalse(VendorId.AOSP_LIVE_UPDATE in VendorCapability.detect("Google", "google", 35))
        assertTrue(VendorId.AOSP_LIVE_UPDATE in VendorCapability.detect("Google", "google", 36))
        assertEquals(
            setOf(VendorId.XIAOMI, VendorId.AOSP_LIVE_UPDATE),
            VendorCapability.detect("Xiaomi", "Xiaomi", 36),
        )
    }

    @Test
    fun `大小写与空白容错`() {
        assertEquals(setOf(VendorId.XIAOMI), VendorCapability.detect("  XIAOMI  ", "", 35))
        assertEquals(setOf(VendorId.MEIZU), VendorCapability.detect("", "mEiZu", 35))
    }

    @Test
    fun `未知厂商返回空集`() {
        assertEquals(emptySet<VendorId>(), VendorCapability.detect("Samsung", "samsung", 35))
        assertEquals(emptySet<VendorId>(), VendorCapability.detect("", "", 35))
    }

    @Test
    fun `小米始终抑制 4101 与原生 Live Update，vivo 与魅族启用原生岛时抑制 Live Update`() {
        val xiaomi = setOf(VendorId.XIAOMI, VendorId.AOSP_LIVE_UPDATE)
        assertEquals(
            setOf(VendorId.XIAOMI, VendorId.AOSP_LIVE_UPDATE),
            VendorIslandCoordinator.resolveSuppressedVendors(xiaomi, xiaomi),
        )
        assertEquals(
            setOf(VendorId.XIAOMI, VendorId.AOSP_LIVE_UPDATE),
            VendorIslandCoordinator.resolveSuppressedVendors(xiaomi, setOf(VendorId.AOSP_LIVE_UPDATE)),
        )
        assertEquals(
            setOf(VendorId.XIAOMI, VendorId.AOSP_LIVE_UPDATE),
            VendorIslandCoordinator.resolveSuppressedVendors(
                availableVendors = xiaomi,
                enabledVendors = xiaomi,
                disabledForSession = setOf(VendorId.XIAOMI),
            ),
        )

        val vivo = setOf(VendorId.VIVO_SUPERX, VendorId.VIVO_MUSIC_CARD, VendorId.AOSP_LIVE_UPDATE)
        assertEquals(
            setOf(VendorId.AOSP_LIVE_UPDATE),
            VendorIslandCoordinator.resolveSuppressedVendors(vivo, vivo),
        )

        val meizu = setOf(VendorId.MEIZU, VendorId.AOSP_LIVE_UPDATE)
        assertEquals(
            setOf(VendorId.AOSP_LIVE_UPDATE),
            VendorIslandCoordinator.resolveSuppressedVendors(meizu, meizu),
        )
    }

    @Test
    fun `仅支持 Xiaomi 时也抑制小米焦点通道防止通知反复闪烁`() {
        assertEquals(
            setOf(VendorId.XIAOMI),
            VendorIslandCoordinator.resolveSuppressedVendors(
                availableVendors = setOf(VendorId.XIAOMI),
                enabledVendors = setOf(VendorId.XIAOMI),
            ),
        )
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test
    fun `小米焦点通道无白名单权限时判定不可用以回退到 Live Update`() {
        assertFalse(XiaomiFocusAdapter.isFocusAvailable(protocolVersion = 3, hasFocusPermission = false))
        assertFalse(XiaomiFocusAdapter.isFocusAvailable(protocolVersion = 2, hasFocusPermission = false))
        assertFalse(XiaomiFocusAdapter.isFocusAvailable(protocolVersion = 1, hasFocusPermission = true))
        assertTrue(XiaomiFocusAdapter.isFocusAvailable(protocolVersion = 2, hasFocusPermission = true))
        assertTrue(XiaomiFocusAdapter.isFocusAvailable(protocolVersion = 3, hasFocusPermission = true))
    }

    @Test
    fun `ColorOS 锁屏歌词与原生 Android 16 不抑制 Live Update`() {
        val oplus = setOf(VendorId.OPLUS_LOCK_SCREEN_LYRICS, VendorId.AOSP_LIVE_UPDATE)
        assertEquals(
            emptySet<VendorId>(),
            VendorIslandCoordinator.resolveSuppressedVendors(oplus, oplus),
        )
        val stock = setOf(VendorId.AOSP_LIVE_UPDATE)
        assertEquals(
            emptySet<VendorId>(),
            VendorIslandCoordinator.resolveSuppressedVendors(stock, stock),
        )
    }
}
