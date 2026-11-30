package ir.checkneshan.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import ir.checkneshan.app.security.Backup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** Opt-in two-device check. The runner transports the encrypted file between the two installs. */
class TransferAcceptanceTest {
    @Test fun transferBetweenDevices() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val role = InstrumentationRegistry.getArguments().getString("transferRole")
        assumeTrue(role == "export" || role == "restore")
        val context = instrumentation.targetContext
        val file = File(context.cacheDir, "acceptance-transfer.ckn")
        val db = Room.inMemoryDatabaseBuilder(context, LedgerDatabase::class.java).build()
        val ledger = LedgerRepository(db)
        val password = "Only-for-synthetic-acceptance-2026".toCharArray()
        try {
            if (role == "export") {
                ledger.dao.save(Bank("qa-bank", "بانک آزمون", "بانک آزمون"))
                ledger.addBook("qa-bank", "فروشگاه آزمایشی", listOf("000017", "000091"))
                val leaf = ledger.dao.allLeaves().first { it.number == "000017" }
                val cheque = Cheque(
                    "qa-payment", OUTGOING, true, PENDING, 1_234_500L, LocalDate.now().plusDays(4).toEpochDay(),
                    null, "qa-bank", leaf.number, "0000000000000017", "انتقال آزمایشی", "", "", "",
                    leaf.id, true, 2, 615, null, null
                )
                assertEquals(SaveResult.Saved, ledger.save(cheque, false))
                ledger.dao.save(ReminderDefaults(dueAlarm = true, preDays = 4, minute = 603))
                file.writeBytes(Backup.encode(ledger.snapshot(), password))
                assertTrue(file.length() > 56)
            } else {
                ledger.dao.save(Bank("old-bank", "قدیمی", "قدیمی"))
                val original = ledger.snapshot()
                assertTrue(runCatching { file.inputStream().use { Backup.decode(it, "Incorrect-test-pass".toCharArray()) } }.isFailure)
                assertEquals(original, ledger.snapshot())
                val verified = file.inputStream().use { Backup.decode(it, password) }
                assertEquals(1, verified.cheques.size)
                assertEquals(original, ledger.snapshot())
                ledger.restore(verified)
                val restored = ledger.snapshot()
                assertEquals(listOf("qa-bank"), restored.banks.map { it.id })
                val cheque = restored.cheques.single()
                assertEquals("qa-payment", cheque.id)
                assertEquals(1_234_500L, cheque.amount)
                assertEquals("0000000000000017", cheque.sayad)
                assertEquals(OUTGOING, cheque.direction)
                assertEquals(4, restored.defaults.preDays)
                assertEquals(603, restored.defaults.minute)
                assertEquals(listOf("000017", "000091"), restored.leaves.sortedBy { it.position }.map { it.number })
                val leaf = ledger.dao.leaf(requireNotNull(cheque.leafId))!!
                assertEquals("000017", leaf.number)
                assertEquals(restored.books.single().id, leaf.bookId)
                assertEquals(cheque.id, ledger.dao.attached(leaf.id)?.id)
                assertEquals(2, cheque.preDays)
                assertEquals(615, cheque.alarmMinute)
            }
        } finally {
            password.fill('\u0000')
            db.close()
        }
        Unit
    }
}
