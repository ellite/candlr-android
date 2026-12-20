@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.candlr.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.candlr.core.*
import java.time.Month
import java.time.format.TextStyle

private fun shortDate(date: IncomingShare.ShareDate, locale: java.util.Locale) =
    "${Month.of(date.month).getDisplayName(TextStyle.SHORT,locale)} ${date.day}${date.year?.let { ", $it" } ?: ""}"

/** Cards other people shared with this account. Accepting adds a copy to Events. */
@Composable fun SharedWithMePage(model: AppModel) {
    LaunchedEffect(Unit) { model.shareNotice=null; model.loadIncoming() }
    val locale=androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val list=model.incoming
    Text("Cards other people have shared with you. Accepting adds a copy to your Events.",color=MaterialTheme.colorScheme.onSurfaceVariant)
    model.shareNotice?.let { Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.secondaryContainer) { Text(it,Modifier.fillMaxWidth().padding(16.dp),color=MaterialTheme.colorScheme.onSecondaryContainer) } }
    if(list==null) Box(Modifier.fillMaxWidth().padding(24.dp),contentAlignment=Alignment.Center) { LoadingIndicator() }
    else if(list.isEmpty()) Text("Nothing has been shared with you.",Modifier.padding(vertical=24.dp))
    else Panel { list.forEachIndexed { index,share ->
        if(index>0) HorizontalDivider(Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=androidx.compose.foundation.shape.CircleShape) {
                    Avatar(model,Person(name=share.name,imageUrl=share.imageUrl),Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape))
                }
                Column(Modifier.weight(1f)) {
                    Text(share.name,style=MaterialTheme.typography.bodyLarge)
                    Text(trf("From {name}","name" to share.sender),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                }
            }
            share.address?.let { Text(it,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) }
            share.dates.forEach { d ->
                Column {
                    Text("${d.type} · ${shortDate(d,locale)}",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    d.notes?.takeIf { it.isNotBlank() }?.let { Markdown(it) }
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.End)) {
                TextButton(onClick={model.answerShare(share,false)},enabled=!model.busy) { Text("Decline") }
                Button(onClick={model.answerShare(share,true)},enabled=!model.busy,shapes=ButtonDefaults.shapes()) { Text("Accept") }
            }
        }
    } }
}

/** Dashboard banner shown when something is waiting. */
@Composable fun ShareBanner(model: AppModel) {
    if(!model.connected || model.incomingCount==0) return
    Surface(Modifier.fillMaxWidth().clickable { model.route="Settings"; model.settingsPage="Shared with me" },shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Icon(painterResource(R.drawable.ic_upload),null,tint=MaterialTheme.colorScheme.onSecondaryContainer)
            Column(Modifier.weight(1f)) {
                Text(if(model.incomingCount==1) "1 card shared with you" else trf("{n} cards shared with you","n" to model.incomingCount),style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Review and accept them",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Icon(painterResource(R.drawable.ic_chevron_right),null,tint=MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

/** Asks for the recipient's email. The server answers the same whether or not an account exists. */
@Composable fun ShareCardDialog(model: AppModel, person: Person, close: ()->Unit) {
    var email by remember { mutableStateOf("") }
    val context=androidx.compose.ui.platform.LocalContext.current
    AlertDialog(onDismissRequest=close,title={Text("Share this card")},
        text={ Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Enter the email of their Candlr account. They get the full card, with photo, address, dates and notes, and can accept or decline it.")
            SoftField(email,{email=it},label={Text("Email address")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),modifier=Modifier.fillMaxWidth())
        } },
        confirmButton={ Button(onClick={model.shareCard(person,email) { close(); android.widget.Toast.makeText(context,"If that email belongs to a Candlr account, the card has been sent.",android.widget.Toast.LENGTH_LONG).show() }},enabled=email.contains("@") && !model.busy) { Text("Share") } },
        dismissButton={ TextButton(onClick=close) { Text("Cancel") } })
}
