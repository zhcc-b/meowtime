package com.example.mytime.ui

import android.os.Build
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Read-only probe, enabled only for the exact firmware library examined in the investigation. */
internal object HwuiCounterProbe {
    internal val verifiedCounterAddress: Long? by lazy {
        if (Build.DEVICE != "chiron" || Build.VERSION.SDK_INT != 28) return@lazy null
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            File("/system/lib64/libhwui.so").inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (hash != "10cd93b2dd50271ba11dfffae827d6a8426d7a1119fc9af260883262a670e085") return@runCatching null
            val mapping = File("/proc/self/maps").useLines { lines ->
                lines.first { it.endsWith("/system/lib64/libhwui.so") && it.contains("r-xp 00000000") }
            }
            // ELF first LOAD vaddr=0x63000; faulting atomic counter vaddr=0x80bbbc.
            mapping.substringBefore('-').toLong(16) - 0x63000L + 0x80bbbcL
        }.getOrNull()
    }

    /**
     * Firmware-specific compatibility applied before this process creates its first window.
     * Never changes a counter, system file, or global Android property.
     */
    fun tryLegacyRendererBeforeFirstWindow(): String {
        val counter = verifiedCounterAddress ?: return "unsupported-library"
        if (read() != 0L) return "refused-rendering-already-started"
        return runCatching {
            // Verified getRenderPipelineType() loads the enum at ELF vaddr 0x808c5c.
            val selection = counter - 0x80bbbcL + 0x808c5cL
            RandomAccessFile("/proc/self/mem", "rw").use { memory ->
                memory.seek(selection)
                val previous = Integer.reverseBytes(memory.readInt())
                check(previous == 128 || previous == 1 || previous == 0)
                memory.seek(selection)
                memory.writeInt(0) // RenderPipelineType::OpenGL, before any window exists.
                "selected-legacy-gl; previous=" + previous
            }
        }.getOrElse { "failed=" + it.javaClass.simpleName }
    }

    fun read(): Long? {
        val location = verifiedCounterAddress ?: return null
        return runCatching {
            RandomAccessFile("/proc/self/mem", "r").use { memory ->
                memory.seek(location)
                Integer.reverseBytes(memory.readInt()).toLong() and 0xffffffffL
            }
        }.getOrNull()
    }
}
