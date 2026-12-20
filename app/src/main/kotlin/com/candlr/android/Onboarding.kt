@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.candlr.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardActions
import kotlinx.serialization.json.*
import androidx.compose.ui.unit.dp
import com.candlr.core.*
import kotlinx.serialization.json.jsonPrimitive

/** First-run flow: choose a mode, then (for a server) a separate connect screen. */
@Composable fun Onboarding(model: AppModel, open: (String)->Unit) {
    BackHandler(enabled=model.stage!="mode" && !(model.stage=="login" && model.store==null && !model.needsCode)) { if(model.stage=="login" && model.needsCode) model.backToPassword() else model.leaveConnect() }
    LaunchedEffect(model.stage) { if(model.stage=="login" && model.loginApi==null && !model.busy) model.prepareLogin() }
    val depth=mapOf("mode" to 0,"connect" to 1,"login" to 2)
    AnimatedContent(model.stage,transitionSpec={
        if((depth[targetState] ?: 0)>(depth[initialState] ?: 0)) (slideInHorizontally {it/4}+fadeIn()) togetherWith (slideOutHorizontally {-it/4}+fadeOut())
        else (slideInHorizontally {-it/4}+fadeIn()) togetherWith (slideOutHorizontally {it/4}+fadeOut())
    },label="onboarding") { stage ->
        when(stage) { "connect" -> ConnectScreen(model); "login" -> LoginScreen(model,open); else -> ModeScreen(model) }
    }
}

@Composable private fun ModeScreen(model: AppModel) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown=true }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(24.dp))
        AnimatedVisibility(shown,enter=fadeIn()+scaleIn(initialScale=0.7f)) {
            Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Image(painterResource(R.drawable.candlr_symbol),null,Modifier.height(88.dp))
                Text("Welcome to Candlr",style=MaterialTheme.typography.displaySmall,fontWeight=FontWeight.Bold,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                Text("Keep the dates that matter close. How would you like to store your calendar?",style=MaterialTheme.typography.bodyLarge,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Spacer(Modifier.height(8.dp))
        ModeCard("Standalone","Everything stays on this device. No account or server needed.",R.drawable.ic_dashboard,enabled=!model.busy) { model.standalone() }
        ModeCard("Connect to a server","Sync with your own Candlr server and share it across devices.",R.drawable.ic_calendar,enabled=!model.busy) { model.stage="connect" }
        if(model.busy) Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) { LoadingIndicator() }
    }
}

