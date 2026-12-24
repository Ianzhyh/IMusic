package com.ianmusica.android.data.localcrypto
import org.junit.Test
import java.io.File
import java.util.Base64
class FixtureExportTest {
    @Test fun export() {
        val out=File("E:/ianmusica/.local/qmc-fixtures/acceptance").apply{mkdirs()}
        val base=File("E:/ianmusica/.local/qmc-fixtures/sources")
        val flac=File(base,"tone-a.flac").readBytes();val flacB=File(base,"tone-b.flac").readBytes()
        val ogg=File(base,"tone-b.ogg").readBytes();val mp3=File(base,"tone-b.mp3").readBytes()
        val k=ByteArray(100){((it*37+6)%250+1).toByte()};val e=Base64.getEncoder().encodeToString(k)
        File(out,"01-plain.flac").writeBytes(flac)
        File(out,"02-qmc1.flac.qmcflac").writeBytes(QmcEncoder.encryptQmc1(flacB))
        File(out,"03-qmc2-v1.mflac").writeBytes(QmcEncoder.appendV1(QmcEncoder.encrypt(QmcCipher.fromRaw(k),flac),k))
        File(out,"04-qmc2-qtag.mflac").writeBytes(QmcEncoder.appendQTag(QmcEncoder.encrypt(QmcCipher.fromRaw(k),flacB),e,"998877"))
        File(out,"05-no-key.mflac").writeBytes(QmcEncoder.appendMusicex(QmcEncoder.encrypt(QmcCipher.fromRaw(k),flac),998877,"TestMediaMid","no-key.mflac"))
        File(out,"06-qmc2-v1.mgg").writeBytes(QmcEncoder.appendV1(QmcEncoder.encrypt(QmcCipher.fromRaw(k),ogg),k))
        File(out,"07-qmc1.mp3.qmc0").writeBytes(QmcEncoder.encryptQmc1(mp3))
        File(out,"readme.txt").writeText("Local synthesized fixtures only.")
    }
}
