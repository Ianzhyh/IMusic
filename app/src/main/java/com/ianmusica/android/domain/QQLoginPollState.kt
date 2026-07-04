package com.ianmusica.android.domain

sealed interface QQLoginPollState {
    object Waiting : QQLoginPollState
    object Scanned : QQLoginPollState
    object Confirming : QQLoginPollState
    object Expired : QQLoginPollState
    object LoginFailed : QQLoginPollState
    data class Done(val cookie: String) : QQLoginPollState
}
