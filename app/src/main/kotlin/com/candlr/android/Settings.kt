@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.candlr.android

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asImageBitmap
import com.candlr.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

private class Field(key: String,label: String,initial: String="",secret: Boolean=false,options: List<String> = emptyList()) {
    val key=key;val label=label;val initial=initial;val secret=secret;val options=options
}
private class Form(title: String,fields: List<Field>,save: (Map<String,String>)->Unit) {
    val title=title;val fields=fields;val save=save
}
@Composable fun Settings(model: AppModel) {
    val context=LocalContext.current
    var page by model::settingsPage
    var form by remember {mutableStateOf<Form?>(null)}
    var confirmation by remember {mutableStateOf<Triple<String,String,()->Unit>?>(null)}
    var sharing by remember {mutableStateOf(false)}
    var enrollment by remember {mutableStateOf<JsonObject?>(null)}
    var result by remember {mutableStateOf<String?>(null)}
    var payload by remember {mutableStateOf<JsonElement>(JsonNull)}
    var revision by remember {mutableIntStateOf(0)}
    var exportData by remember {mutableStateOf<ByteArray?>(null)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {granted->
        model.preferences.edit().putBoolean("device_reminders_"+reminderScope(context),granted).apply()
        if(granted) scheduleReminders(context) else result="Allow notifications in Android Settings to receive reminders."
    }
    val sharePermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {granted->
        model.preferences.edit().putBoolean("device_shares_"+reminderScope(context),granted).apply()
        if(granted) scheduleReminders(context) else result="Allow notifications in Android Settings to receive reminders."
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if(uri!=null && exportData!=null) model.run { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri,"wt")!!.use {it.write(exportData!!)} }; result="Export saved" }
    }
    val exportCsv=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {uri->if(uri!=null && exportData!=null) model.run {withContext(Dispatchers.IO) {context.contentResolver.openOutputStream(uri,"wt")!!.use {it.write(exportData!!)}};result="Export saved"}}
    val exportIcs=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) {uri->if(uri!=null && exportData!=null) model.run {withContext(Dispatchers.IO) {context.contentResolver.openOutputStream(uri,"wt")!!.use {it.write(exportData!!)}};result="Export saved"}}
    val importPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) confirmation=Triple("Import events?","Dates from this file will be merged into your calendar. Existing cards will be kept.") {
            model.run {
                val bytes=withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use {readLimited(it,2*1024*1024)} }
                require(bytes.size<=2*1024*1024) {"File is too large (2 MB max)"}
                if(model.connected) {
                    val name=context.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use {c-> if(c.moveToFirst()) c.getString(0) else "import.json"} ?: "import.json"
                    val boundary="candlr-${java.util.UUID.randomUUID()}"
                    val safe=name.replace("\"","").replace("\r","").replace("\n","")
                    val body="--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$safe\"\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray()+bytes+"\r\n--$boundary--\r\n".toByteArray()
                    val answer=Json.parseToJsonElement(withContext(Dispatchers.IO) { model.store!!.api!!.request("/data/import","POST",body,"multipart/form-data; boundary=$boundary").toString(Charsets.UTF_8) }).jsonObject
                    fun count(key: String)=answer[key]!!.jsonPrimitive.int
                    result=trf("{people} cards created, {events} dates added, {skipped} duplicates skipped, {invalid} invalid rows.","people" to count("people_created"),"events" to count("events_added"),"skipped" to count("events_skipped"),"invalid" to count("invalid_rows"))+"\n"+answer["errors"]!!.jsonArray.joinToString("\n") { it.jsonPrimitive.content }
                    withContext(Dispatchers.IO) {model.store!!.refresh()}
                } else {
                    val summary=withContext(Dispatchers.IO) { Transfers.merge(model.store!!.snapshot,bytes.toString(Charsets.UTF_8)) }
                    withContext(Dispatchers.IO) {model.store!!.commit(summary.snapshot)}
                    result=trf("{people} cards created, {events} dates added, {skipped} duplicates skipped, {invalid} invalid rows.","people" to summary.people,"events" to summary.events,"skipped" to summary.skipped,"invalid" to summary.invalid)+"\n"+summary.errors.joinToString("\n")
                }
            }
        }
    }
    fun share(text: String) { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {type="text/plain";putExtra(Intent.EXTRA_TEXT,text)},"Share")) }
    fun load(path: String) { model.run {payload=model.api(path)} }
    fun action(title: String, fields: List<Field>, path: String, method: String="POST", custom: ((Map<String,String>)->JsonElement)?=null) {
        form=Form(title,fields) { values -> model.run {
            val response=model.api(path,method,custom?.invoke(values) ?: buildJsonObject {values.forEach {(k,v)->put(k,v)}})
            if(response is JsonObject && response["recovery_codes"]!=null) result=response["recovery_codes"]!!.jsonArray.joinToString("\n") {it.jsonPrimitive.content}
            else result="Saved"
            form=null; revision++
        } }
    }
    LaunchedEffect(page,revision) {
        payload=JsonNull
        if(model.connected) when(page) {
            "Notifications"->load("/notifications/channels")
            "CardDAV"->load("/carddav")
            "Sharing"->load("/shares")
            "Calendar feed"->load("/calendar/feed")
            "Connected devices"->load("/client/sessions")
            "Users"->load("/settings/users")
            "Two-factor authentication"->load("/auth/2fa")
        }
    }
    val wide=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=720
    val shown=if(wide && page.isEmpty()) "Appearance" else page
    val body: @Composable ColumnScope.(String)->Unit = { p ->
        when(p) {
            "" -> {
                Panel {
                    PanelRow(if(model.connected) model.user?.get("username")?.jsonPrimitive?.content ?: "Connected" else "Standalone",if(model.connected) R.drawable.ic_cloud else R.drawable.ic_device,detail=if(model.connected) model.base else "Your calendar is stored on this device",key="Connection") {page="Connection"}
                }
                Panel {
                    PanelRow("Appearance",R.drawable.ic_theme) {page="Appearance"}
                    PanelRow("Event types",R.drawable.ic_category) {page="Event types"}
                    PanelRow("Notifications",R.drawable.ic_notifications) {page="Notifications"}
                    PanelRow("Import and export",R.drawable.ic_download) {page="Import and export"}
                }
                if(model.connected) {
                    Panel {
                        PanelRow("Shared with me",R.drawable.ic_upload,detail=if(model.incomingCount>0) trf("{n} waiting","n" to model.incomingCount) else null) {page="Shared with me"}
                        PanelRow("Account",R.drawable.ic_household) {page="Account"}
                        PanelRow("Two-factor authentication",R.drawable.ic_admin) {page="Two-factor authentication"}
                        PanelRow("Connected devices",R.drawable.ic_device) {page="Connected devices"}
                        PanelRow("Custom headers",R.drawable.ic_cloud) {page="Custom headers"}
                        if(model.user?.get("is_admin")?.jsonPrimitive?.boolean==true) PanelRow("Users",R.drawable.ic_household) {page="Users"}
                    }
                    Panel {
                        PanelRow("CardDAV",R.drawable.ic_cloud) {page="CardDAV"}
                        PanelRow("Calendar feed",R.drawable.ic_calendar) {page="Calendar feed"}
                        PanelRow("Sharing",R.drawable.ic_upload) {page="Sharing"}
                    }
                }
                Panel {
                    PanelRow("About",R.drawable.ic_info) {page="About"}
                }
            }
            "Appearance" -> AppearancePage(model)
            "Connection" -> {
                Panel { PanelRow(if(model.connected) model.base else "Standalone, this device only",if(model.connected) R.drawable.ic_cloud else R.drawable.ic_device,detail="Mode") }
                if(model.connected) {
                    FilledTonalButton(onClick={confirmation=Triple("Sign out?","Your server calendar will stay on the server. Your standalone calendar will be kept.") {model.disconnect()}},modifier=Modifier.fillMaxWidth()) { Text("Sign out") }
                    Text("Signing out keeps the server address and custom headers, so you can sign in again quickly.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton(onClick={confirmation=Triple("Change server?","You are signed out on this device and asked for another server address. Your server calendar stays on the server.") {model.changeServerFromSettings()}},modifier=Modifier.fillMaxWidth()) { Text("Change server") }
                } else {
                    FilledTonalButton(onClick={model.setupConnection()},modifier=Modifier.fillMaxWidth()) { Text("Connect to a server") }
                    Text("Your calendar on this device is kept when you connect, and is there again when you disconnect.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(modifier=Modifier.fillMaxWidth(),danger=true,onClick={confirmation=Triple("Reset the app?",
                    if(model.connected) "The app forgets your server and sign-in, deletes everything on this device, including the standalone calendar kept only here, and you choose again how to use it. Nothing changes on the server."
                    else "Everything on this device (cards, dates, photos and settings) will be permanently deleted, and you choose again how to use the app. Export your data first if you want to keep it. To connect to a server without losing it, use \"Connect to a server\" instead.") {model.resetApp()}},
                    ) { Text("Reset app") }
            }
            "Custom headers" -> HeadersPage(model)
            "Shared with me" -> SharedWithMePage(model)
            "Event types" -> {
                if(model.snapshot.types.isNotEmpty()) Panel {
                    model.snapshot.types.forEachIndexed { index,type ->
                        if(index>0) HorizontalDivider(Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.outlineVariant)
                        var menu by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().heightIn(min=64.dp).padding(start=16.dp,end=4.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical=8.dp)) {
                                Text(type.name,style=MaterialTheme.typography.bodyLarge)
                                Text(everyUnit(type.interval,type.unit)+if(type.isDefault) " · "+tr("Built in") else "",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick={form=typeForm(type,model) {form=null}}) { Icon(painterResource(R.drawable.ic_edit),trf("Edit {name}","name" to type.name),Modifier.size(20.dp),tint=MaterialTheme.colorScheme.primary) }
                            Box {
                                IconButton(onClick={menu=true}) { Icon(painterResource(R.drawable.ic_more),trf("More for {name}","name" to type.name)) }
                                DropdownMenu(menu,{menu=false},shape=MaterialTheme.shapes.large) {
                                    if(index>0) DropdownMenuItem(text={Text("Move up")},onClick={menu=false;model.run {withContext(Dispatchers.IO) { val list=model.snapshot.types.toMutableList(); list.add(index-1,list.removeAt(index)); model.store!!.reorder(list) }}})
                                    if(index<model.snapshot.types.lastIndex) DropdownMenuItem(text={Text("Move down")},onClick={menu=false;model.run {withContext(Dispatchers.IO) { val list=model.snapshot.types.toMutableList(); list.add(index+1,list.removeAt(index)); model.store!!.reorder(list) }}})
                                    if(!type.isDefault) DropdownMenuItem(text={Text("Delete",color=MaterialTheme.colorScheme.error)},onClick={menu=false;confirmation=Triple(trf("Delete {name}?","name" to type.name),"All dates using this type will be deleted.") {model.run {withContext(Dispatchers.IO) {model.store!!.deleteType(type.id)}}}})
                                }
                            }
                        }
                    }
                }
                FilledTonalButton(onClick={form=typeForm(EventType(0,""),model) {form=null}},shapes=ButtonDefaults.shapes(),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) {Icon(painterResource(R.drawable.ic_add),null,Modifier.size(ButtonDefaults.IconSize));Text("Add event type",Modifier.padding(start=ButtonDefaults.IconSpacing))}
            }
            "Notifications" -> {
                val deviceKey="device_time_"+reminderScope(context)
                SectionLabel(if(model.connected) "Server reminders" else "Reminders")
                Panel {
                    PanelRow(if(model.connected) "Reminder time" else "Daily reminder time",R.drawable.ic_notifications,
                        detail=if(model.connected) "When your server sends the day's reminders" else model.preferences.getString(deviceKey,"09:00")) {
                        if(model.connected) model.run {
                            val time=model.api("/notifications/preferences").jsonObject["notify_time"]!!.jsonPrimitive.content
                            action("Server reminder time",listOf(Field("notify_time","Time (HH:MM)",time)),"/notifications/preferences","PUT")
                        } else {
                            form=Form("Reminder time",listOf(Field("notify_time","Time (HH:MM)",model.preferences.getString(deviceKey,"09:00")!!))) {values->model.run {
                                java.time.LocalTime.parse(values["notify_time"]!!);model.preferences.edit().putString(deviceKey,values["notify_time"]).apply();scheduleReminders(context);form=null
                            }}
                        }
                    }
                }
                if(model.connected && payload is JsonArray) {
                    SectionLabel("Server channels")
                    val channels=payload.jsonArray.map {it.jsonObject}.filter {it["channel"]!!.jsonPrimitive.content!="webpush"}
                    Panel {
                        channels.forEachIndexed { index,obj ->
                            val name=obj["channel"]!!.jsonPrimitive.content; val enabled=obj["enabled"]!!.jsonPrimitive.boolean
                            val cfg=obj["config"]!!.jsonObject
                            var menu by remember {mutableStateOf(false)}
                            val configure={
                                val fields=channelFields(name).map {(key,label)->Field(key,label,cfg[key]?.jsonPrimitive?.content ?: "",key.contains("token") || key.contains("key") || key=="password")}
                                if(fields.isEmpty()) {
                                    if(!enabled) confirmation=Triple("Turn on email reminders?",trf("Reminders will be emailed to {email}, using your server's mail settings.","email" to (model.user?.get("email")?.jsonPrimitive?.content ?: ""))) {
                                        model.run {model.api("/notifications/channels/$name","PUT",buildJsonObject {put("enabled",true);put("config",cfg)});revision++}
                                    }
                                } else form=Form(trf("Configure {name}","name" to name),fields) { values->model.run {
                                    model.api("/notifications/channels/$name","PUT",buildJsonObject {put("enabled",true);put("config",buildJsonObject {values.forEach {(k,v)->put(k,v)}})})
                                    form=null;revision++
                                }}
                            }
                            if(index>0) HorizontalDivider(Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().then(Modifier.clickable(onClick=configure)).heightIn(min=64.dp).padding(start=16.dp,end=if(enabled) 4.dp else 16.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                                Icon(painterResource(R.drawable.ic_notifications),null,tint=if(enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                                Column(Modifier.weight(1f).padding(vertical=8.dp)) {
                                    Text(name.replaceFirstChar {it.titlecase()},style=MaterialTheme.typography.bodyLarge)
                                    Text(if(enabled) "Enabled" else "Not enabled",style=MaterialTheme.typography.bodySmall,color=if(enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if(enabled) Box {
                                    IconButton(onClick={menu=true}) { Icon(painterResource(R.drawable.ic_more),trf("More for {name}","name" to name)) }
                                    DropdownMenu(menu,{menu=false},shape=MaterialTheme.shapes.large) {
                                        if(channelFields(name).isNotEmpty()) DropdownMenuItem(text={Text("Edit")},onClick={menu=false;configure()})
                                        DropdownMenuItem(text={Text("Test")},onClick={menu=false;model.run {model.api("/notifications/channels/$name/test","POST");result="Test notification sent"}})
                                        DropdownMenuItem(text={Text("Disable",color=MaterialTheme.colorScheme.error)},onClick={menu=false;model.run {model.api("/notifications/channels/$name","PUT",buildJsonObject {put("enabled",false);put("config",cfg)});revision++}})
                                    }
                                } else Text("Set up",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                SectionLabel("This device")
                var enabled by remember {mutableStateOf(model.preferences.getBoolean("device_reminders_"+reminderScope(context),false))}
                Panel {
                    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Device reminders",style=MaterialTheme.typography.bodyLarge)
                            Text(if(model.connected) "In addition to your server channels." else "Notify on this phone on the day.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(enabled,{checked->
                            enabled=checked
                            if(checked && android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            else {model.preferences.edit().putBoolean("device_reminders_"+reminderScope(context),checked).apply();scheduleReminders(context)}
                        })
                    }
                    if(model.connected) {
                        var shares by remember {mutableStateOf(model.preferences.getBoolean("device_shares_"+reminderScope(context),true))}
                        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Shared cards",style=MaterialTheme.typography.bodyLarge)
                                Text("Notify when someone shares a card with you.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(shares,{checked->
                                shares=checked
                                if(checked && android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) sharePermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                else {model.preferences.edit().putBoolean("device_shares_"+reminderScope(context),checked).apply();scheduleReminders(context)}
                            })
                        }
                    }
                    if(model.connected) PanelRow("Device reminder time",detail=model.preferences.getString(deviceKey,"09:00")) {
                        form=Form("Device reminder time",listOf(Field("time","Time (HH:MM)",model.preferences.getString(deviceKey,"09:00")!!))) {values->model.run {
                            java.time.LocalTime.parse(values["time"]!!);model.preferences.edit().putString(deviceKey,values["time"]).apply();scheduleReminders(context);form=null
                        }}
                    }
                }
                Text("Android may delay reminders to save battery. Device reminders use your last synced calendar.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            "Import and export" -> {
                SectionLabel("Import")
                val outline=MaterialTheme.colorScheme.outline
                Surface(onClick={importPicker.launch(arrayOf("*/*"))},shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer,modifier=Modifier.fillMaxWidth().drawBehind {
                    drawRoundRect(outline,style=androidx.compose.ui.graphics.drawscope.Stroke(width=2.dp.toPx(),pathEffect=androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(14f,12f))),cornerRadius=androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()))
                }) {
                    Column(Modifier.fillMaxWidth().padding(vertical=28.dp,horizontal=20.dp),horizontalAlignment=androidx.compose.ui.Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Surface(shape=androidx.compose.foundation.shape.CircleShape,color=MaterialTheme.colorScheme.tertiaryContainer) {
                            Icon(painterResource(R.drawable.ic_upload),null,Modifier.padding(14.dp).size(24.dp),tint=MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                        Text("Choose a file",style=MaterialTheme.typography.titleMedium)
                        Text("CSV, JSON or vCard, up to 2 MB",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("Import merges new dates into existing cards. Photos are not included.",Modifier.padding(horizontal=4.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                SectionLabel("Export")
                Panel {
                    PanelRow("Export JSON",R.drawable.ic_download,detail="Everything, ready to import again") {model.run {
                        exportData=withContext(Dispatchers.IO) {model.store!!.api?.request("/data/export?format=json") ?: Transfers.export(model.snapshot).toByteArray()}
                        export.launch("candlr-export-${model.today}.json")
                    }}
                    PanelRow("Export CSV",R.drawable.ic_download,detail="For spreadsheets") {model.run {
                        exportData=withContext(Dispatchers.IO) {model.store!!.api?.request("/data/export?format=csv") ?: Transfers.csv(model.snapshot).toByteArray()}
                        exportCsv.launch("candlr-export-${model.today}.csv")
                    }}
                    PanelRow("Export calendar (.ics)",R.drawable.ic_calendar,detail="For other calendar apps") {model.run {exportData=withContext(Dispatchers.IO) {ICalendar.export(model.snapshot).toByteArray()};exportIcs.launch("candlr-calendar.ics")}}
                }
                SectionLabel("Danger zone")
                Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer,modifier=Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Text("All cards and their dates will be removed. This cannot be undone.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick={ confirmation=Triple("Delete all cards?","All cards and their dates will be removed. This cannot be undone.") {
                            if(model.connected) {
                                val fields=if(model.user?.get("has_password")?.jsonPrimitive?.boolean==true) listOf(Field("password","Password",secret=true)) else emptyList()
                                form=Form("Delete all cards",fields) {values->model.run {model.api("/people","DELETE",buildJsonObject {values.forEach {(k,v)->put(k,v)}});withContext(Dispatchers.IO) {model.store!!.refresh()};form=null}}
                            } else model.delete(model.snapshot.people.map {it.id}.toSet())
                        } },Modifier.fillMaxWidth().heightIn(min=52.dp),danger=true) {Text("Delete all cards")}
                    }
                }
            }
            "Account" -> {
                val accountName=model.user?.get("username")?.jsonPrimitive?.content ?: ""
                Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(16.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                        Surface(shape=androidx.compose.foundation.shape.CircleShape,color=MaterialTheme.colorScheme.primaryContainer) {
                            Box(Modifier.size(52.dp),contentAlignment=androidx.compose.ui.Alignment.Center) { Text(accountName.take(1).uppercase(),style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.onPrimaryContainer) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(accountName,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(model.user?.get("email")?.jsonPrimitive?.content ?: "",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        if(model.user?.get("is_admin")?.jsonPrimitive?.boolean==true) Pill(tr("Admin"),true)
                    }
                }
                SectionLabel("Language")
                val languages=listOf("en","de","es","fr","it","pt-PT")
                Choice(model.user?.get("language")?.jsonPrimitive?.content ?: "en",languages,{ language->model.run {model.api("/settings/language","PUT",buildJsonObject {put("language",language)});model.setLanguage(language);result="Account language saved";context.findActivity()?.recreate()} },labels=languages.associateWith {languageName(it)})
                Spacer(Modifier.height(12.dp))
                if(model.user?.get("has_password")?.jsonPrimitive?.boolean==true) SettingButton("Change password") {action("Change password",listOf(Field("current_password","Current password",secret=true),Field("new_password","New password",secret=true)),"/auth/change-password")}
                SettingButton("Delete account",danger=true) {
                    val fields=if(model.user?.get("has_password")?.jsonPrimitive?.boolean==true) listOf(Field("password","Password",secret=true)) else emptyList()
                    confirmation=Triple("Delete your account?","Your account, cards, photos and notification configuration will be permanently deleted.") {
                        form=Form("Delete account",fields) {values->model.run {model.api("/auth/me","DELETE",buildJsonObject {values.forEach {(k,v)->put(k,v)}});model.localSignOut();form=null}}
                    }
                }
            }
            "Two-factor authentication" -> {
                val enabled=(payload as? JsonObject)?.get("enabled")?.jsonPrimitive?.boolean ?: false
                StatusCard(R.drawable.ic_admin,"Two-factor authentication",if(enabled) "Asks for a code from your authenticator app when you sign in." else "Add a second step when you sign in.",enabled)
                if(model.user?.get("has_password")?.jsonPrimitive?.boolean!=true) Text("Manage two-factor authentication through your SSO provider.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                else if(enabled) {
                    val fields=listOf(Field("password","Password",secret=true),Field("code","Authenticator or recovery code"))
                    SettingButton("Regenerate recovery codes") {action("Regenerate recovery codes",fields,"/auth/2fa/recovery-codes")}
                    SettingButton("Disable two-factor authentication",danger=true) {action("Disable two-factor authentication",fields,"/auth/2fa/disable")}
                } else SettingButton("Set up two-factor authentication") {
                    form=Form("Verify your password",listOf(Field("password","Password",secret=true))) {values-> model.run {
                        enrollment=model.api("/auth/2fa/setup","POST",buildJsonObject {put("password",values["password"]!!)}).jsonObject
                        form=null
                    }}
                }
            }
            "CardDAV" -> {
                val obj=payload as? JsonObject
                StatusCard(R.drawable.ic_cloud,"CardDAV",obj?.get("url")?.jsonPrimitive?.content ?: "No address book connected",obj!=null,"Connected","Not connected")
                obj?.get("last_error")?.takeIf {it!=JsonNull}?.let { Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.errorContainer) { Text(it.jsonPrimitive.content,Modifier.padding(16.dp),color=MaterialTheme.colorScheme.onErrorContainer,style=MaterialTheme.typography.bodyMedium) } }
                SettingButton(if(obj==null) "Connect address book" else "Edit connection") {
                    action("CardDAV",listOf(Field("url","Address book URL",obj?.get("url")?.jsonPrimitive?.content ?: ""),Field("username","Username",obj?.get("username")?.jsonPrimitive?.content ?: ""),Field("password","Password (leave blank to keep saved)",secret=true)),"/carddav","PUT") { values->buildJsonObject {values.forEach {(k,v)->if(k!="password" || v.isNotEmpty()) put(k,v)}} }
                }
                if(obj!=null) {
                    var deleteCards by remember {mutableStateOf(false)}
                    Row {Checkbox(deleteCards,{deleteCards=it});Text("Delete synced cards on disconnect",Modifier.padding(top=12.dp))}
                    SettingButton("Sync now") {model.run {payload=model.api("/carddav/sync","POST");withContext(Dispatchers.IO) {model.store!!.refresh()};result="Sync completed"}}
                    SettingButton("Disconnect",danger=true) {confirmation=Triple("Disconnect CardDAV?",if(deleteCards) "Synced cards will be deleted." else "Your synced cards will be kept as ordinary cards.") {model.run {model.api("/carddav?delete_cards=$deleteCards","DELETE");withContext(Dispatchers.IO) {model.store!!.refresh()};revision++}}}
                }
            }
            "Calendar feed" -> {
                val token=(payload as? JsonObject)?.get("token")?.takeIf {it!=JsonNull}?.jsonPrimitive?.content
                StatusCard(R.drawable.ic_rss,"Calendar feed",if(token!=null) "Your calendar, for any app that reads iCalendar links." else "Subscribe to your calendar from another app.",token!=null)
                if(token!=null) {
                    Text("Your subscription link is private. Anyone with it can read your calendar.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    SettingButton("Share subscription link") {share(model.base+"/api/calendar/feed/$token.ics")}
                    OutlinedButton(onClick={confirmation=Triple("Create a new feed link?","Existing subscriptions will stop working if a link already exists.") {model.run {payload=model.api("/calendar/feed","POST")}}},modifier=Modifier.fillMaxWidth()) {Text("Rotate feed link")}
                    SettingButton("Disable feed",danger=true) {confirmation=Triple("Disable feed?","Existing calendar subscriptions will stop working.") {model.run {payload=model.api("/calendar/feed","DELETE")}}}
                } else SettingButton("Enable feed") {confirmation=Triple("Create a new feed link?","Existing subscriptions will stop working if a link already exists.") {model.run {payload=model.api("/calendar/feed","POST")}}}
            }
            "Sharing" -> {
                Text("Read-only web links to calendars of the dates you choose. Anyone with a link can view it without signing in.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                val shared=(payload as? JsonArray).orEmpty()
                if(shared.isEmpty()) Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.primaryContainer) {
                    Text("No shared calendars yet.",Modifier.fillMaxWidth().padding(20.dp),color=MaterialTheme.colorScheme.onPrimaryContainer)
                }
                if(shared.isNotEmpty()) Panel {
                    shared.forEachIndexed { index,entry ->
                        val obj=entry.jsonObject
                        val link=model.base+"/shared/"+obj["token"]!!.jsonPrimitive.content
                        var menu by remember {mutableStateOf(false)}
                        if(index>0) HorizontalDivider(Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth().clickable {share(link)}.heightIn(min=68.dp).padding(start=16.dp,end=4.dp,top=8.dp,bottom=8.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                            Surface(shape=androidx.compose.foundation.shape.CircleShape,color=MaterialTheme.colorScheme.primaryContainer) {
                                Box(Modifier.size(40.dp),contentAlignment=androidx.compose.ui.Alignment.Center) { Icon(painterResource(R.drawable.ic_link),null,tint=MaterialTheme.colorScheme.onPrimaryContainer) }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(obj["name"]!!.jsonPrimitive.content,style=MaterialTheme.typography.bodyLarge,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text("Tap to share the link",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                            }
                            Box {
                                IconButton(onClick={menu=true}) { Icon(painterResource(R.drawable.ic_more),trf("More for {name}","name" to obj["name"]!!.jsonPrimitive.content)) }
                                DropdownMenu(menu,{menu=false},shape=MaterialTheme.shapes.large) {
                                    DropdownMenuItem(text={Text("Share link")},onClick={menu=false;share(link)})
                                    DropdownMenuItem(text={Text("Delete",color=MaterialTheme.colorScheme.error)},onClick={menu=false;confirmation=Triple("Delete shared calendar?","Anyone using this link will lose access.") {model.run {model.api("/shares/"+obj["id"]!!.jsonPrimitive.int,"DELETE");revision++}}})
                                }
                            }
                        }
                    }
                }
                SettingButton("Create shared calendar") {sharing=true}
            }
            "Connected devices" -> {
                Text("Devices and browsers signed in to your account. Sign out any you no longer use.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                (payload as? JsonArray).orEmpty().sortedByDescending { it.jsonObject["current"]!!.jsonPrimitive.boolean }.forEach { entry->
                    val obj=entry.jsonObject; val current=obj["current"]!!.jsonPrimitive.boolean
                    Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                                Surface(shape=androidx.compose.foundation.shape.CircleShape,color=MaterialTheme.colorScheme.primaryContainer) {
                                    Box(Modifier.size(44.dp),contentAlignment=androidx.compose.ui.Alignment.Center) { Icon(painterResource(R.drawable.ic_device),null,tint=MaterialTheme.colorScheme.onPrimaryContainer) }
                                }
                                Text(obj["device_name"]!!.jsonPrimitive.content,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                if(current) Surface(shape=androidx.compose.foundation.shape.CircleShape,color=MaterialTheme.colorScheme.primaryContainer) { Text("This device",Modifier.padding(horizontal=10.dp,vertical=3.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onPrimaryContainer) }
                            }
                            OutlinedButton(onClick={confirmation=Triple("Sign out device?","This device will need to sign in again.") {model.run {model.api("/client/sessions/"+obj["id"]!!.jsonPrimitive.content,"DELETE");if(current) model.localSignOut() else revision++}}},shapes=ButtonDefaults.shapes(),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),
                                danger=true) {Text("Sign out device")}
                        }
                    }
                }
            }
            "Users" -> {
                SettingButton("Create user") {action("Create user",listOf(Field("username","Username"),Field("email","Email"),Field("password","Password",secret=true)),"/settings/users")}
                if(payload is JsonArray) Panel {
                    payload.jsonArray.forEachIndexed { index,entry -> val obj=entry.jsonObject
                        val name=obj["username"]!!.jsonPrimitive.content
                        val admin=obj["is_admin"]!!.jsonPrimitive.boolean
                        val me=obj["id"]==model.user?.get("id")
                        val id=obj["id"]!!.jsonPrimitive.int
                        var menu by remember {mutableStateOf(false)}
                        if(index>0) HorizontalDivider(Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth().heightIn(min=68.dp).padding(start=16.dp,end=if(me) 16.dp else 4.dp,top=8.dp,bottom=8.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                            Surface(shape=androidx.compose.foundation.shape.CircleShape,color=MaterialTheme.colorScheme.primaryContainer) {
                                Box(Modifier.size(40.dp),contentAlignment=androidx.compose.ui.Alignment.Center) { Text(name.take(1).uppercase(),style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.onPrimaryContainer) }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(name,style=MaterialTheme.typography.bodyLarge,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(obj["email"]?.jsonPrimitive?.content.orEmpty(),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                            if(admin) Pill(tr("Admin"),true)
                            if(me) Pill(tr("You"),false)
                            if(!me) Box {
                                IconButton(onClick={menu=true}) { Icon(painterResource(R.drawable.ic_more),trf("More for {name}","name" to name)) }
                                DropdownMenu(menu,{menu=false},shape=MaterialTheme.shapes.large) {
                                    DropdownMenuItem(text={Text(if(admin) "Remove admin" else "Make admin")},onClick={menu=false;confirmation=Triple(if(admin) "Remove administrator?" else "Make administrator?","Change permissions for this user?") {model.run {model.api("/settings/users/$id","PUT",buildJsonObject {put("is_admin",!admin)});revision++}}})
                                    DropdownMenuItem(text={Text("Delete",color=MaterialTheme.colorScheme.error)},onClick={menu=false;confirmation=Triple("Delete user?","All their cards, dates and photos will be removed.") {model.run {model.api("/settings/users/$id","DELETE");revision++}}})
                                }
                            }
                        }
                    }
                }
            }
            "About" -> AboutPage { page="Cake stack" }
            "Cake stack" -> { androidx.activity.compose.BackHandler { page="About" }; CakeStackGame(Modifier.weight(1f)) }
        }
    }
    CompositionLocalProvider(LocalSettingsPage provides (if(wide) shown else "")) {
        if(wide) Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(380.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) { body(""); Spacer(Modifier.height(24.dp)) }
            VerticalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.weight(1f).fillMaxHeight().then(if(shown=="Cake stack") Modifier else Modifier.verticalScroll(rememberScrollState())).padding(horizontal=28.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                if(shown!="Cake stack") Text(shown,style=MaterialTheme.typography.headlineSmall)
                body(shown)
                if(shown!="Cake stack") Spacer(Modifier.height(24.dp))
            }
        } else Column(Modifier.fillMaxSize().then(if(page=="Cake stack") Modifier else Modifier.verticalScroll(rememberScrollState())).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            if(page.isNotEmpty()) androidx.activity.compose.BackHandler { page="" }
            body(page)
            if(page!="Cake stack") Spacer(Modifier.height(24.dp))
        }
    }
    if(sharing) ShareDialog(model.snapshot.types,model.busy,{sharing=false}) {name,ids,photos,ages,addresses->model.run {
        model.api("/shares","POST",buildJsonObject {put("name",name);put("event_type_ids",JsonArray(ids.map(::JsonPrimitive)));put("show_photos",photos);put("show_ages",ages);put("show_addresses",addresses)})
        sharing=false;revision++
    }}
    enrollment?.let {data->
        AlertDialog(onDismissRequest={enrollment=null},title={Text("Set up two-factor authentication")},text={Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Scan this code in your authenticator app, or enter the secret below.")
            val bytes=remember(data) {android.util.Base64.decode(data["qr_code"]!!.jsonPrimitive.content.substringAfter(','),android.util.Base64.DEFAULT)}
            val bitmap=remember(bytes) {android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size)}
            androidx.compose.foundation.Image(bitmap.asImageBitmap(),"Authenticator QR code",Modifier.fillMaxWidth().height(220.dp))
            androidx.compose.foundation.text.selection.SelectionContainer {Text(data["secret"]!!.jsonPrimitive.content)}
        }},confirmButton={Button(onClick={enrollment=null;action("Enable two-factor authentication",listOf(Field("code","Authenticator code")),"/auth/2fa/enable")}) {Text("Continue")}},dismissButton={TextButton(onClick={enrollment=null}) {Text("Cancel")}})
    }
    confirmation?.let {(title,message,action)->Confirm(title,message,{confirmation=null},if(title=="Reset the app?") "Erase and reset" else "Confirm") {confirmation=null;action()}}
    form?.let {f->FormDialog(f,{form=null},model.busy)}
    result?.let {text->AlertDialog(onDismissRequest={result=null},title={Text("Candlr")},text={androidx.compose.foundation.text.selection.SelectionContainer {Text(text)}},confirmButton={Button(onClick={result=null}) {Text("Done")}})}
}
@Composable private fun SettingButton(label: String, danger: Boolean=false, click: ()->Unit) {
    if(danger) OutlinedButton(onClick=click,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),danger=true) {Text(label)}
    else FilledTonalButton(onClick=click,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) {Text(label)}
}
private fun typeForm(type: EventType, model: AppModel, done: ()->Unit) = Form(if(type.id==0) "Add event type" else "Edit event type",listOf(Field("name","Name",type.name),Field("interval","Repeat every",type.interval.toString()),Field("unit","Unit",type.unit,options=listOf("day","week","month","year")))) { values->
    model.run {withContext(Dispatchers.IO) {model.store!!.saveType(type.copy(name=values["name"]!!.trim(),interval=values["interval"]!!.toInt(),unit=values["unit"]!!.trim()))};done()}
}
@Composable private fun FormDialog(form: Form, cancel: ()->Unit, busy: Boolean) {
    val values=remember(form) {mutableStateMapOf<String,String>().apply {form.fields.forEach {put(it.key,it.initial)}}}
    AlertDialog(onDismissRequest={if(!busy) cancel()},title={Text(form.title)},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {form.fields.forEach {field->
        if(field.options.isNotEmpty()) {Text(field.label);Choice(values[field.key] ?: "",field.options,{values[field.key]=it})}
        else if(field.secret) SecretField(values[field.key] ?: "",{values[field.key]=it},label={Text(field.label)})
        else SoftField(values[field.key] ?: "",{values[field.key]=it},label={Text(field.label)},singleLine=true)
    }}},confirmButton={Button(onClick={form.save(values.toMap())},enabled=!busy) {Text("Save")}},dismissButton={TextButton(onClick=cancel,enabled=!busy) {Text("Cancel")}})
}
private fun channelFields(channel: String): List<Pair<String,String>> = when(channel) {
    "ntfy"->listOf("server" to "Server (optional)","topic" to "Topic","access_token" to "Access token (optional)")
    "discord"->listOf("webhook_url" to "Webhook URL")
    "telegram"->listOf("bot_token" to "Bot token","chat_id" to "Chat ID")
    "pushover"->listOf("user_key" to "User key","api_token" to "API token")
    "gotify"->listOf("server" to "Server URL","app_token" to "Application token","priority" to "Priority (optional)")
    else->emptyList()
}

@Composable private fun ShareDialog(types: List<EventType>,busy: Boolean,cancel: ()->Unit,save: (String,Set<Int>,Boolean,Boolean,Boolean)->Unit) {
    var name by remember {mutableStateOf("")};var selected by remember {mutableStateOf(types.map {it.id}.toSet())}
    var photos by remember {mutableStateOf(false)};var ages by remember {mutableStateOf(false)};var addresses by remember {mutableStateOf(false)}
    AlertDialog(onDismissRequest={if(!busy) cancel()},title={Text("Share calendar")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        SoftField(name,{name=it},label={Text("Name")},singleLine=true)
        Text("Event types")
        types.forEach {type->FilterChip(selected=type.id in selected,onClick={selected=if(type.id in selected) selected-type.id else selected+type.id},label={Text(type.name)})}
        Row {Switch(photos,{photos=it});Text("Show photos",Modifier.padding(12.dp))}
        Row {Switch(ages,{ages=it});Text("Show ages",Modifier.padding(12.dp))}
        Row {Switch(addresses,{addresses=it});Text("Show addresses",Modifier.padding(12.dp))}
    }},confirmButton={Button(onClick={save(name.trim(),selected,photos,ages,addresses)},enabled=name.isNotBlank() && selected.isNotEmpty() && !busy) {Text("Create")}},dismissButton={TextButton(onClick=cancel,enabled=!busy) {Text("Cancel")}})
}

fun languageName(code: String): String =
    java.util.Locale.forLanguageTag(code).let {l->l.getDisplayName(l).replaceFirstChar {c->c.titlecase(l)}}
@Composable private fun SectionLabel(text: String) { Text(text,Modifier.padding(start=4.dp,top=4.dp),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary) }
