package ir.checkneshan.app.data

import android.content.Context
import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import ir.checkneshan.app.calendar.PersianDate
import kotlinx.coroutines.flow.Flow
import java.math.BigInteger
import java.time.LocalDate
import java.util.UUID

@Entity(indices = [Index("normalized", unique = true)])
data class Bank(@PrimaryKey val id: String, val name: String, val normalized: String, val enabled: Boolean = true)

@Entity(foreignKeys = [ForeignKey(entity = Bank::class, parentColumns = ["id"], childColumns = ["bankId"])],
    indices = [Index("bankId")])
data class ChequeBook(@PrimaryKey val id: String, val bankId: String, val label: String)

@Entity(foreignKeys = [ForeignKey(entity = ChequeBook::class, parentColumns = ["id"], childColumns = ["bookId"])],
    indices = [Index(value = ["bookId", "number"], unique = true)])
data class Leaf(@PrimaryKey val id: String, val bookId: String, val number: String, val position: Int, val voided: Boolean = false)

@Entity(
    foreignKeys = [
        ForeignKey(entity = Bank::class, parentColumns = ["id"], childColumns = ["bankId"]),
        ForeignKey(entity = Leaf::class, parentColumns = ["id"], childColumns = ["leafId"])
    ],
    indices = [Index(value = ["leafId"], unique = true), Index(value = ["sayad"], unique = true),
        Index(value = ["bankId", "number"]), Index(value = ["status", "dueDay"])]
)
data class Cheque(
    @PrimaryKey val id: String, val direction: String, val guarantee: Boolean, val status: String,
    val amount: Long, val dueDay: Long, val documentDay: Long?, val bankId: String, val number: String,
    val sayad: String?, val party: String, val nationalId: String, val phone: String, val notes: String,
    val leafId: String?, val dueAlarm: Boolean, val preDays: Int, val alarmMinute: Int,
    val followDay: Long?, val followMinute: Int?
)

@Entity data class ReminderDefaults(@PrimaryKey val id: Int = 1, val dueAlarm: Boolean = true, val preDays: Int = 1, val minute: Int = 540, val generation: String = "")

@Entity data class AlarmReceipt(@PrimaryKey val event: String)

@Dao
interface LedgerDao {
    @Query("SELECT * FROM Bank ORDER BY name") fun banks(): Flow<List<Bank>>
    @Query("SELECT * FROM ChequeBook ORDER BY label") fun books(): Flow<List<ChequeBook>>
    @Query("SELECT * FROM Leaf ORDER BY position") fun leaves(): Flow<List<Leaf>>
    @Query("SELECT * FROM Cheque ORDER BY dueDay, id") fun cheques(): Flow<List<Cheque>>
    @Query("SELECT * FROM ReminderDefaults WHERE id=1") fun defaults(): Flow<ReminderDefaults?>
    @Query("SELECT * FROM Bank") suspend fun allBanks(): List<Bank>
    @Query("SELECT * FROM ChequeBook") suspend fun allBooks(): List<ChequeBook>
    @Query("SELECT * FROM Leaf") suspend fun allLeaves(): List<Leaf>
    @Query("SELECT * FROM Cheque") suspend fun allCheques(): List<Cheque>
    @Query("SELECT * FROM ReminderDefaults WHERE id=1") suspend fun currentDefaults(): ReminderDefaults?
    @Query("SELECT * FROM Cheque WHERE id=:id") suspend fun cheque(id: String): Cheque?
    @Query("SELECT * FROM Bank WHERE id=:id") suspend fun bank(id: String): Bank?
    @Query("SELECT * FROM Leaf WHERE id=:id") suspend fun leaf(id: String): Leaf?
    @Query("SELECT * FROM ChequeBook WHERE id=:id") suspend fun book(id: String): ChequeBook?
    @Query("SELECT * FROM Cheque WHERE leafId=:id LIMIT 1") suspend fun attached(id: String): Cheque?
    @Query("SELECT * FROM Cheque WHERE sayad=:sayad LIMIT 1") suspend fun bySayad(sayad: String): Cheque?
    @Query("SELECT * FROM Cheque WHERE bankId=:bankId AND number=:number AND id!=:id LIMIT 1")
    suspend fun matching(bankId: String, number: String, id: String): Cheque?
    @Upsert suspend fun save(value: Bank)
    @Upsert suspend fun save(value: Cheque)
    @Upsert suspend fun save(value: ReminderDefaults)
    @Update suspend fun update(value: Leaf)
    @Insert suspend fun insert(value: ChequeBook)
    @Insert suspend fun insertLeaves(values: List<Leaf>)
    @Insert suspend fun insertBanks(values: List<Bank>)
    @Insert suspend fun insertBooks(values: List<ChequeBook>)
    @Insert suspend fun insertCheques(values: List<Cheque>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun claim(value: AlarmReceipt): Long
    @Query("DELETE FROM Cheque WHERE id=:id") suspend fun deleteCheque(id: String)
    @Query("DELETE FROM Cheque") suspend fun clearCheques()
    @Query("DELETE FROM Leaf") suspend fun clearLeaves()
    @Query("DELETE FROM ChequeBook") suspend fun clearBooks()
    @Query("DELETE FROM Bank") suspend fun clearBanks()
    @Query("DELETE FROM AlarmReceipt") suspend fun clearReceipts()
}

@Database(entities = [Bank::class, ChequeBook::class, Leaf::class, Cheque::class, ReminderDefaults::class, AlarmReceipt::class],
    version = 1, exportSchema = true)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun dao(): LedgerDao

