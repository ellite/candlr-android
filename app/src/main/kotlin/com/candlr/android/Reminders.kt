package com.candlr.android

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.content.BroadcastReceiver
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.candlr.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.time.*
import java.util.concurrent.TimeUnit

fun reminderScope(context: Context): String {
    val preferences=context.getSharedPreferences("preferences",0)
    return if(preferences.getString("mode","")=="remote") preferences.getString("account","")!! else "local"
}
/** Next moment the chosen reminder time arrives, in the zone the reminders use. */
fun nextReminderMillis(context: Context): Long {
    val prefs=context.getSharedPreferences("preferences",0)
    val scope=reminderScope(context)
    val remote=prefs.getString("mode","")=="remote"
    val zoneName=if(remote) prefs.getString("config",null)?.let {runCatching {json.parseToJsonElement(it).jsonObject["timezone"]?.jsonPrimitive?.content}.getOrNull()} else prefs.getString("timezone",null)
    val zone=runCatching {ZoneId.of(zoneName ?: ZoneId.systemDefault().id)}.getOrDefault(ZoneId.systemDefault())
    val time=runCatching {LocalTime.parse(prefs.getString("device_time_$scope","09:00"))}.getOrDefault(LocalTime.of(9,0))
    val now=ZonedDateTime.now(zone)
    var at=now.toLocalDate().atTime(time).atZone(zone)
    if(!at.isAfter(now)) at=at.plusDays(1)
    return at.toInstant().toEpochMilli()
}
/** WorkManager alone only runs every 15 minutes or later, so an alarm wakes the check when the time arrives. */
fun scheduleReminderAlarm(context: Context) {
    val prefs=context.getSharedPreferences("preferences",0)
    val alarms=context.getSystemService(AlarmManager::class.java)
    val pending=PendingIntent.getBroadcast(context,7001,Intent(context,ReminderReceiver::class.java).setAction("com.candlr.android.REMINDER_ALARM"),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    if(prefs.getString("mode",null)==null || !prefs.getBoolean("device_reminders_"+reminderScope(context),false)) { alarms.cancel(pending); return }
    val at=nextReminderMillis(context)
    if(Build.VERSION.SDK_INT<31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending)
    else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending)
}
class ReminderReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WorkManager.getInstance(context).enqueueUniqueWork("candlr-reminders-now",ExistingWorkPolicy.REPLACE,OneTimeWorkRequestBuilder<ReminderWorker>().build())
        scheduleReminderAlarm(context)
    }
}
fun scheduleReminders(context: Context) {
    scheduleReminderAlarm(context)
    WorkManager.getInstance(context).enqueueUniquePeriodicWork("candlr-reminders",ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<ReminderWorker>(15,TimeUnit.MINUTES).build())
    WorkManager.getInstance(context).enqueueUniqueWork("candlr-reminders-now",ExistingWorkPolicy.REPLACE,OneTimeWorkRequestBuilder<ReminderWorker>().build())
}
/** Tells the user about a card another person shared, once per share, from the periodic background check. */
private fun notifyShares(context: Context, api: Api, scope: String) {
    I18n.ensure(context)
    val shares=try { api.call("/card-shares").jsonArray } catch(e: ApiError) { return } catch(e: java.io.IOException) { return }
    val journal=context.getSharedPreferences("share_deliveries",0)
    val manager=context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel("shares",tr("Shared cards"),NotificationManager.IMPORTANCE_DEFAULT))
    val current=shares.map {it.jsonObject}
    current.forEach {share->
        val id=share["id"]!!.jsonPrimitive.int
        val key="$scope:$id"
        if(journal.contains(key)) return@forEach
        val intent=Intent(context,MainActivity::class.java).putExtra("open_shares",true).putExtra("scope",scope).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending=PendingIntent.getActivity(context,key.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification=NotificationCompat.Builder(context,"shares").setSmallIcon(R.drawable.ic_stat_candlr)
            .setContentTitle(share["name"]!!.jsonPrimitive.content)
            .setContentText(trf("From {name}","name" to share["sender_username"]!!.jsonPrimitive.content))
            .setContentIntent(pending).setAutoCancel(true).build()
        manager.notify(("share:"+key).hashCode(),notification)
        journal.edit().putLong(key,System.currentTimeMillis()).commit()
    }
    // Forget shares that were accepted or declined so the record stays small.
    val live=current.map {"$scope:"+it["id"]!!.jsonPrimitive.int}.toSet()
    journal.edit().also {edit->journal.all.keys.filter {it.startsWith("$scope:") && it !in live}.forEach {edit.remove(it)}}.apply()
}
class ReminderWorker(context: Context, params: WorkerParameters): CoroutineWorker(context,params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context=applicationContext
        val prefs=context.getSharedPreferences("preferences",0)
        val scope=reminderScope(context)
        val wantReminders=prefs.getBoolean("device_reminders_$scope",false)
        val wantShares=prefs.getString("mode",null)=="remote" && prefs.getBoolean("device_shares_$scope",true)
        if(prefs.getString("mode",null)==null || (!wantReminders && !wantShares)) return@withContext Result.success()
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return@withContext Result.success()
        try {
            var config=prefs.getString("config",null)?.let {json.parseToJsonElement(it).jsonObject}
            val remote=prefs.getString("mode",null)=="remote"
            val api=if(remote) Api(prefs.getString("server","")!!,Vault(context)) else null
            if(api!=null && (api.identity==null || accountScope(prefs.getString("server","")!!,api.identity!!)!=scope)) return@withContext Result.success()
            val store=Store(context,api,scope)
            if(api!=null) {
                try {
                    api.call("/auth/refresh","POST")
                    config=api.call("/client/config").jsonObject
                    store.refresh()
                } catch(e: Exception) {
                    // A revoked session must stop device reminders too. A temporary
                    // network failure leaves the last confirmed snapshot available.
                    if(e is ApiError && e.status==401) return@withContext Result.success()
                }
            }
            if(wantShares && api!=null) notifyShares(context,api,scope)
            if(!wantReminders) return@withContext Result.success()
            val zone=if(remote) config?.get("timezone")?.jsonPrimitive?.content ?: "UTC" else prefs.getString("timezone",ZoneId.systemDefault().id)!!
            val now=ZonedDateTime.now(runCatching {ZoneId.of(zone)}.getOrDefault(ZoneId.of("UTC")))
            val time=LocalTime.parse(prefs.getString("device_time_$scope","09:00"))
            if(now.toLocalTime()<time) return@withContext Result.success()
            val manager=context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("reminders",run { I18n.ensure(context); tr("Event reminders") },NotificationManager.IMPORTANCE_DEFAULT))
            val journal=context.getSharedPreferences("deliveries",0)
            store.snapshot.people.forEach {person->person.events.filter {it.notify && Calendar.occurs(it,now.toLocalDate())}.forEach {event->
                val key="$scope:${event.id}:${now.toLocalDate()}"
                synchronized(deliveryLock) {
                    if(!journal.contains(key)) {
                        val intent=Intent(context,MainActivity::class.java).putExtra("person_id",person.id).putExtra("scope",scope).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        val id=key.hashCode()
                        val pending=PendingIntent.getActivity(context,id,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                        val notification=NotificationCompat.Builder(context,"reminders").setSmallIcon(R.drawable.ic_stat_candlr)
                            .setContentTitle("${person.name} · ${event.type.name}").setContentText(milestoneText(event,now.toLocalDate()).ifEmpty {tr("Today")})
                            .setContentIntent(pending).setAutoCancel(true).build()
                        manager.notify(id,notification)
                        journal.edit().putLong(key,System.currentTimeMillis()).commit()
                    }
                }
            }}
            val cutoff=System.currentTimeMillis()-TimeUnit.DAYS.toMillis(45)
            journal.edit().also {edit->journal.all.filterValues {(it as? Long ?: 0)<cutoff}.keys.forEach {edit.remove(it)}}.apply()
            Result.success()
        } catch(e: Exception) { Result.retry() }
    }
    companion object {private val deliveryLock=Any()}
}
