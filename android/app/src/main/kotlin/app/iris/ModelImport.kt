package app.iris

import android.content.Context
import android.net.Uri
import app.iris.enginebridge.IrisEngine
import app.iris.enginebridge.importIds
import app.iris.enginebridge.modelDirectory
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val LAST_VERSION = 3
private const val HEADER_LENGTH = 24
private const val GGUF_MAGIC = 0x46554747
private const val DISK_GUARD = 128L * 1024 * 1024
private const val BUFFER_SIZE = 256 * 1024

internal fun validGguf(header: ByteArray): Boolean {
    if (header.size < HEADER_LENGTH) return false
    val bytes = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
    return bytes.int == GGUF_MAGIC && bytes.int in 2..LAST_VERSION && bytes.long > 0 &&
        bytes.long > 0
}

suspend fun Context.importModel(uri: Uri, id: String, engine: IrisEngine) =
    withContext(Dispatchers.IO) {
        require(id in importIds)
        val root = modelDirectory(this@importModel)
        check(root.isDirectory || root.mkdirs())
        val target = File(root, "$id.gguf")
        val temp = File.createTempFile("import", ".part", root)
        try {
            checkNotNull(contentResolver.openInputStream(uri)).buffered().use { input ->
                val header = ByteArray(HEADER_LENGTH)
                java.io.DataInputStream(input).readFully(header)
                require(validGguf(header))
                FileOutputStream(temp).use { output ->
                    output.write(header)
                    val buffer = ByteArray(BUFFER_SIZE)
                    var size = input.read(buffer)
                    while (size != -1) {
                        ensureActive()
                        check(root.usableSpace >= DISK_GUARD + size)
                        output.write(buffer, 0, size)
                        size = input.read(buffer)
                    }
                    output.fd.sync()
                }
            }
            require(temp.length() > HEADER_LENGTH)
            if (engine.state.value == id) engine.evict()
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } finally {
            temp.delete()
        }
    }
