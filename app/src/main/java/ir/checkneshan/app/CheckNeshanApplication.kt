package ir.checkneshan.app

import android.app.Application
import ir.checkneshan.app.data.LedgerDatabase
import ir.checkneshan.app.data.LedgerRepository
import ir.checkneshan.app.reminders.Reminders
import ir.checkneshan.app.security.AppLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CheckNeshanApplication : Application() {
    private val coldStart = java.util.concurrent.atomic.AtomicBoolean(true)
    val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database by lazy { LedgerDatabase.open(this) }
    val reminders by lazy { Reminders(this, database) }
    val ledger by lazy { LedgerRepository(database) { refreshAlarms() } }
    val appLock by lazy { AppLock(this) }

    fun refreshAlarms() {
        background.launch {
            try {
                reminders.sync(force = coldStart.getAndSet(false))
            } catch (exception: Exception) {
                android.util.Log.w("CheckNeshanReminder", "Alarm synchronization failed: " + exception.javaClass.simpleName)
            }
        }
    }
}