    companion object {
        fun open(context: Context): LedgerDatabase = Room.databaseBuilder(context, LedgerDatabase::class.java, "cheque-ledger.db")
            .addCallback(object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    listOf("ملی", "ملت", "تجارت", "صادرات", "سپه", "کشاورزی", "مسکن", "رفاه", "پارسیان", "پاسارگاد", "سامان", "اقتصاد نوین")
                        .forEachIndexed { index, name ->
                            db.execSQL("INSERT INTO Bank (id,name,normalized,enabled) VALUES (?,?,?,1)",
                                arrayOf("bank-$index", name, normalizedText(name)))
                        }
                }
            }).build()
    }
}

data class LedgerSnapshot(
    val banks: List<Bank>, val books: List<ChequeBook>, val leaves: List<Leaf>, val cheques: List<Cheque>,
    val defaults: ReminderDefaults
) {
    fun validate() {
        val banksById = banks.associateBy { it.id }
        val booksById = books.associateBy { it.id }
        val leavesById = leaves.associateBy { it.id }
        require(banks.size <= 500 && books.size <= 10_000 && leaves.size <= 100_000 && cheques.size <= 100_000)
        require(banksById.size == banks.size && booksById.size == books.size && leavesById.size == leaves.size)
        require(cheques.map { it.id }.distinct().size == cheques.size)
        require(banks.map { it.normalized }.distinct().size == banks.size)
        require(leaves.map { it.bookId to it.number }.distinct().size == leaves.size)
        require(cheques.mapNotNull { it.sayad }.distinct().size == cheques.count { it.sayad != null })
        require(cheques.mapNotNull { it.leafId }.distinct().size == cheques.count { it.leafId != null })
        banks.forEach { require(it.id.validId() && it.name.isNotBlank() && it.name.length <= 80 && it.normalized == normalizedText(it.name)) }
        books.forEach { require(it.id.validId() && it.bankId in banksById && it.label.isNotBlank() && it.label.length <= 100) }
        leaves.forEach { require(it.id.validId() && it.bookId in booksById && it.number.validNumber() && it.position in 0..100_000) }
        require(defaults.id == 1 && defaults.preDays in 0..30 && defaults.minute in 0..1439)
        cheques.forEach { cheque ->
            cheque.validate()
            require(cheque.bankId in banksById)
            cheque.leafId?.let { id ->
                val leaf = requireNotNull(leavesById[id])
                require(!leaf.voided && leaf.number == cheque.number && booksById[leaf.bookId]?.bankId == cheque.bankId)
            }
        }
    }
}

class LedgerRepository(private val db: LedgerDatabase, private val changed: () -> Unit = {}) {
    val dao get() = db.dao()

