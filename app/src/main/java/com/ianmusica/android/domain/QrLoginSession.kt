package com.ianmusica.android.domain

import android.graphics.Bitmap

data class QrLoginSession(
    val bitmap: Bitmap,
    val ptLoginSig: String,
    val ptqrtoken: String,
    val cookiesStr: String,
    val jsVer: String
)
