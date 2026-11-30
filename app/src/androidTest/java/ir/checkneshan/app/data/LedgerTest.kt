package ir.checkneshan.app.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import ir.checkneshan.app.security.Backup
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.math.BigInteger
import java.time.LocalDate

class LedgerTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, LedgerDatabase::class.java
    ).build()
    private val repository = LedgerRepository(db)
    private val day = LocalDate.of(2026, 12, 1).toEpochDay()

    @After fun close() = db.close()

    @Test fun attachmentArchiveAndDeleteAreConsistent() = runBlocking {
        addBank()
        repository.addBook("bank-a", "دسته آزمایشی", listOf("001", "009"))
        val leaf = repository.dao.allLeaves().first { it.number == "001" }
        val cheque = record(leafId = leaf.id, number = leaf.number, direction = OUTGOING)
        assertEquals(SaveResult.Saved, repository.save(cheque, false))
        assertEquals(cheque.id, repository.dao.attached(leaf.id)?.id)
        repository.setStatus(cheque.id, RETURNED)
        repository.follow(cheque.id, LocalDate.now().plusDays(2).toEpochDay(), 540)
        val returned = repository.dao.cheque(cheque.id)!!
        assertEquals(day, returned.dueDay)
        assertTrue(returned.active)
        assertNotNull(returned.followDay)
        repository.setStatus(cheque.id, "void")
        assertFalse(repository.dao.cheque(cheque.id)!!.active)
        assertNull(repository.dao.cheque(cheque.id)!!.followDay)
        assertEquals(cheque.id, repository.dao.attached(leaf.id)?.id)
        repository.delete(cheque.id)
        assertNull(repository.dao.attached(leaf.id))
        assertNotNull(repository.dao.leaf(leaf.id))
        Unit
    }

    @Test fun duplicateRulesCoverArchiveAndConfirmation() = runBlocking {
        addBank()
        val sayadi = record(sayad = "0123456789012345")
        assertEquals(SaveResult.Saved, repository.save(sayadi, false))
        repository.setStatus(sayadi.id, "paid")
        assertEquals(SaveResult.Duplicate(sayadi.id, true),
            repository.save(sayadi.copy(id = newId()), true))
        val normal = record(number = "456")
        assertEquals(SaveResult.Saved, repository.save(normal, false))
        val other = normal.copy(id = newId(), amount = 80)
        assertEquals(SaveResult.Duplicate(normal.id, false), repository.save(other, false))
        assertEquals(SaveResult.Saved, repository.save(other, true))
        assertEquals(SaveResult.Saved, repository.save(other.copy(amount = 160), false))
        Unit
    }

    @Test fun encryptedBackupRoundTripAndBadFilesPreserveData() = runBlocking {
        addBank()
        repository.addBook("bank-a", "دفتر", listOf("002"))
        val leaf = repository.dao.allLeaves().first()
        val cheque = record(leafId = leaf.id, number = leaf.number, direction = OUTGOING)
        repository.save(cheque, false)
        repository.dao.save(ReminderDefaults(preDays = 4, minute = 450))
        val before = repository.snapshot()
        val key = "Synthetic-Pass-123".toCharArray()
        val bytes = Backup.encode(before, key)
        assertTrue(runCatching { Backup.decode(bytes.inputStream(), "Wrong-password".toCharArray()) }.isFailure)
        val tampered = bytes.copyOf().apply { this[lastIndex] = (last().toInt() xor 1).toByte() }
        assertTrue(runCatching { Backup.decode(tampered.inputStream(), key) }.isFailure)
        assertEquals(before, repository.snapshot())
        val restored = Backup.decode(bytes.inputStream(), key)
        assertEquals(before, restored)
        repository.delete(cheque.id)
        repository.restore(restored)
        val now = repository.snapshot()
        assertEquals(before.cheques, now.cheques)
        assertEquals(before.leaves, now.leaves)
        assertEquals(before.defaults.preDays, now.defaults.preDays)
        assertNotEquals(before.defaults.generation, now.defaults.generation)
        assertTrue(runCatching { repository.restore(restored.copy(leaves = emptyList())) }.isFailure)
        assertEquals(now, repository.snapshot())
        Unit
    }

    @Test fun weightedDateUsesWholeDaysAndDoesNotOverflow() {
        assertEquals((day + 3) to BigInteger.valueOf(4000),
            average(listOf(AverageRow(day, 1000), AverageRow(day + 4, 3000))))
        assertEquals((day + 1) to BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(2L)),
            average(listOf(AverageRow(day, Long.MAX_VALUE), AverageRow(day + 1, Long.MAX_VALUE))))
    }

    private suspend fun addBank() { repository.dao.save(Bank("bank-a", "بانک آزمون", "بانک آزمون")) }
    private fun record(leafId: String? = null, number: String = "123", direction: String = INCOMING, sayad: String? = null) =
        Cheque(newId(), direction, false, PENDING, 4000, day, null, "bank-a", number, sayad, "طرف آزمایشی", "", "",
            "", leafId, true, 1, 540, null, null)
}
