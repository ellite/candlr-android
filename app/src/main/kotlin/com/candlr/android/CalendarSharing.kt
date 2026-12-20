@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.candlr.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.candlr.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

private fun copy(context: Context, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Candlr",text))
}
private fun send(context: Context, text: String) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type="text/plain"; putExtra(Intent.EXTRA_TEXT,text) },"Share"))
}

@Composable private fun ExportButton(model: AppModel) {
    val context=LocalContext.current
    var data by remember { mutableStateOf<ByteArray?>(null) }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        if(uri!=null && data!=null) model.run { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri,"wt")!!.use { it.write(data!!) } }; model.error="Calendar saved" }
    }
    Button(onClick={ model.run { data=withContext(Dispatchers.IO) { ICalendar.export(model.snapshot).toByteArray() }; launcher.launch("candlr-calendar.ics") } },shapes=ButtonDefaults.shapes(),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text("Export calendar (.ics)") }
}

@Composable private fun SheetColumn(title: String, close: ()->Unit, content: @Composable ColumnScope.()->Unit) {
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),containerColor=MaterialTheme.colorScheme.surface) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                IconButton(onClick=close) { Icon(painterResource(R.drawable.ic_close),tr("Close")) }
            }
            content()
        }
    }
}

@Composable private fun LinkField(url: String) {
    val context=LocalContext.current
    SoftField(url,{},Modifier.fillMaxWidth(),readOnly=true,singleLine=true,
        trailingIcon={ TextButton(onClick={ copy(context,url) }) { Text("Copy") } })
}

@Composable private fun SwitchRow(label: String, checked: Boolean, change: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) { Text(label,Modifier.weight(1f)); Switch(checked,change) }
}

