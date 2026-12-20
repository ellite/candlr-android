package com.candlr.android

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.candlr.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.security.MessageDigest
import java.time.*

class AppModel(app: Application): AndroidViewModel(app) {
    val preferences = app.getSharedPreferences("preferences",0)
    private val vault = Vault(app)
    private val lock = Mutex()
    var snapshot by mutableStateOf(Snapshot()); private set
    var ready by mutableStateOf(false); private set
    var setup by mutableStateOf(preferences.getString("mode",null)==null); private set
    /** "mode" shows the choice between standalone and server; "connect" shows the server form. */
    var stage by mutableStateOf(if((preferences.getString("server","") ?: "").isNotBlank()) "login" else "mode")
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)
    // Events page controls live in the top bar, so the bar and the page share them.
    var query by mutableStateOf("")
    var searchOpen by mutableStateOf(false)
    var sort by mutableStateOf("Upcoming")
    var select by mutableStateOf(false)
    var selected by mutableStateOf(setOf<Int>())
    var gridView by mutableStateOf(preferences.getBoolean("events_grid",true))
    /** "system" or one of [I18n.languages]. The screen is rebuilt by the caller. */
    fun setLanguage(code: String) { preferences.edit().putString("language",code).apply() }
    fun changeGrid(value: Boolean) { gridView=value; preferences.edit().putBoolean("events_grid",value).apply() }
    fun closeSearch() { searchOpen=false; query="" }
    var settingsPage by mutableStateOf("")
    var shareOpen by mutableStateOf(false)
    var feedOpen by mutableStateOf(false)
    var refreshing by mutableStateOf(false); private set
    var offline by mutableStateOf(false); private set
    var route by mutableStateOf("Dashboard")
    private var editedPerson by mutableStateOf<Person?>(null)
    var editing: Person?
        get() = editedPerson
        set(value) {
            if (editedPerson !== value) editorDraft = null
            editedPerson = value
        }
    var editorDraft: EditorDraft? = null
    var detail by mutableStateOf<Person?>(null)
    var user by mutableStateOf<JsonObject?>(null); private set
    var config by mutableStateOf<JsonObject?>(null); private set
    var pending by mutableStateOf<JsonObject?>(null); private set
    var dynamicColor by mutableStateOf(preferences.getBoolean("dynamic_color",false))
    var theme by mutableStateOf(preferences.getString("theme","System") ?: "System")
    var base by mutableStateOf(preferences.getString("server","") ?: ""); private set
    var store: Store? = null; private set
    private var connection: Job? = null
    val connected get() = store?.api != null
    val today: LocalDate get() = LocalDate.now(runCatching { ZoneId.of(config?.get("timezone")?.jsonPrimitive?.content ?: preferences.getString("timezone",ZoneId.systemDefault().id)) }.getOrDefault(if(connected) ZoneId.of("UTC") else ZoneId.systemDefault()))
    init {
        run { if(preferences.getString("mode",null)=="remote") { openRemote(); pollShares() } else if(!setup) openLocal() }
    }
    fun run(action: suspend () -> Unit) {
        viewModelScope.launch {
            lock.withLock {
                busy=true
                try { action(); snapshot=store?.snapshot ?: snapshot }
                catch(e: CancellationException) { throw e }
                catch(e: Exception) { if(connected && e is ApiError && e.status==401) sessionExpired(e) else if(connected && unreachable(e)) { offline=true; error=offlineMessage() } else error=e.message ?: "Could not complete the request" }
                finally { busy=false; ready=true }
            }
        }
    }
    private suspend fun openLocal() {
        store=withContext(Dispatchers.IO) { Store(getApplication()) }
        snapshot=store!!.snapshot; setup=false;config=null;user=null;offline=false;detail=null;editing=null;route="Dashboard"
    }
    fun standalone() = run {
        connection?.cancel(); pending=null
        openLocal(); preferences.edit().putString("mode","local").apply()
    }
    private suspend fun openRemote() {
        withContext(Dispatchers.IO) {
            val api=Api(base,vault)
            val account=preferences.getString("account","")!!
            val safeAccount=api.identity?.let {id->MessageDigest.getInstance("SHA-256").digest((base+":"+id).toByteArray()).joinToString("") {b->"%02x".format(b)}}
            if(safeAccount!=account) {
                try {
                    val me=api.call("/auth/me").jsonObject
                    val verified=MessageDigest.getInstance("SHA-256").digest((base+":"+me["id"]).toByteArray()).joinToString("") {b->"%02x".format(b)}
                    if(verified!=account) {setup=true;error="Sign in again to open this account";return@withContext}
                    api.bindAccount(me["id"]!!.jsonPrimitive.int)
                } catch(e: Exception) {
                    val record="${java.time.Instant.now()}: ${(e as? ApiError)?.trace ?: e.javaClass.simpleName}"
                    android.util.Log.w("Candlr","Account check failed. $record")
                    setup=true;loginNotice="Sign in again to open this account\n\n$record";return@withContext
                }
            }
            store=Store(getApplication(),api,account)
            snapshot=store!!.snapshot
            user=preferences.getString("user",null)?.let { json.parseToJsonElement(it).jsonObject }
            config=preferences.getString("config",null)?.let { json.parseToJsonElement(it).jsonObject }
            setup=false
            try {
                api.call("/auth/refresh","POST")
                user=api.call("/auth/me").jsonObject
                config=api.call("/client/config").jsonObject
                api.adoptApiKey(config!!)
                store!!.refresh(); offline=false
            } catch(e: Exception) { if(e is ApiError && e.status==401) sessionExpired(e) else { offline=true; if(!unreachable(e)) error=e.message } }
        }
    }
