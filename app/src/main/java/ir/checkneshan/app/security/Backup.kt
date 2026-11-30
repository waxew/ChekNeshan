package ir.checkneshan.app.security

import ir.checkneshan.app.data.Bank
import ir.checkneshan.app.data.Cheque
import ir.checkneshan.app.data.ChequeBook
import ir.checkneshan.app.data.Leaf
import ir.checkneshan.app.data.LedgerSnapshot
import ir.checkneshan.app.data.ReminderDefaults
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object Backup {
    private val magic = "CKNBK01!".toByteArray(Charsets.US_ASCII)
    private const val rounds = 600_000
    private const val headerSize = 40
    private const val maximum = 20 * 1024 * 1024

    fun encode(snapshot: LedgerSnapshot, password: CharArray): ByteArray {
        require(password.size in 8..128)
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val nonce = ByteArray(12).also(SecureRandom()::nextBytes)
        val header = ByteBuffer.allocate(headerSize).put(magic).putInt(rounds).put(salt).put(nonce).array()
        val plain = snapshot.json().toString().toByteArray(Charsets.UTF_8)
        require(plain.size <= maximum - headerSize - 16)
        return try { header + crypt(Cipher.ENCRYPT_MODE, password, salt, nonce, header, plain) }
        finally { plain.fill(0) }
    }

    fun decode(input: InputStream, password: CharArray): LedgerSnapshot {
        require(password.size in 8..128)
        val data = boundedRead(input)
        require(data.size >= headerSize + 16)
        val header = data.copyOfRange(0, headerSize)
        val reader = ByteBuffer.wrap(header)
        require(ByteArray(8).also { reader.get(it) }.contentEquals(magic) && reader.int == rounds)
        val salt = ByteArray(16).also { reader.get(it) }
        val nonce = ByteArray(12).also { reader.get(it) }
        val plain = crypt(Cipher.DECRYPT_MODE, password, salt, nonce, header, data.copyOfRange(headerSize, data.size))
        return try { JSONObject(plain.toString(Charsets.UTF_8)).snapshot().also { it.validate() } }
        finally { plain.fill(0) }
    }

    private fun crypt(mode: Int, password: CharArray, salt: ByteArray, nonce: ByteArray, header: ByteArray, data: ByteArray): ByteArray {
        val key = digestPassword(password, salt, rounds)
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(header)
                doFinal(data)
            }
        } finally { key.fill(0) }
    }

    private fun boundedRead(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= maximum)
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun record(vararg pairs: Pair<String, Any?>): JSONObject =
        JSONObject().apply { pairs.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) } }

    private fun <T> rows(values: List<T>, map: (T) -> JSONObject) = JSONArray().apply { values.forEach { put(map(it)) } }
    private fun <T> JSONObject.readRows(name: String, map: (JSONObject) -> T): List<T> {
        val rows = getJSONArray(name)
        require(rows.length() <= 100_000)
        return List(rows.length()) { map(rows.getJSONObject(it)) }
    }

    private fun LedgerSnapshot.json() = record(
        "banks" to rows(banks) { record("id" to it.id, "name" to it.name, "normalized" to it.normalized, "enabled" to it.enabled) },
        "books" to rows(books) { record("id" to it.id, "bank" to it.bankId, "label" to it.label) },
        "leaves" to rows(leaves) { record("id" to it.id, "book" to it.bookId, "number" to it.number, "position" to it.position, "void" to it.voided) },
        "cheques" to rows(cheques) { cheque ->
            with(cheque) { record("id" to id, "direction" to direction, "guarantee" to guarantee, "status" to status,
                "amount" to amount, "due" to dueDay, "document" to documentDay, "bank" to bankId, "number" to number,
                "sayad" to sayad, "party" to party, "national" to nationalId, "phone" to phone, "notes" to notes,
                "leaf" to leafId, "alarm" to dueAlarm, "pre" to preDays, "minute" to alarmMinute, "follow" to followDay,
                "followMinute" to followMinute) }
        },
        "defaults" to record("alarm" to defaults.dueAlarm, "pre" to defaults.preDays, "minute" to defaults.minute)
    )

    private fun JSONObject.textOrNull(key: String) = if (isNull(key)) null else getString(key)
    private fun JSONObject.longOrNull(key: String) = if (isNull(key)) null else getLong(key)

    private fun JSONObject.snapshot(): LedgerSnapshot {
        val settings = getJSONObject("defaults")
        return LedgerSnapshot(
            readRows("banks") { Bank(it.getString("id"), it.getString("name"), it.getString("normalized"), it.getBoolean("enabled")) },
            readRows("books") { ChequeBook(it.getString("id"), it.getString("bank"), it.getString("label")) },
            readRows("leaves") { Leaf(it.getString("id"), it.getString("book"), it.getString("number"), it.getInt("position"), it.getBoolean("void")) },
            readRows("cheques") { row ->
                with(row) { Cheque(getString("id"), getString("direction"), getBoolean("guarantee"), getString("status"),
                    getLong("amount"), getLong("due"), longOrNull("document"), getString("bank"), getString("number"),
                    textOrNull("sayad"), getString("party"), getString("national"), getString("phone"), getString("notes"),
                    textOrNull("leaf"), getBoolean("alarm"), getInt("pre"), getInt("minute"), longOrNull("follow"),
                    if (isNull("followMinute")) null else getInt("followMinute")) }
            },
            ReminderDefaults(dueAlarm = settings.getBoolean("alarm"), preDays = settings.getInt("pre"), minute = settings.getInt("minute"))
        )
    }
}
