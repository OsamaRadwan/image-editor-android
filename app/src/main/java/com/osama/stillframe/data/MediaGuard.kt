package com.osama.stillframe.data

import com.osama.stillframe.editor.*
import java.io.*
import java.util.zip.CRC32
import java.security.MessageDigest

enum class Issue {
    TYPE, ANIMATION, CORRUPT, HDR, TOO_LARGE, SPACE, PROVIDER, MULTIPLE, MEMORY,
    SAVE, FUTURE, RECOVERED, MISSING, CONVERTED, EXPORT, PARTIAL, UNKNOWN, INTERRUPTED,
    OBJECT_LIMIT, OPEN_FAILED, CANCELED, ACCESS, INVALID_NAME, BUSY, DELETED
}
class Problem(val issue: Issue) : IOException(issue.name)

fun Throwable.issue(fallback: Issue): Issue = when (this) {
    is Problem -> issue
    is OutOfMemoryError -> Issue.MEMORY
    is SecurityException, is FileNotFoundException -> Issue.ACCESS
    is IOException -> if (message?.contains("ENOSPC")==true || message?.contains("No space")==true) Issue.SPACE else fallback
    else -> fallback
}

fun ByteArray.hex() = joinToString("") { (it.toInt() and 255).toString(16).padStart(2,'0') }
fun InputStream.fingerprint(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buf = ByteArray(65536)
    while (true) {
        val count = read(buf)
        if (count < 0) break
        digest.update(buf,0,count)
    }
    return digest.digest().hex()
}

object MediaGuard {
    fun dimensions(w: Int, h: Int): Pixels {
        if (w<=0 || h<=0) throw Problem(Issue.CORRUPT)
        if (w>MAX_EDGE || h>MAX_EDGE || w.toLong()*h>MAX_PIXELS) throw Problem(Issue.TOO_LARGE)
        return Pixels(w,h)
    }

    fun check(file: File): String {
        if (file.length()> MAX_FILE) throw Problem(Issue.TOO_LARGE)
        if (file.length()<12) throw Problem(Issue.CORRUPT)
        try {
            RandomAccessFile(file,"r").use { f ->
                val header = f.tag(12)
                f.seek(0)
                return when {
                    header.startsWith("\u00ff\u00d8\u00ff") -> { jpeg(f); "image/jpeg" }
                    header.startsWith("\u0089PNG\r\n\u001a\n") -> { png(f); "image/png" }
                    header.startsWith("RIFF") && header.endsWith("WEBP") -> { webp(f); "image/webp" }
                    header.startsWith("GIF") -> throw Problem(Issue.ANIMATION)
                    else -> throw Problem(Issue.TYPE)
                }
            }
        } catch (_: EOFException) { throw Problem(Issue.CORRUPT) }
    }
    private fun RandomAccessFile.tag(n: Int): String =
        ByteArray(n).also(::readFully).toString(Charsets.ISO_8859_1)
    private fun valid(ok: Boolean) { if (!ok) throw Problem(Issue.CORRUPT) }
    private fun checkHdr(tag: String) {
        if (tag.contains("hdrgm:",true) || tag.contains("hdr-gain-map",true) ||
            tag.contains("GainMap",true) || tag.contains("urn:iso:std:iso:ts:21496",true))
            throw Problem(Issue.HDR)
    }
    private fun jpeg(f: RandomAccessFile) {
        f.seek(2)
        var start=false
        while (f.filePointer < f.length()) {
            valid(f.readUnsignedByte()==255)
            var marker=f.readUnsignedByte()
            while (marker==255) marker=f.readUnsignedByte()
            if (marker==0xda) break
            valid(marker!=0xd9)
            if (marker==1 || marker in 0xd0..0xd7) continue
            val size=f.readUnsignedShort()-2
            val end=f.filePointer+size
            valid(size>=0 && end<=f.length())
            when(marker) {
                in 0xc0..0xc3 -> {
                    valid(size>=6)
                    if (f.readUnsignedByte()!=8) throw Problem(Issue.HDR)
                    val h=f.readUnsignedShort()
                    dimensions(f.readUnsignedShort(),h)
                    start=true
                }
                0xe1,0xe2 -> checkHdr(f.tag(size))
            }
            f.seek(end)
        }
        valid(start)
        // Look for the end marker after the scan, allowing trailers from camera apps.
        val scan = f.filePointer
        val tail = minOf(f.length()-scan,65536).toInt()
        f.seek(f.length()-tail)
        valid(f.tag(tail).contains("\u00ff\u00d9"))
    }
    private fun png(f: RandomAccessFile) {
        f.seek(8)
        val data=ByteArray(32768)
        var header=false
        var pixels=false
        while (f.filePointer<f.length()) {
            val n=f.readInt()
            valid(n>=0 && f.filePointer+n+8<=f.length())
            val type=f.tag(4)
            if (type in listOf("acTL","fcTL","fdAT")) throw Problem(Issue.ANIMATION)
            if (type in listOf("cLLi","mDCV")) throw Problem(Issue.HDR)
            if (type=="IHDR") {
                valid(!header && n==13)
                dimensions(f.readInt(),f.readInt())
                if (f.readUnsignedByte()>8) throw Problem(Issue.HDR)
                f.seek(f.filePointer-9)
                header=true
            }
            if (type=="cICP" && n==4) {
                f.readUnsignedByte()
                if (f.readUnsignedByte() in listOf(16,18)) throw Problem(Issue.HDR)
                f.seek(f.filePointer-2)
            }
            valid(header)
            if (type=="IDAT") pixels=true
            val crc=CRC32()
            crc.update(type.toByteArray(Charsets.ISO_8859_1))
            var remain=n
            while (remain>0) {
                val step=minOf(data.size,remain)
                f.readFully(data,0,step)
                crc.update(data,0,step)
                remain-=step
            }
            valid(f.readInt()==crc.value.toInt())
            if (type=="IEND") { valid(n==0 && pixels); return }
        }
        throw Problem(Issue.CORRUPT)
    }
    private fun webp(f: RandomAccessFile) {
        f.seek(4)
        val end=Integer.reverseBytes(f.readInt()).toLong()+8
        valid(end in 12..f.length())
        f.seek(12)
        var pixels=false
        while (f.filePointer<end) {
            val type=f.tag(4)
            val n=Integer.reverseBytes(f.readInt())
            val next=f.filePointer+n+(n and 1)
            valid(n>=0 && next<=end)
            when(type) {
                "ANIM","ANMF" -> throw Problem(Issue.ANIMATION)
                "VP8X" -> {
                    valid(n>=10)
                    if ((f.readUnsignedByte() and 2)!=0) throw Problem(Issue.ANIMATION)
                }
                "VP8 ","VP8L" -> { valid(!pixels && n>0); pixels=true }
                "XMP " -> checkHdr(f.tag(minOf(n,65536)))
            }
            f.seek(next)
        }
        valid(pixels)
    }
}
