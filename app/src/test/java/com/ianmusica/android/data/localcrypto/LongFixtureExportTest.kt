package com.ianmusica.android.data.localcrypto
import org.junit.Test
import java.io.File
class LongFixtureExportTest {
    @Test fun export() {
        val root = File("E:/ianmusica/.local/qmc-fixtures")
        val plain = File(root, "progress-noise-long.flac").readBytes()
        val enc = QmcEncoder.encryptQmc1(plain)
        val out = File(root, "progress-large-upload/00-progress-visible.qmcflac")
        out.parentFile.mkdirs()
        out.writeBytes(enc)
        println("PROGRESS_LARGE enc=${enc.size}")
    }
}
