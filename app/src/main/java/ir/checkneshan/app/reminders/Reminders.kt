package ir.checkneshan.app.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.room.withTransaction
import ir.checkneshan.app.CheckNeshanApplication
import ir.checkneshan.app.MainActivity
import ir.checkneshan.app.R
import ir.checkneshan.app.data.AlarmReceipt
import ir.checkneshan.app.data.Cheque
import ir.checkneshan.app.data.LedgerDatabase
import ir.checkneshan.app.data.PENDING
import ir.checkneshan.app.data.RETURNED
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

private const val CHANNEL = "cheque-deadlines"
private const val TRIAGE = "CheckNeshanReminder"
private const val ACTION_DELIVER = "ir.checkneshan.app.DELIVER_REMINDER"
const val EXTRA_CHEQUE = "cheque_id"

internal data class ReminderEvent(val id: String, val kind: String, val deadline: Long, val generation: String) {
    val slot get() = "$id/$kind"
    val tag get() = "$slot/$deadline/$generation"
}

internal fun reminderEvents(cheque: Cheque, zone: ZoneId, generation: String): List<ReminderEvent> {
    fun event(kind: String, day: Long, minute: Int): ReminderEvent {
        val time = LocalDate.ofEpochDay(day).atStartOfDay().plusMinutes(minute.toLong())
        return ReminderEvent(cheque.id, kind, time.atZone(zone).toInstant().toEpochMilli(), generation)
    }
    return buildList {
        if (cheque.status == PENDING) {
            if (cheque.dueAlarm) add(event("due", cheque.dueDay, cheque.alarmMinute))
            if (cheque.preDays > 0) add(event("before", cheque.dueDay - cheque.preDays, cheque.alarmMinute))
        } else if (cheque.status == RETURNED && cheque.followDay != null && cheque.followMinute != null) {
            add(event("follow", cheque.followDay, cheque.followMinute))
        }
    }
}

class Reminders(private val context: Context, private val db: LedgerDatabase) {
    private val lock = Mutex()
    private val alarms get() = context.getSystemService(AlarmManager::class.java)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val registry get() = context.getSharedPreferences("system_alarms", Context.MODE_PRIVATE)

    fun channel() { notifications.createNotificationChannel(NotificationChannel(CHANNEL, "یادآوری چک‌ها", NotificationManager.IMPORTANCE_HIGH)) }
    fun exact(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
    fun enabled(): Boolean =
        (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            notifications.areNotificationsEnabled() && notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    @SuppressLint("ScheduleExactAlarm")
    suspend fun sync(force: Boolean = false) = lock.withLock {
        channel()
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val (generation, cheques) = db.withTransaction { (db.dao().currentDefaults()?.generation ?: "") to db.dao().allCheques() }
        val desired = cheques.flatMap { reminderEvents(it, zone, generation) }.associateBy { it.slot }
        val next = desired.values.filter { it.deadline > now }.sortedBy { it.deadline }.take(200).associateBy { it.slot }
        val exact = exact()
        val enabled = enabled()
        val existing = registry.all.mapNotNull { (slot, value) -> (value as? String)?.let { slot to it } }.toMap()
        val edit = registry.edit()
        for ((slot, tagged) in existing) {
            val event = desired[slot]
            val matches = enabled && event != null && tagged == "${event.tag}/$exact"
            val preservedLate = !force && event != null && event.deadline <= now
            if (!matches || (slot !in next && !preservedLate)) {
                val pieces = slot.split('/', limit = 2)
                if (pieces.size == 2) {
                    pending(pieces[0], pieces[1], null)?.let { alarms.cancel(it); it.cancel() }
                }
                notifications.cancel(slot, 1)
                edit.remove(slot)
            }
        }
        if (enabled) for (event in next.values) {
            if (event.deadline <= now || (!force && existing[event.slot] == "${event.tag}/$exact")) continue
            val operation = requireNotNull(pending(event.id, event.kind, event))
            try {
                if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.deadline, operation)
                else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.deadline, operation)
                edit.putString(event.slot, "${event.tag}/$exact")
                Log.i(TRIAGE, "Scheduled kind=${event.kind} due=${event.deadline} exact=$exact")
            } catch (_: SecurityException) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.deadline, operation)
                edit.putString(event.slot, "${event.tag}/false")
            }
        }
        edit.commit()
    }

    private fun pending(id: String, kind: String, event: ReminderEvent?): PendingIntent? {
        val uri = Uri.Builder().scheme("checkneshan-reminder").authority("alarm").appendPath(id).appendPath(kind).build()
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_DELIVER).setData(uri)
        if (event != null) intent.putExtra("deadline", event.deadline).putExtra("generation", event.generation)
        return PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or if (event == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT)
    }

    suspend fun deliver(intent: Intent) = lock.withLock {
        val parts = intent.data?.pathSegments ?: return@withLock
        if (parts.size != 2 || !enabled()) return@withLock
        val deadline = intent.getLongExtra("deadline", 0)
        val generation = intent.getStringExtra("generation") ?: return@withLock
        if (deadline <= 0 || deadline > System.currentTimeMillis()) return@withLock
        val event = ReminderEvent(parts[0], parts[1], deadline, generation)
        val claimed = db.withTransaction {
            val current = db.dao().cheque(event.id) ?: return@withTransaction false
            if (generation != (db.dao().currentDefaults()?.generation ?: "")) return@withTransaction false
            if (event !in reminderEvents(current, ZoneId.systemDefault(), generation)) return@withTransaction false
            db.dao().claim(AlarmReceipt(event.tag)) != -1L
        }
        if (!claimed) return@withLock
        channel()
        val open = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
            .setData(Uri.Builder().scheme("checkneshan").authority("cheque").appendPath(event.id).build())
            .putExtra(EXTRA_CHEQUE, event.id)
        val content = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder).setContentTitle("چک‌نشان")
            .setContentText("زمان پیگیری یک چک رسیده است.").setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(content).setAutoCancel(true).setOnlyAlertOnce(true).build()
        notifications.notify(event.slot, 1, notification)
        Log.i(TRIAGE, "Delivered kind=${event.kind} due=$deadline actual=${System.currentTimeMillis()}")
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as CheckNeshanApplication
        val result = goAsync()
        app.background.launch {
            try {
                if (intent.action == ACTION_DELIVER) {
                    app.reminders.deliver(intent)
                    app.reminders.sync()
                }
                else {
                    Log.i(TRIAGE, "Resync action=${intent.action}")
                    app.reminders.sync(force = true)
                }
            } catch (exception: Exception) {
                Log.w(TRIAGE, "Reminder unavailable: " + exception.javaClass.simpleName)
            } finally { result.finish() }
        }
    }
}
