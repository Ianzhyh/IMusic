package com.ianmusica.android.data.localcrypto

internal object QmcProbe {
    fun check(cipher:QmcCipher,layout:QmcLayout,encrypted:ByteArray):Boolean{
        if(encrypted.size<16)return false;val b=encrypted.copyOf();cipher.decrypt(0,b);return when(layout.format.kind){ContainerKind.FLAC->b.copyOfRange(0,4).contentEquals("fLaC".toByteArray());ContainerKind.OGG->b.copyOfRange(0,4).contentEquals("OggS".toByteArray());ContainerKind.MP3->b.copyOfRange(0,3).contentEquals("ID3".toByteArray())||(b[0].toInt() and 255)==255&&(b[1].toInt() and 0xe0)==0xe0}}
}
