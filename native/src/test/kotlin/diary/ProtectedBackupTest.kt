package diary

import java.io.*
import org.junit.Assert.*
import org.junit.Test

class ProtectedBackupTest {
    @Test fun roundTripRejectsWrongPasswordDamageTruncationAndTrailingBytes() {
        val data = ByteArray(150_000) { (it % 251).toByte() }
        val password = "test-only চা 261".toCharArray()
        fun encode(): ByteArray {
            val sink = ByteArrayOutputStream()
            ProtectedBackup.encrypt(sink,password).use { it.write(data) }
            return sink.toByteArray()
        }
        fun read(bytes: ByteArray, pass: CharArray = password) =
            ProtectedBackup.decrypt(bytes.inputStream(),pass).use { it.readBytes() }
        val bytes = encode()
        assertArrayEquals(data,read(bytes))
        assertFalse(bytes.contentEquals(encode()))
        assertThrows(Exception::class.java) { read(bytes,"incorrect password".toCharArray()) }
        for (i in listOf(0,10,70000,bytes.lastIndex)) {
            val changed = bytes.copyOf()
            changed[i] = (changed[i].toInt() xor 1).toByte()
            assertThrows(Exception::class.java) { read(changed) }
        }
        assertThrows(Exception::class.java) { read(bytes.copyOf(bytes.size-1)) }
        assertThrows(Exception::class.java) { read(bytes + 0.toByte()) }
    }
}
