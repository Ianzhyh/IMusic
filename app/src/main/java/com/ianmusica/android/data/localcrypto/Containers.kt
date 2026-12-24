package com.ianmusica.android.data.localcrypto

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/** Bounded structural validation of plaintext before it becomes visible to Media3. */
internal object OggContainer {
    private val table = IntArray(256) { n -> var r = n shl 24; repeat(8) { r = if (r < 0) (r shl 1) xor 0x04c11db7 else r shl 1 }; r }
    /** Ogg uses unreflected CRC32 (poly 0x04c11db7), init/xorout 0, checksum field zero during calculation. */
    fun crc(bytes: ByteArray, offset: Int, count: Int): Int { var crc=0; for (i in 0 until count) { val n = if(i>=22 && i<26) 0 else bytes[offset+i].toInt() and 255; crc = ((crc shl 8) xor table[((crc ushr 24) xor n) and 255]) and 0xffffffff.toInt() } ; return crc }
    fun strict(bytes: ByteArray): Boolean = check(bytes, bytes.size) {}
    fun check(bytes: ByteArray, size: Int, progress: (Int)->Unit): Boolean {
        if (size != bytes.size || size < 58 || !bytes.copyOfRange(0,4).contentEquals("OggS".toByteArray()) || bytes[4].toInt()!=0) return false
        var p=0; var pages=0; var first=true
        while(p<size) {
            if(p+27>size || !bytes.copyOfRange(p,p+4).contentEquals("OggS".toByteArray()) || bytes[p+4].toInt()!=0) return false
            if(first && (bytes[p+5].toInt() and 2)==0) return false
            val segs=bytes[p+26].toInt() and 255; if(p+27+segs>size) return false; var data=0; for(j in 0 until segs) data+=bytes[p+27+j].toInt() and 255
            val next=p+27+segs+data; if(next>size || next-p>65000) return false
            if(crc(bytes,p,next-p)!=ByteBuffer.wrap(bytes,p+22,4).order(ByteOrder.LITTLE_ENDIAN).int) return false
            p=next; pages++; first=false; progress(p)
        }
        return p==size && pages>=3
    }
}
internal object FlacContainer {
    fun strict(bytes: ByteArray): Boolean = check(bytes, bytes.size) {}
    fun check(bytes: ByteArray, size: Int, progress: (Int)->Unit): Boolean {
        if (size!=bytes.size || size<42 || !bytes.copyOfRange(0,4).contentEquals("fLaC".toByteArray())) return false
        var p=4; var last=false; var sawStream=false
        while(!last){if(p+4>size)return false;val h=bytes[p].toInt() and 255;last=(h and 128)!=0;if((h and 127)==127)return false;val n=((h and 127) shl 16) or ((bytes[p+1].toInt() and 255) shl 8) or (bytes[p+2].toInt() and 255);p+=4;if(n<0||p+n>size||p+n>4+(16 shl 20))return false;if((h and 127)==0){sawStream=n>=34 && n<=4096};p+=n}
        if(!sawStream || p+6>size || (bytes[p].toInt() and 255)!=255 || ((bytes[p+1].toInt() and 255) != 248 && (bytes[p+1].toInt() and 255) != 249))return false
        val reserve=if((bytes[p+1].toInt() and 1)==1)1 else 0; val code=bytes[p+2].toInt() and 255; if((code and 1)!=0) return false
        var frames=0; var q=p
        while(q<size){if(q+6+reserve>size||(bytes[q].toInt() and 255)!=255||(bytes[q+1].toInt() and 254)!=248||((bytes[q+1].toInt() and 1)==1)!=((bytes[q+2].toInt() and 1)==1)||(bytes[q+2].toInt() and 1) != (if ((bytes[q+3].toInt() and 255) == 0) 1 else 0))return false;val skip=if(reserve==1) bytes[q+3].toInt() and 255 else 0;q+=6+skip;frames++};progress(p);return q==size&&frames>=1
    }
}
internal object Mp3Container {
    private fun sync(b: ByteArray, i: Int): Boolean = i + 4 <= b.size && (b[i].toInt() and 255) == 255 && (b[i + 1].toInt() and 0xe0) == 0xe0
    private val rates = intArrayOf(44100,48000,32000)
    private val l1 = intArrayOf(0,32,64,96,128,160,192,224,256,288,320,352,384,416,448)
    private val l2 = intArrayOf(0,32,48,56,64,80,96,112,128,160,192,224,256,320,384)
    private val l3 = arrayOf(intArrayOf(0,32,40,48,56,64,80,96,112,128,160,192,224,256,320), intArrayOf(0,8,16,24,32,40,48,56,64,80,96,112,128,144,160), intArrayOf(0,8,16,24,32,40,48,56,64,80,96,112,128,144,160))
    private fun head(b: ByteArray, i: Int): Int {
        if (!sync(b, i)) return 0; val h = b[i + 1].toInt() and 255; val v = h ushr 3 and 3; val layer = h ushr 1 and 3
        val byte = b[i + 2].toInt() and 255; val bi = byte ushr 4; val ri = byte ushr 2 and 3; val pad = byte ushr 1 and 1
        if (v == 1 || layer == 0 || bi == 0 || bi == 15 || ri == 3) return 0
        val kbps = when (layer) { 3 -> l1[bi]; 2 -> l2[bi]; else -> l3[if (v == 3) 0 else if (v == 2) 1 else 2][bi] } * 1000
        val rate = rates[ri] / (if (v == 3) 1 else if (v == 2) 2 else 4); val len = if (layer == 3) (12 * kbps / rate + pad) * 4 else if (layer == 1 && v != 3) 72 * kbps / rate + pad else 144 * kbps / rate + pad
        return if (len in 24..65536) len else 0
    }
    private fun start(b: ByteArray): Int {
        var p = 0
        while (p + 10 <= b.size && b.copyOfRange(p, p + 3).contentEquals("ID3".toByteArray()) && (b[p + 3].toInt() and 255) in 2..4 && b[p + 5].toInt() == 0) {
            val len = ((b[p + 6].toInt() and 127) shl 21) or ((b[p + 7].toInt() and 127) shl 14) or ((b[p + 8].toInt() and 127) shl 7) or (b[p + 9].toInt() and 127)
            val extra = if ((b[p + 3].toInt() and 255) == 4 && (b[p + 5].toInt() and 0x10) != 0) 10 else 0; val next = p + 10 + len + extra
            if (next > b.size) return -1; p = next
        }
        return if (p < b.size - 4) p else -1
    }
    fun strict(bytes: ByteArray): Boolean {
        val start = start(bytes); if (start < 0) return false; var p = start; var frames = 0; var junk = 0
        while (p + 4 <= bytes.size) {
            if (p + 10 <= bytes.size && bytes.copyOfRange(p, p + 3).contentEquals("TAG".toByteArray()) && p + 128 == bytes.size) return frames >= 2 && junk <= 4096
            val len = head(bytes, p)
            if (len > 0 && p + len <= bytes.size) {
                val next = p + len
                if ((next == bytes.size || next + 4 <= bytes.size && sync(bytes, next)) && (junk == 0 || frames > 0)) { frames++; junk = 0; p = next; continue }
            }
            p++; junk++; if (junk > 4096) return false
        }
        return frames >= 2 && p <= bytes.size && junk <= 4096
    }
    fun check(b: ByteArray, size: Int, progress: (Int)->Unit): Boolean { if (size != b.size) return false; val start = start(b); if (start >= 0) progress(start); return strict(b) }
}