/** Pull to refresh. Does nothing in standalone mode, where there is no server to fetch from. */
    fun refresh() {
        if(!connected || refreshing) return
        viewModelScope.launch {
            lock.withLock {
                refreshing=true
                try { withContext(Dispatchers.IO) { store?.api?.call("/auth/refresh","POST"); store?.refresh() }; offline=false; snapshot=store?.snapshot ?: snapshot; pollShares() }
                catch(e: CancellationException) { throw e }
                catch(e: Exception) { if(e is ApiError && e.status==401) sessionExpired(e) else { offline=true; if(!unreachable(e)) error=e.message ?: "Could not refresh" } }
                finally { refreshing=false }
            }
        }
    }
    private fun defaultEvent() = Event(type=snapshot.types.first(),month=today.monthValue,day=today.dayOfMonth)
    /** Opens the editor on a card: at one of its dates, or on a new date when [addDate]. */
    fun editCard(person: Person, index: Int=0, addDate: Boolean=false) {
        detail=null
        editing=person
        val draft=EditorDraft(person) { defaultEvent() }
        if(addDate && snapshot.types.isNotEmpty()) { draft.dates=draft.dates+defaultEvent(); draft.select(draft.dates.lastIndex) }
        else draft.select(index.coerceIn(0,draft.dates.lastIndex))
        editorDraft=draft
    }
    /** Removes one date. A card keeps at least one; delete the card instead. */
    fun deleteDate(person: Person, eventId: Int) = run {
        val saved=withContext(Dispatchers.IO) { store!!.save(person.copy(events=person.events.filter { it.id!=eventId })) }
        detail=saved
    }
    fun newCard() {
        if(snapshot.types.isEmpty()) { error="Create an event type in Settings first"; return }
        editing=Person(name="",events=listOf(Event(type=snapshot.types.first(),month=today.monthValue,day=today.dayOfMonth)))
    }
    // ---- Connecting to a server: check it, then sign in natively. SSO alone uses the browser. ----
    var loginApi by mutableStateOf<Api?>(null); private set
    var serverConfig by mutableStateOf<JsonObject?>(null); private set
    var loginError by mutableStateOf<String?>(null)
    /** True after the password was accepted and the server wants a two-factor code. */
    var needsCode by mutableStateOf(false); private set
    var loginNotice by mutableStateOf<String?>(null)

    /** A network failure, as opposed to the server answering with an error. */
    private fun unreachable(e: Exception) = e is java.io.IOException && e !is ApiError
    private fun offlineMessage() = "You're offline. Changes can't be saved until you reconnect."
    private fun reasonFor(e: Exception): String = when {
        e is ApiError && e.status==429 -> trf("Too many attempts. Try again in {n} seconds.","n" to e.retryAfter.coerceIn(5,3600))
        e is java.net.UnknownHostException -> "Could not find that server. Check the address."
        e is java.net.ConnectException || e is java.net.SocketTimeoutException -> "Could not reach the server. Check the address and your connection."
        e is javax.net.ssl.SSLException -> "The server's secure connection could not be verified."
        else -> e.message ?: "Could not complete the request"
    }
    private fun readConfig(config: JsonObject) {
        require(config["application"]?.jsonPrimitive?.content=="candlr") { "That address is not a Candlr server" }
        require(config["api_version"]?.jsonPrimitive?.int==1) { "This server does not support Candlr Android API version 1" }
    }
    /** Checks the address answers as a Candlr server, remembers it with its headers, then shows sign-in. */
    fun checkServer(address: String, customHeaders: List<Pair<String,String>>) {
        connection?.cancel()
        connection=viewModelScope.launch {
            loginError=null; busy=true
            try {
                val normalized=Api.normalize(address)
                val api=Api(normalized,vault,Api.checkHeaders(customHeaders))
                val discovered=withContext(Dispatchers.IO) { api.call("/client/config").jsonObject }
                readConfig(discovered)
                withContext(Dispatchers.IO) { api.setHeaders(api.headers) }
                preferences.edit().putString("server",normalized).apply()
                base=normalized; loginApi=api; serverConfig=discovered; needsCode=false; stage="login"
            } catch(e: CancellationException) { throw e }
            catch(e: IllegalArgumentException) { loginError=e.message }
            catch(e: Exception) { loginError=reasonFor(e) }
            finally { busy=false }
        }
    }
    /** Opens sign-in for the remembered server, checking again that it answers. */
    fun prepareLogin() {
        if(base.isBlank()) { stage="connect"; return }
        connection?.cancel()
        connection=viewModelScope.launch {
            loginError=null; busy=true
            try {
                val api=withContext(Dispatchers.IO) { Api(base,vault) }
                val discovered=withContext(Dispatchers.IO) { api.call("/client/config").jsonObject }
                readConfig(discovered)
                loginApi=api; serverConfig=discovered
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { loginError=reasonFor(e); loginApi=null }
            finally { busy=false }
        }
    }
    fun changeServer() { cancelConnect(); loginApi=null; serverConfig=null; needsCode=false; loginError=null; stage="connect" }
    private fun attempt(block: suspend () -> Unit) {
        connection?.cancel()
        connection=viewModelScope.launch {
            loginError=null; loginNotice=null; busy=true
            try { block() }
            catch(e: CancellationException) { throw e }
            catch(e: Exception) { loginError=reasonFor(e) }
            finally { busy=false }
        }
    }
    /** The password is sent once and never stored. */
    fun signIn(username: String, password: String) = attempt {
        val api=loginApi ?: error("Check the server first")
        val answer=withContext(Dispatchers.IO) { api.call("/auth/login","POST",buildJsonObject { put("username",username.trim()); put("password",password); put("remember",true) }) }
        if((answer as? JsonObject)?.get("requires_2fa")?.jsonPrimitive?.booleanOrNull==true) needsCode=true
        else complete(api)
    }
    fun verifyCode(code: String) = attempt {
        val api=loginApi ?: error("Check the server first")
        withContext(Dispatchers.IO) { api.call("/auth/2fa/verify","POST",buildJsonObject { put("code",code.trim()) }) }
        complete(api)
    }
    fun register(username: String, email: String, password: String) = attempt {
        val api=loginApi ?: error("Check the server first")
        withContext(Dispatchers.IO) { api.call("/auth/register","POST",buildJsonObject { put("username",username.trim()); put("email",email.trim()); put("password",password) }) }
        complete(api)
    }
    fun forgotPassword(email: String) = attempt {
        val api=loginApi ?: error("Check the server first")
        withContext(Dispatchers.IO) { api.call("/auth/forgot-password","POST",buildJsonObject { put("email",email.trim()) }) }
        loginNotice="If that email is registered, a reset link has been sent."
    }
    fun backToPassword() { needsCode=false; loginError=null; loginApi?.let { runCatching { it.clear() } } }
    /** Single sign-on: only the provider's own page needs the browser, and the code is approved there. */
    fun signInWithBrowser(onBrowser: (String)->Unit) {
        connection?.cancel()
        connection=viewModelScope.launch {
            loginError=null; loginNotice=null; busy=true
            try {
                val api=loginApi ?: error("Check the server first")
                val codes=withContext(Dispatchers.IO) { api.call("/client/device","POST",buildJsonObject { put("device_name","Candlr Android (${android.os.Build.MODEL})") }).jsonObject }
                pending=codes; busy=false
                onBrowser(base+"/connect?code="+codes["user_code"]!!.jsonPrimitive.content)
                val attempts=codes["expires_in"]!!.jsonPrimitive.int/5
                repeat(attempts) {
                    delay(5000)
                    val status=try {withContext(Dispatchers.IO) { api.call("/client/device/exchange","POST",buildJsonObject { put("device_code",codes["device_code"]!!) }).jsonObject }} catch(e: ApiError) {
                        if(e.status==429) {delay(e.retryAfter.coerceIn(5,60)*1000);return@repeat} else throw e
                    }
                    if(status["status"]?.jsonPrimitive?.content=="authorized") { pending=null; complete(api); return@launch }
                }
                pending=null; loginError="The sign-in request expired. Try again."
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { pending=null; loginError=reasonFor(e) }
            finally { busy=false }
        }
    }
    /** The session cookie is set: bind the account, open its cache and show the app. */
    private suspend fun complete(api: Api) {
        val me=withContext(Dispatchers.IO) { api.call("/auth/me").jsonObject }
        val account=MessageDigest.getInstance("SHA-256").digest((base+":"+me["id"]).toByteArray()).joinToString("") { b -> "%02x".format(b) }
        val discovered=serverConfig ?: buildJsonObject {}
        // If no key can be made now, the session still works and the next start tries again.
        withContext(Dispatchers.IO) {api.bindAccount(me["id"]!!.jsonPrimitive.int); runCatching { api.adoptApiKey(discovered) }}
        user=me; config=discovered; detail=null; editing=null; route="Dashboard"; settingsPage=""
        store=withContext(Dispatchers.IO) { Store(getApplication(),api,account) }
        snapshot=store!!.snapshot
        preferences.edit().putString("mode","remote").putString("server",base).putString("account",account)
            .putString("user",me.toString()).putString("config",discovered.toString()).apply()
        pending=null; needsCode=false; loginApi=null; setup=false; ready=true; offline=false
        try {withContext(Dispatchers.IO) {store!!.refresh()};snapshot=store!!.snapshot} catch(e: Exception) {offline=true;if(!unreachable(e)) error=e.message}
        pollShares()
    }

    // ---- Cards shared between users (server mode only) ----
    var incomingCount by mutableIntStateOf(0); private set
    var incoming by mutableStateOf<List<IncomingShare>?>(null); private set
    var shareNotice by mutableStateOf<String?>(null)
    fun pollShares() {
        if(!connected) return
        viewModelScope.launch { try { incomingCount=withContext(Dispatchers.IO) { store?.api?.call("/card-shares/count")?.jsonObject?.get("count")?.jsonPrimitive?.int ?: 0 } } catch(e: CancellationException) { throw e } catch(e: Exception) {} }
    }
    fun loadIncoming() = run {
        val list=withContext(Dispatchers.IO) { store!!.api!!.call("/card-shares").jsonArray.map { IncomingShare.parse(it.jsonObject) } }
        incoming=list; incomingCount=list.size
    }
    fun answerShare(share: IncomingShare, accept: Boolean) = run {
        withContext(Dispatchers.IO) {
            store!!.api!!.call("/card-shares/${share.id}/"+if(accept) "accept" else "reject","POST")
            if(accept) store!!.refresh()
        }
        if(accept) snapshot=store!!.snapshot
        incoming=incoming?.filter { it.id!=share.id }; incomingCount=incoming?.size ?: 0
        shareNotice=if(accept) trf("{name} was added to your cards.","name" to share.name) else "Share declined."
    }
    fun shareCard(person: Person, email: String, done: ()->Unit) = run {
        withContext(Dispatchers.IO) { store!!.api!!.call("/people/${person.id}/share","POST",buildJsonObject { put("email",email.trim()) }) }
        shareNotice="If that email belongs to a Candlr account, the card has been sent."
        done()
    }
    fun cancelConnect() { connection?.cancel(); pending=null; busy=false }
/** Headers saved for the remembered server, to prefill the connect form. */
    fun savedHeaders(): Map<String,String> = if(base.isBlank()) emptyMap() else runCatching { Api(base,vault).headers }.getOrDefault(emptyMap())
/** Saves custom headers for the connected server, then checks they work. */
    fun saveHeaders(list: List<Pair<String,String>>, done: ()->Unit) = run {
        val checked=Api.checkHeaders(list)
        withContext(Dispatchers.IO) { store!!.api!!.setHeaders(checked); store!!.api!!.call("/auth/me") }
        done()
    }
    fun currentHeaders(): List<Pair<String,String>> = store?.api?.headers?.toList().orEmpty()
    fun setupConnection() { stage=if(base.isNotBlank()) "login" else "connect"; setup=true }
    /** Leaves the connect form: back to the app when a calendar is already open, otherwise to the mode choice. */
    fun leaveConnect() { cancelConnect(); loginApi=null; needsCode=false; loginError=null; if(store!=null) setup=false else stage=if(base.isNotBlank()) "login" else "mode" }
    /** The server no longer accepts this session: back to the login form, with the saved server ready. */
    private fun sessionExpired(cause: ApiError) {
        val record="${java.time.Instant.now()}: ${cause.trace}, ${cause.message}"
        android.util.Log.w("Candlr","Signed out. $record")
        localSignOut(); loginNotice="Your session has expired. Sign in again.\n\n$record"
    }
    fun localSignOut() {
        store?.api?.clear(); store=null; snapshot=Snapshot(); user=null; PhotoCache.clear(getApplication())
        preferences.edit().remove("mode").remove("user").apply(); stage=if(base.isNotBlank()) "login" else "mode"; setup=true
    }
    private suspend fun signOutRemote() {
        withContext(Dispatchers.IO) {
            try {store?.api?.call("/auth/logout","POST")} catch(e: Exception) {if(e !is ApiError || e.status!=401) error="Signed out on this device. The server session could not be revoked; remove it from Settings when you are online."}
            store?.api?.clear()
        }
        store=null; snapshot=Snapshot(); user=null; config=null; pending=null; incomingCount=0; incoming=null; PhotoCache.clear(getApplication())
    }
    fun disconnect() = run {
        signOutRemote()
        preferences.edit().remove("mode").remove("user").apply(); stage=if(base.isNotBlank()) "login" else "mode"; setup=true
    }
    /** Signs out, then asks for another server address. The standalone calendar is untouched. */
    fun changeServerFromSettings() = run {
        signOutRemote()
        preferences.edit().remove("mode").remove("user").apply()
        loginApi=null; serverConfig=null; needsCode=false; loginError=null; stage="connect"; setup=true
    }
    /** Erases everything on this device and returns to the mode choice. A server keeps its data. */
    fun resetApp() = run {
        cancelConnect()
        val app=getApplication<Application>()
        withContext(Dispatchers.IO) {
            androidx.work.WorkManager.getInstance(app).cancelAllWork()
            androidx.core.app.NotificationManagerCompat.from(app).cancelAll()
            try {store?.api?.call("/auth/logout","POST")} catch(e: Exception) {}
            store?.api?.forget()
            app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
            app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        }
        store=null; snapshot=Snapshot(); user=null; config=null; pending=null; base=""; detail=null; editing=null
        preferences.edit().clear().apply()
        theme="System"; dynamicColor=false; gridView=true; sort="Upcoming"; query=""; searchOpen=false; select=false; selected=setOf()
        route="Dashboard"; settingsPage=""; stage="mode"; setup=true
    }
    fun save(person: Person, photo: ByteArray?=null, removePhoto: Boolean=false, done: ()->Unit) = run {
        val saved=withContext(Dispatchers.IO) { store!!.save(person) }
        val complete=try {withContext(Dispatchers.IO) {store!!.savePhoto(saved,photo,removePhoto)}} catch(e: Exception) {
            editing = saved
            editorDraft = EditorDraft(saved) { error("Saved card has no dates") }.apply {
                this.photo = photo
                this.removePhoto = removePhoto
            }
            snapshot = store!!.snapshot
            throw IllegalStateException("Card saved, but the photo could not be saved. Retry Save to finish: ${e.message}")
        }
        detail=complete; editing=null; route="Events"; done()
    }
    fun delete(ids: Set<Int>, done: ()->Unit = {}) = run { withContext(Dispatchers.IO) { store!!.delete(ids) }; detail=null; done() }
    fun bulk(ids: Set<Int>, notify: Boolean?=null, from: Int?=null, to: Int?=null, done: ()->Unit) = run { withContext(Dispatchers.IO) { store!!.bulk(ids,notify,from,to) }; done() }
    suspend fun api(path: String, method: String="GET", body: JsonElement?=null): JsonElement = withContext(Dispatchers.IO) { store!!.api!!.call(path,method,body) }
    fun changeDynamicColor(value: Boolean) { dynamicColor=value; preferences.edit().putBoolean("dynamic_color",value).apply() }
    fun changeTheme(value: String) { theme=value; preferences.edit().putString("theme",value).apply() }
}

/** A card another user offered. Accepting adds a copy to the recipient's own cards. */
class IncomingShare(val id: Int, val sender: String, val name: String, val address: String?, val imageUrl: String?, val dates: List<ShareDate>) {
    class ShareDate(val type: String, val month: Int, val day: Int, val year: Int?, val notes: String?)
    companion object {
        fun parse(o: JsonObject) = IncomingShare(
            o["id"]!!.jsonPrimitive.int, o["sender_username"]!!.jsonPrimitive.content, o["name"]!!.jsonPrimitive.content,
            o["address"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content, o["image_url"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content,
            o["events"]!!.jsonArray.map { e -> e.jsonObject.let { ShareDate(it["type_name"]!!.jsonPrimitive.content, it["month"]!!.jsonPrimitive.int, it["day"]!!.jsonPrimitive.int,
                it["year"]?.takeIf { y -> y !is JsonNull && it["year_known"]?.jsonPrimitive?.booleanOrNull!=false }?.jsonPrimitive?.int, it["notes"]?.takeIf { n -> n !is JsonNull }?.jsonPrimitive?.content) } },
        )
    }
}
