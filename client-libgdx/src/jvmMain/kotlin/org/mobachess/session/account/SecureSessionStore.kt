package org.mobachess.session.account

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.io.IOException
import java.net.URI
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Locale

interface SecureSessionStore : AutoCloseable {
    fun read(): String?
    fun write(refreshToken: String)
    fun clear()
    override fun close() {}
}

/** Одна сохранённая сессия на пользователя Windows и адрес платформы. */
fun openSecureSessionStore(backendUrl: String): SecureSessionStore? {
    if (!Platform.isWindows()) return null
    val uri = URI(backendUrl).normalize()
    val scheme = uri.scheme.lowercase(Locale.ROOT)
    val host = requireNotNull(uri.host).lowercase(Locale.ROOT)
    require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null)
    val port = if (uri.port != -1) uri.port else if (scheme == "https") 443 else 80
    val scope = "$scheme://$host:$port" + uri.rawPath.orEmpty().trimEnd('/')
    val digest = MessageDigest.getInstance("SHA-256").digest(scope.toByteArray(Charsets.UTF_8))
    val id = HexFormat.of().formatHex(digest)
    val localData = System.getenv("LOCALAPPDATA") ?: return null
    val directory = Path.of(localData, "MobaChess", "sessions")
    Files.createDirectories(directory)
    // Файл пуст. Блокировка ОС не даёт двум клиентам обменять один refresh одновременно.
    val channel = FileChannel.open(directory.resolve("$id.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
    try {
        val lock = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
        if (lock != null) return WindowsSessionStore(WString("MobaChess/session/$id"), channel)
    } catch (_: LinkageError) {
        channel.close()
        return null
    } catch (failure: Throwable) {
        channel.close()
        throw failure
    }
    channel.close()
    return null
}

private interface CredentialApi : StdCallLibrary {
    fun CredWriteW(credential: WinCredential, flags: Int): Int
    fun CredReadW(target: WString, type: Int, flags: Int, result: PointerByReference): Int
    fun CredDeleteW(target: WString, type: Int, flags: Int): Int
    fun CredFree(pointer: Pointer)
}

// CREDENTIALW из wincred.h. FILETIME состоит из двух DWORD с выравниванием по 4.
@Structure.FieldOrder("flags", "type", "target", "comment", "timeLow", "timeHigh", "size",
    "blob", "persist", "attributeCount", "attributes", "alias", "username")
internal class WinCredential(pointer: Pointer? = null) : Structure(pointer) {
    @JvmField var flags = 0
    @JvmField var type = 0
    @JvmField var target: WString? = null
    @JvmField var comment: WString? = null
    @JvmField var timeLow = 0
    @JvmField var timeHigh = 0
    @JvmField var size = 0
    @JvmField var blob: Pointer? = null
    @JvmField var persist = 0
    @JvmField var attributeCount = 0
    @JvmField var attributes: Pointer? = null
    @JvmField var alias: WString? = null
    @JvmField var username: WString? = null
}

private class WindowsSessionStore(
    private val target: WString,
    private val owner: FileChannel,
) : SecureSessionStore {
    private val api = Native.load("Advapi32", CredentialApi::class.java)
    private val generic = 1 // CRED_TYPE_GENERIC
    private val notFound = 1168 // ERROR_NOT_FOUND
    private val tokenFormat = Regex("[A-Za-z0-9_-]{43}")

    @Synchronized
    override fun read(): String? {
        check(owner.isOpen)
        val result = PointerByReference()
        if (api.CredReadW(target, generic, 0, result) == 0) {
            val error = Native.getLastError()
            if (error == notFound) return null
            throw IOException("CredReadW ($error)")
        }
        try {
            val credential = WinCredential(result.value).apply { read() }
            val blob = credential.blob
            if (credential.type != generic || credential.size != 43 || blob == null) {
                throw IOException("Некорректная запись сессии")
            }
            val bytes = blob.getByteArray(0, credential.size)
            try {
                return bytes.toString(Charsets.US_ASCII).also {
                    if (!tokenFormat.matches(it)) throw IOException("Некорректная запись сессии")
                }
            } finally {
                bytes.fill(0)
            }
        } finally {
            api.CredFree(result.value)
        }
    }

    @Synchronized
    override fun write(refreshToken: String) {
        check(owner.isOpen)
        require(tokenFormat.matches(refreshToken)) { "Некорректный refresh-токен" }
        val bytes = refreshToken.toByteArray(Charsets.US_ASCII)
        try {
            Memory(bytes.size.toLong()).use { memory ->
                memory.write(0, bytes, 0, bytes.size)
                try {
                    val credential = WinCredential().also {
                        it.type = generic
                        it.target = target
                        it.size = bytes.size
                        it.blob = memory
                        it.persist = 2 // CRED_PERSIST_LOCAL_MACHINE
                    }
                    if (api.CredWriteW(credential, 0) == 0) {
                        throw IOException("CredWriteW (${Native.getLastError()})")
                    }
                } finally {
                    memory.clear()
                }
            }
        } finally {
            bytes.fill(0)
        }
    }

    @Synchronized
    override fun clear() {
        check(owner.isOpen)
        if (api.CredDeleteW(target, generic, 0) == 0) {
            val error = Native.getLastError()
            if (error != notFound) throw IOException("CredDeleteW ($error)")
        }
    }

    @Synchronized
    override fun close() = owner.close()
}
