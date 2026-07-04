package com.ianmusica.android.domain

interface QqLoginDataSource {
    suspend fun requestQrCode(): QrLoginSession
    suspend fun pollLoginStatus(session: QrLoginSession): PollResult
    suspend fun exchangeForCookie(pollResult: PollResult): String

    companion object {
        const val QR_POLL_INTERVAL_MS = 2000L
    }
}