@Composable private fun ModeCard(title: String, body: String, icon: Int, enabled: Boolean, click: ()->Unit) {
    ElevatedCard(onClick=click,enabled=enabled,modifier=Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.extraLarge) {
        Row(Modifier.padding(20.dp),horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically) {
            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.primaryContainer,contentColor=MaterialTheme.colorScheme.onPrimaryContainer) {
                Icon(painterResource(icon),null,Modifier.padding(14.dp).size(28.dp))
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(title,style=MaterialTheme.typography.titleLarge)
                Text(body,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

class HeaderRow(name: String="",value: String="") { var name by mutableStateOf(name); var value by mutableStateOf(value) }

@Composable private fun ConnectScreen(model: AppModel) {
    var server by remember { mutableStateOf(model.base) }
    val headers = remember { mutableStateListOf<HeaderRow>().apply { model.savedHeaders().forEach { (k,v) -> add(HeaderRow(k,v)) } } }
    var showHeaders by remember { mutableStateOf(headers.isNotEmpty()) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        IconButton(onClick={model.leaveConnect()}) { Icon(painterResource(R.drawable.ic_back),tr("Back")) }
        Text("Connect to a server",style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.Bold)
        Text("Enter the address of your Candlr server. The app checks that it can reach it, then you sign in or create an account.")
        SoftField(value=server,onValueChange={server=it},label={Text("Server address")},placeholder={Text("https://candlr.example")},singleLine=true,enabled=!model.busy,
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri,imeAction=ImeAction.Done),modifier=Modifier.fillMaxWidth())
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Custom headers",style=MaterialTheme.typography.titleMedium)
                        Text("For servers behind a proxy that needs extra headers, such as an access token.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(showHeaders,{ showHeaders=it; if(it && headers.isEmpty()) headers.add(HeaderRow()) })
                }
                AnimatedVisibility(showHeaders) {
                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        headers.forEachIndexed { index,row ->
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                    SoftField(row.name,{row.name=it},label={Text("Header name")},singleLine=true,modifier=Modifier.fillMaxWidth())
                                    SecretField(row.value,{row.value=it},Modifier.fillMaxWidth(),label={Text("Value")})
                                }
                                IconButton(onClick={headers.removeAt(index)}) { Icon(painterResource(R.drawable.ic_close),tr("Remove header")) }
                            }
                        }
                        TextButton(onClick={headers.add(HeaderRow())}) { Text("Add header") }
                        Text("Headers are stored encrypted on this device and sent only to this server.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        model.loginError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        Button(onClick={model.checkServer(server,if(showHeaders) headers.map {it.name to it.value} else emptyList())},enabled=!model.busy && server.isNotBlank(),modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text(if(model.busy) "Checking server" else "Continue") }
        if(model.busy) Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) { LoadingIndicator() }
    }
}

/** Native sign-in and registration. Only single sign-on opens the browser. */
@Composable private fun LoginScreen(model: AppModel, open: (String)->Unit) {
    val config=model.serverConfig
    val api=model.loginApi
    val canRegister=config?.get("registration_enabled")?.jsonPrimitive?.booleanOrNull==true
    val canReset=config?.get("password_reset_enabled")?.jsonPrimitive?.booleanOrNull==true
    val sso=config?.get("oidc")?.jsonObject
    val ssoOn=sso?.get("enabled")?.jsonPrimitive?.booleanOrNull==true
    val ssoName=sso?.get("provider_name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "single sign-on"
    val passwordOn=!(ssoOn && sso?.get("disable_password_login")?.jsonPrimitive?.booleanOrNull==true)
    var creating by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var forgot by remember { mutableStateOf(false) }
    LaunchedEffect(model.needsCode) { if(!model.needsCode) code="" }
    // The password is not kept once the server has taken it.
    LaunchedEffect(model.stage) { if(model.stage!="login") password="" }
    val host=runCatching { java.net.URI(model.base).authority }.getOrNull() ?: model.base
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        if(model.store!=null || model.needsCode) IconButton(onClick={ if(model.needsCode) model.backToPassword() else model.leaveConnect() }) { Icon(painterResource(R.drawable.ic_back),tr("Back")) }
        else Spacer(Modifier.height(24.dp))
        Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.extraLarge,color=MaterialTheme.colorScheme.primaryContainer,contentColor=MaterialTheme.colorScheme.onPrimaryContainer) {
            Column(Modifier.padding(horizontal=20.dp,vertical=24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Image(painterResource(R.drawable.candlr_symbol),null,Modifier.height(64.dp))
                Text(if(model.needsCode) "Two-factor code" else if(creating) "Create account" else "Welcome back",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                Surface(shape=androidx.compose.foundation.shape.CircleShape,color=MaterialTheme.colorScheme.secondaryContainer,contentColor=MaterialTheme.colorScheme.onSecondaryContainer) {
                    Row(Modifier.padding(horizontal=14.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(R.drawable.ic_cloud),null,Modifier.size(18.dp))
                        Text(host,style=MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if(api==null) {
            if(model.busy) Box(Modifier.fillMaxWidth().padding(top=24.dp),contentAlignment=Alignment.Center) { LoadingIndicator() }
            else {
                Text(model.loginError ?: "Could not reach the server.",color=MaterialTheme.colorScheme.error)
                Button(onClick={model.prepareLogin()},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text("Try again") }
            }
            return@Column
        }
        if(model.pending!=null) {
            Text("Approve this code in your browser:")
            Text(model.pending!!["user_code"]!!.jsonPrimitive.content,style=MaterialTheme.typography.displaySmall,fontWeight=FontWeight.Bold)
            Text("The app signs in when you approve it there.")
            Button(onClick={open(model.base+"/connect?code="+model.pending!!["user_code"]!!.jsonPrimitive.content)},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text("Open browser") }
            TextButton(onClick={model.cancelConnect()}) { Text("Cancel") }
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) { LoadingIndicator() }
            return@Column
        }
        if(model.needsCode) {
            Text("Enter the code from your authenticator app, or one of your recovery codes.")
            SoftField(code,{code=it},label={Text("Code")},singleLine=true,enabled=!model.busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Ascii,imeAction=ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={ if(code.isNotBlank()) model.verifyCode(code) }),modifier=Modifier.fillMaxWidth())
            model.loginError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            Button(onClick={model.verifyCode(code)},enabled=!model.busy && code.isNotBlank(),modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text("Verify") }
            if(model.busy) Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) { LoadingIndicator() }
            return@Column
        }
        if(passwordOn && canRegister) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Sign in","Create account").forEachIndexed { index,label ->
                    SegmentedButton(creating==(index==1),{ creating=index==1; password=""; model.loginError=null },SegmentedButtonDefaults.itemShape(index,2)) { Text(label) }
                }
            }
        }
        if(passwordOn) {
            SoftField(username,{username=it},label={Text(if(creating) "Username" else "Username or email")},singleLine=true,enabled=!model.busy,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Text,imeAction=ImeAction.Next),modifier=Modifier.fillMaxWidth())
            if(creating) SoftField(email,{email=it},label={Text("Email")},singleLine=true,enabled=!model.busy,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email,imeAction=ImeAction.Next),modifier=Modifier.fillMaxWidth())
            val submit={ if(creating) model.register(username,email,password) else model.signIn(username,password) }
            val ready=username.isNotBlank() && password.isNotEmpty() && (!creating || (email.isNotBlank() && password.length>=8))
            SecretField(password,{password=it},Modifier.fillMaxWidth(),label={Text("Password")},enabled=!model.busy,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,imeAction=ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={ if(ready && !model.busy) submit() }))
            if(creating) Text("At least 8 characters.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            model.loginError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            model.loginNotice?.let { Text(it) }
            Button(onClick={submit()},enabled=!model.busy && ready,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text(if(creating) "Create account" else "Sign in") }
            if(!creating && canReset) TextButton(onClick={forgot=true},modifier=Modifier.align(Alignment.CenterHorizontally)) { Text("Forgot password?") }
        } else model.loginError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        if(ssoOn) {
            if(passwordOn) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                HorizontalDivider(Modifier.weight(1f)); Text("or",color=MaterialTheme.colorScheme.onSurfaceVariant); HorizontalDivider(Modifier.weight(1f))
            }
            OutlinedButton(onClick={model.signInWithBrowser(open)},enabled=!model.busy,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text(trf("Continue with {name}","name" to tr(ssoName))) }
            Text("Opens your browser to finish signing in, then returns here.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if(model.busy) Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) { LoadingIndicator() }
    }
    if(forgot) {
        var address by remember { mutableStateOf(email) }
        AlertDialog(onDismissRequest={forgot=false},title={Text("Reset password")},
            text={ Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Enter your account email and the server sends a reset link.")
                SoftField(address,{address=it},label={Text("Email")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),modifier=Modifier.fillMaxWidth())
            } },
            confirmButton={ Button(onClick={model.forgotPassword(address);forgot=false},enabled=address.isNotBlank()) { Text("Send link") } },
            dismissButton={ TextButton(onClick={forgot=false}) { Text("Cancel") } })
    }
}