    suspend fun save(cheque: Cheque, acceptDuplicate: Boolean): SaveResult = db.withTransaction {
        cheque.validate()
        val previous = dao.cheque(cheque.id)
        val bank = dao.bank(cheque.bankId)
        require(bank != null && (bank.enabled || previous?.bankId == bank.id))
        cheque.sayad?.let {
            val match = dao.bySayad(it)
            if (match != null && match.id != cheque.id) return@withTransaction SaveResult.Duplicate(match.id, true)
        }
        if (!acceptDuplicate && cheque.sayad == null &&
            !(previous != null && previous.sayad == null && previous.bankId == cheque.bankId && previous.number == cheque.number)) {
            val match = dao.matching(cheque.bankId, cheque.number, cheque.id)
            if (match != null) return@withTransaction SaveResult.Duplicate(match.id, false)
        }
        cheque.leafId?.let { id ->
            val leaf = requireNotNull(dao.leaf(id))
            val linked = dao.attached(id)
            require(!leaf.voided && (linked == null || linked.id == cheque.id))
            require(leaf.number == cheque.number && dao.book(leaf.bookId)?.bankId == cheque.bankId)
        }
        dao.save(cheque)
        SaveResult.Saved
    }.also { if (it == SaveResult.Saved) changed() }

    suspend fun setStatus(id: String, status: String) {
        db.withTransaction {
            val old = requireNotNull(dao.cheque(id))
            val next = if (status == RETURNED) old.copy(status = status) else old.copy(status = status, followDay = null, followMinute = null)
            next.validate()
            dao.save(next)
        }
        changed()
    }

    suspend fun follow(id: String, day: Long?, minute: Int?) {
        db.withTransaction {
            val old = requireNotNull(dao.cheque(id))
            require(old.status == RETURNED)
            if (day != null && minute != null) {
                require(LocalDate.ofEpochDay(day).atStartOfDay().plusMinutes(minute.toLong()).isAfter(java.time.LocalDateTime.now()))
            }
            val next = old.copy(followDay = day, followMinute = minute)
            next.validate()
            dao.save(next)
        }
        changed()
    }

    suspend fun delete(id: String) { dao.deleteCheque(id); changed() }

    suspend fun addBook(bankId: String, label: String, numbers: List<String>) {
        require(label.isNotBlank() && label.length <= 100 && numbers.size in 1..1000)
        require(numbers.all { it.validNumber() } && numbers.distinct().size == numbers.size)
        db.withTransaction {
            require(dao.bank(bankId)?.enabled == true)
            val id = newId()
            dao.insert(ChequeBook(id, bankId, label.trim()))
            dao.insertLeaves(numbers.mapIndexed { index, number -> Leaf(newId(), id, number, index) })
        }
    }

    suspend fun voidLeaf(id: String) = db.withTransaction {
        val leaf = requireNotNull(dao.leaf(id))
        require(!leaf.voided && dao.attached(id) == null)
        dao.update(leaf.copy(voided = true))
    }

    suspend fun addBank(name: String) {
        require(name.isNotBlank() && name.length <= 80)
        val normalized = normalizedText(name)
        db.withTransaction {
            val existing = dao.allBanks().firstOrNull { it.normalized == normalized }
            if (existing != null) {
                require(!existing.enabled)
                dao.save(existing.copy(enabled = true))
            } else dao.save(Bank(newId(), name.trim(), normalized))
        }
    }

    suspend fun setBankEnabled(id: String, value: Boolean) {
        db.withTransaction { dao.save(requireNotNull(dao.bank(id)).copy(enabled = value)) }
    }

    suspend fun snapshot(): LedgerSnapshot = db.withTransaction {
        LedgerSnapshot(dao.allBanks(), dao.allBooks(), dao.allLeaves(), dao.allCheques(), dao.currentDefaults() ?: ReminderDefaults())
    }

    suspend fun restore(snapshot: LedgerSnapshot) {
        snapshot.validate()
        db.withTransaction {
            dao.clearCheques(); dao.clearLeaves(); dao.clearBooks(); dao.clearBanks(); dao.clearReceipts()
            dao.insertBanks(snapshot.banks); dao.insertBooks(snapshot.books); dao.insertLeaves(snapshot.leaves)
            dao.insertCheques(snapshot.cheques); dao.save(snapshot.defaults.copy(generation = newId()))
        }
        changed()
    }
}

sealed interface SaveResult {
    data object Saved : SaveResult
    data class Duplicate(val id: String, val sayad: Boolean) : SaveResult
}

