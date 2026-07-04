package com.ianmusica.android.domain

data class PollResult(
    val state: QQLoginPollState,
    val mergedCookies: Map<String, String> = emptyMap(),
    val checkSigUrl: String = ""
)
