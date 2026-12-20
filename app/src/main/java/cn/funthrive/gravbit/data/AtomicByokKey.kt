package cn.funthrive.gravbit.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Replace only after encoding and flushing succeeds. Same directory prevents cross-volume moves. */
internal fun writeByokKeyAtomically(
    destination: File,
    value: String,
    write: (File, String) -> Unit = { staging, key ->
        FileOutputStream(staging).use {
            it.write(key.toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
    },
) {
    if (value.isBlank()) throw IOException("Empty key")
    val pending = File(destination.parentFile, ".byok_key.pending")
    try {
        write(pending, value)
        // Android's File.renameTo performs same-filesystem replacement atomically.
        if (!pending.renameTo(destination)) throw IOException("Could not replace saved key")
    } finally {
        pending.delete()
    }
}