const val INCOMING = "incoming"
const val OUTGOING = "outgoing"
const val PENDING = "pending"
const val RETURNED = "returned"
val statusNames = linkedMapOf(PENDING to "در انتظار", RETURNED to "برگشتی", "paid" to "پاس‌شده",
    "returnedToParty" to "مستردشده", "spent" to "خرج‌شده", "void" to "باطله")

val Cheque.active: Boolean get() = status == PENDING || status == RETURNED

fun Cheque.validate() {
    require(id.validId() && bankId.validId())
    require(direction == INCOMING || direction == OUTGOING)
    require(status in statusNames && (status != "spent" || direction == INCOMING))
    require(amount > 0 && dueDay.validDay() && (documentDay == null || documentDay.validDay()))
    require(number.validNumber() && party.isNotBlank() && party.length <= 120)
    require(sayad == null || (sayad.length == 16 && sayad.all { it in '0'..'9' }))
    require(nationalId.isEmpty() || (nationalId.length == 10 && nationalId.all { it in '0'..'9' }))
    require(phone.length <= 40 && notes.length <= 1000)
    require(leafId == null || (direction == OUTGOING && leafId.validId()))
    require(preDays in 0..30 && alarmMinute in 0..1439)
    require((followDay == null) == (followMinute == null))
    require(followDay == null || (status == RETURNED && followDay.validDay() && followMinute in 0..1439))
}

private fun String.validId() = length in 1..80 && all { it.isLetterOrDigit() || it == '-' }
private fun String.validNumber() = length in 1..40 && all { it in '0'..'9' }
private fun Long.validDay() = this in MIN_DAY..MAX_DAY
private val MIN_DAY = LocalDate.of(1800, 1, 1).toEpochDay()
private val MAX_DAY = LocalDate.of(2300, 12, 31).toEpochDay()

fun newId(): String = UUID.randomUUID().toString()
fun digits(text: String): String = text.map {
    when (it) { in '۰'..'۹' -> '0' + (it - '۰'); in '٠'..'٩' -> '0' + (it - '٠'); else -> it }
}.joinToString("")
fun normalizedText(text: String): String =
    digits(text).replace('ي', 'ی').replace('ك', 'ک').replace('\u200C', ' ').trim().replace(Regex("\\s+"), " ")
fun dateText(day: Long): String = PersianDate.from(LocalDate.ofEpochDay(day)).display()
fun readDay(text: String): Long {
    val fields = digits(text).trim().split('/')
    require(fields.size == 3)
    return PersianDate(fields[0].toInt(), fields[1].toInt(), fields[2].toInt()).toLocalDate().toEpochDay().also { require(it.validDay()) }
}
fun readTime(text: String): Int {
    val fields = digits(text).trim().split(':')
    require(fields.size == 2)
    val hour = fields[0].toInt()
    val minute = fields[1].toInt()
    require(hour in 0..23 && minute in 0..59)
    return hour * 60 + minute
}
fun timeText(minute: Int): String = "%02d:%02d".format(java.util.Locale.ROOT, minute / 60, minute % 60)
fun money(value: BigInteger): String = java.text.NumberFormat.getIntegerInstance(java.util.Locale("fa", "IR")).format(value) + " تومان"
fun money(value: Long): String = money(BigInteger.valueOf(value))
fun total(values: Iterable<Cheque>): BigInteger = values.fold(BigInteger.ZERO) { acc, item -> acc + BigInteger.valueOf(item.amount) }

data class AverageRow(val day: Long, val amount: Long)
fun average(rows: List<AverageRow>): Pair<Long, BigInteger> {
    require(rows.size >= 2 && rows.all { it.amount > 0 && it.day.validDay() })
    val base = rows.minOf { it.day }
    val sum = rows.fold(BigInteger.ZERO) { acc, row -> acc + BigInteger.valueOf(row.amount) }
    val weighted = rows.fold(BigInteger.ZERO) { acc, row ->
        acc + BigInteger.valueOf(row.amount) * BigInteger.valueOf(row.day - base)
    }
    val (days, remainder) = weighted.divideAndRemainder(sum)
    // The weighted offset lies between zero and the largest input date offset.
    return (base + days.toLong() + if (remainder.shiftLeft(1) >= sum) 1L else 0L) to sum
}
