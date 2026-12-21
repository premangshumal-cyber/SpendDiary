package diary

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.io.*
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Portable v1 envelope. Only the salt and format marker precede the authenticated stream.
 * Restore parses to temporary rows inside a transaction and must reach authenticated EOF.
 */
internal object ProtectedBackup {
    private val magic = "SDIARY01".toByteArray(Charsets.US_ASCII)
    private const val SALT_SIZE = 16
    private fun stream(password: CharArray, salt: ByteArray): AesGcmHkdfStreaming {
        require(password.size in 12..256)
        val spec = PBEKeySpec(password, salt, 600_000, 256)
        try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return try { AesGcmHkdfStreaming(key, "HmacSHA256", 32, 65536, 0) }
            finally { key.fill(0) }
        } finally { spec.clearPassword() }
    }

    fun encrypt(out: OutputStream, password: CharArray): OutputStream {
        val salt = ByteArray(SALT_SIZE).also { SecureRandom().nextBytes(it) }
        val header = magic + salt
        out.write(header)
        return stream(password, salt).newEncryptingStream(out, header)
    }

    fun decrypt(input: InputStream, password: CharArray): InputStream {
        val source = DataInputStream(input.buffered())
        val marker = ByteArray(magic.size).also { source.readFully(it) }
        require(marker.contentEquals(magic))
        val salt = ByteArray(SALT_SIZE).also { source.readFully(it) }
        return stream(password, salt).newDecryptingStream(source, marker + salt)
    }
}