@Composable fun ShareSheet(model: AppModel, close: ()->Unit) {
    val context=LocalContext.current
    SheetColumn("Share calendar",close) {
        if(!model.connected) {
            Text("A shareable web link needs a Candlr server. Export your calendar as a file to share it instead.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            ExportButton(model)
            return@SheetColumn
        }
        var name by remember { mutableStateOf("") }
        var selected by remember { mutableStateOf(model.snapshot.types.map { it.id }.toSet()) }
        var photos by remember { mutableStateOf(false) }; var ages by remember { mutableStateOf(false) }; var addresses by remember { mutableStateOf(false) }
        var created by remember { mutableStateOf<String?>(null) }
        val link=created
        if(link!=null) {
            Text("Anyone with this link can view the calendar you chose to share, without signing in. You can delete the link at any time in Settings.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            LinkField(link)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick={ send(context,link) },shapes=ButtonDefaults.shapes()) { Text("Share link") }
                OutlinedButton(onClick={ created=null; name="" },shapes=ButtonDefaults.shapes()) { Text("Create another") }
            }
        } else {
            Text("Create a read-only web link to a calendar of the dates you choose.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            SoftField(name,{name=it},Modifier.fillMaxWidth(),label={Text("Name")},placeholder={Text("Family birthdays")},singleLine=true)
            Text("Event types",style=MaterialTheme.typography.titleSmall)
            model.snapshot.types.forEach { type -> SwitchRow(type.name,type.id in selected) { on -> selected=if(on) selected+type.id else selected-type.id } }
            SwitchRow("Show photos",photos) { photos=it }
            SwitchRow("Show ages",ages) { ages=it }
            SwitchRow("Show addresses",addresses) { addresses=it }
            Button(onClick={ model.run {
                val response=model.api("/shares","POST",buildJsonObject { put("name",name.trim()); put("event_type_ids",JsonArray(selected.map(::JsonPrimitive))); put("show_photos",photos); put("show_ages",ages); put("show_addresses",addresses) }).jsonObject
                created=model.base+"/shared/"+response["token"]!!.jsonPrimitive.content
            } },enabled=name.isNotBlank() && selected.isNotEmpty() && !model.busy,shapes=ButtonDefaults.shapes(),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text("Create link") }
        }
    }
}

@Composable fun FeedSheet(model: AppModel, close: ()->Unit) {
    val context=LocalContext.current
    SheetColumn("Subscribe to calendar",close) {
        if(!model.connected) {
            Text("A subscription keeps another calendar app up to date and needs a Candlr server. Export a file to import your dates once instead.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            ExportButton(model)
            return@SheetColumn
        }
        var token by remember { mutableStateOf<String?>(null) }
        var loaded by remember { mutableStateOf(false) }
        var confirmNew by remember { mutableStateOf(false) }; var confirmOff by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { model.run { token=(model.api("/calendar/feed") as? JsonObject)?.get("token")?.takeIf { it!=JsonNull }?.jsonPrimitive?.content; loaded=true } }
        Text("Add your dates to Google Calendar, Apple Calendar or any app that supports iCalendar subscriptions. They update automatically.",color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(!loaded) Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) { LoadingIndicator() }
        else {
            val t=token
            if(t==null) Button(onClick={ model.run { token=(model.api("/calendar/feed","POST") as JsonObject)["token"]!!.jsonPrimitive.content } },enabled=!model.busy,shapes=ButtonDefaults.shapes(),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text("Create subscription link") }
            else {
                val url=model.base+"/api/calendar/feed/$t.ics"
                LinkField(url)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick={ runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url.replaceFirst(Regex("^https?:"),"webcal:")))) }.onFailure { model.error="No calendar app could open this link. Copy it instead." } },shapes=ButtonDefaults.shapes()) { Text("Open in calendar app") }
                    OutlinedButton(onClick={ send(context,url) },shapes=ButtonDefaults.shapes()) { Text("Share") }
                }
                Text("This link is private. Anyone who has it can read your calendar, so only share it with apps you trust.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick={ confirmNew=true }) { Text("Create a new link") }
                    TextButton(onClick={ confirmOff=true }) { Text("Turn off",color=MaterialTheme.colorScheme.error) }
                }
                Text("Creating a new link, or turning the feed off, stops apps that use the old link.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if(confirmNew) Confirm("Create a new link?","Apps subscribed to the old link will stop updating.",{confirmNew=false}) { confirmNew=false; model.run { token=(model.api("/calendar/feed","POST") as JsonObject)["token"]!!.jsonPrimitive.content } }
        if(confirmOff) Confirm("Turn off the feed?","Calendar apps using this link will stop updating.",{confirmOff=false}) { confirmOff=false; model.run { model.api("/calendar/feed","DELETE"); token=null } }
    }
}

/** Settings page for the extra request headers sent to the connected server. */
@Composable fun HeadersPage(model: AppModel) {
    val rows=remember { mutableStateListOf<HeaderRow>().apply { model.currentHeaders().forEach { (k,v) -> add(HeaderRow(k,v)) } } }
    Text("Sent with every request to this server, for a proxy that needs extra headers such as an access token. They are stored encrypted on this device and sent only to this server.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    rows.forEachIndexed { index,row ->
        Panel { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            SoftField(row.name,{row.name=it},Modifier.fillMaxWidth(),label={Text("Header name")},singleLine=true,container=MaterialTheme.colorScheme.surfaceContainerHighest)
            SecretField(row.value,{row.value=it},Modifier.fillMaxWidth(),label={Text("Value")})
            TextButton(onClick={ rows.removeAt(index) }) { Text("Remove",color=MaterialTheme.colorScheme.error) }
        } }
    }
    FilledTonalButton(onClick={ rows.add(HeaderRow()) },shapes=ButtonDefaults.shapes(),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Icon(painterResource(R.drawable.ic_add),null,Modifier.size(ButtonDefaults.IconSize)); Text("Add header",Modifier.padding(start=ButtonDefaults.IconSpacing)) }
    Button(onClick={ model.saveHeaders(rows.map { it.name to it.value }) { model.error="Headers saved" } },enabled=!model.busy,shapes=ButtonDefaults.shapes(),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text("Save headers") }
}
