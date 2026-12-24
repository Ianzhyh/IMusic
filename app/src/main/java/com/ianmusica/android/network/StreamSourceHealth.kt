package com.ianmusica.android.network

/**
 * 单源熔断状态，只记录与请求内容无关的健康信息。
 *
 * - 传输失败、错误的业务响应或不可用的 URL 才计为源故障；
 * - 曲目缺少所请求档位 / 网关查无此曲属于正常的按曲 miss，不直接熔断；
 * - 打开状态下的迟到回调不能提前关闭熔断；冷却后下一次成功才恢复完整额度，
 *   再次失败用指数退避（有上限）。
 */
internal class StreamSourceHealth(
    private val nowMs: () -> Long,
    private val failureThreshold: Int,
    private val baseCooldownMs: Long,
    private val maxCooldownMs: Long = 300_000L,
) {
    init {
        require(failureThreshold > 0) { "failureThreshold must be positive" }
        require(baseCooldownMs > 0) { "baseCooldownMs must be positive" }
    }

    private var failures = 0
    private var openUntilMs = 0L
    private var currentCooldownMs = 0L
    private var lastAcceptedAtMs = 0L
    private var lastFailureAtMs = 0L

    @Synchronized
    fun isOpen(): Boolean = nowMs() < openUntilMs

    @Synchronized
    fun cooldownRemainingMs(): Long = (openUntilMs - nowMs()).coerceAtLeast(0L)

    /** 收到可用且合法的候选时调用。 */
    @Synchronized
    fun recordSuccess() {
        if (isOpen()) return
        failures = 0
        currentCooldownMs = 0L
        lastAcceptedAtMs = nowMs()
    }

    /** 收到明确的源 / 协议失败时调用；按曲 miss 不调用。 */
    @Synchronized
    fun recordFailure() {
        if (isOpen()) return
        val now = nowMs()
        lastFailureAtMs = now
        failures++
        if (failures < failureThreshold) return
        val next = if (currentCooldownMs == 0L) baseCooldownMs else currentCooldownMs * 2
        currentCooldownMs = next.coerceAtMost(maxCooldownMs)
        failures = 0
        openUntilMs = now + currentCooldownMs
    }

    @Synchronized
    fun snapshot(): HealthSnapshot = HealthSnapshot(
        open = nowMs() < openUntilMs,
        consecutiveFailures = failures,
        openUntilMs = openUntilMs,
        lastAcceptedAtMs = lastAcceptedAtMs,
        lastFailureAtMs = lastFailureAtMs,
    )

    data class HealthSnapshot(
        val open: Boolean,
        val consecutiveFailures: Int,
        val openUntilMs: Long,
        val lastAcceptedAtMs: Long,
        val lastFailureAtMs: Long,
    )
}
