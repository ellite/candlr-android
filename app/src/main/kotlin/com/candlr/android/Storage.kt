package com.candlr.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import com.candlr.core.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

class Vault(context: Context) {
    private val file = AtomicFile(File(context.filesDir,"credentials"))
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey("candlr",null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("candlr",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun read(): String = if(!file.baseFile.exists()) "" else file.openRead().use {
        val parts = it.readBytes().toString(Charsets.UTF_8).split(":")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)))
        cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)).toString(Charsets.UTF_8)
    }
    fun write(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
        val text = Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(cipher.doFinal(value.toByteArray()),Base64.NO_WRAP)
        val stream = file.startWrite()
        try { stream.write(text.toByteArray()); file.finishWrite(stream) } catch(e: Exception) { file.failWrite(stream); throw e }
    }
}

class ApiError(val status: Int, message: String, val retryAfter: Long=5, val trace: String=""): Exception(message)
class Api(private val base: String, private val vault: Vault, headers: Map<String,String>?=null) {
    var identity: Int?=null;private set
    /** Extra request headers (for reverse proxies such as Cloudflare Access). Stored encrypted with the session. */
    var headers: Map<String,String> = emptyMap(); private set
    fun bindAccount(id: Int) {identity=id;persist()}
    private var cookies: MutableMap<String,String> = mutableMapOf()
    /** Replaces the sign-in cookie once the server has issued one. It doesn't expire. */
    private var apiKey: String? = null
    /** What was found on disk, for the sign-out record. Never holds a secret. */
    private var loaded = ""
    init {
        val read = runCatching { vault.read() }
        val saved = runCatching { json.parseToJsonElement(read.getOrThrow()).jsonObject }.getOrNull()
        loaded = when {
            read.isFailure -> "unreadable (${read.exceptionOrNull()?.javaClass?.simpleName})"
            saved==null -> "empty"
            saved["server"]?.jsonPrimitive?.content != base -> "for another server"
            saved["api_key"]!=null -> "with API key"
            saved["cookies"]?.jsonObject?.containsKey("candlr_token")==true -> "with token"
            else -> "without token"
        }
        if(saved?.get("server")?.jsonPrimitive?.content == base) {
            identity=saved["user_id"]?.jsonPrimitive?.intOrNull
            cookies = saved["cookies"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content }?.toMutableMap() ?: mutableMapOf()
            apiKey = saved["api_key"]?.jsonPrimitive?.contentOrNull
            this.headers = saved["headers"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
        }
        if(headers!=null) this.headers = headers
    }
    private fun persist() { vault.write(buildJsonObject { put("server",base); apiKey?.let { put("api_key",it) }; put("user_id",identity?.let(::JsonPrimitive) ?: JsonNull); put("cookies",buildJsonObject { cookies.forEach { (k,v) -> put(k,v) } }); put("headers",buildJsonObject { headers.forEach { (k,v) -> put(k,v) } }) }.toString()) }
    @Synchronized fun request(path: String, method: String = "GET", body: ByteArray? = null, contentType: String = "application/json", useKey: Boolean = true): ByteArray {
        require(path.startsWith("/") && !path.startsWith("//"))
        val connection = URL(base.trimEnd('/')+"/api"+path).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15000
        connection.readTimeout = 45000
        connection.requestMethod = method
        connection.setRequestProperty("Accept","application/json")
        connection.setRequestProperty("User-Agent","Candlr Android (${android.os.Build.MODEL})")
        headers.forEach { (k,v) -> connection.setRequestProperty(k,v) }
        val key = apiKey.takeIf { useKey }
        // X-API-Key, not Authorization, which a proxy's custom header may need.
        if(key!=null) connection.setRequestProperty("X-API-Key",key)
        else connection.setRequestProperty("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        val sent = if(key!=null) "API key sent" else if("candlr_token" in cookies) "token sent" else "nothing sent"
        try {
            if(body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type",contentType)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val acceptedCookies = mutableMapOf<String,String>()
            connection.headerFields.filterKeys { it.equals("set-cookie",true) }.values.flatten().forEach { raw ->
                // Only retain Candlr's two authentication cookies from this exact origin.
                val first = raw.substringBefore(';').split('=',limit=2)
                if(first.size==2 && first[0] in listOf("candlr_token","candlr_2fa") && !(raw.split(';').any {it.trim().equals("Secure",true)} && !base.startsWith("https://"))) {
                    acceptedCookies[first[0]]=if(raw.split(';').any {it.trim().equals("Max-Age=0",true)}) "" else first[1]
                }
            }
            acceptedCookies.forEach { (k,v) -> if(v.isEmpty() || v == "\"\"") cookies.remove(k) else cookies[k] = v }
            if("candlr_token" in acceptedCookies && path in listOf("/auth/login","/auth/register","/auth/2fa/verify","/client/device/exchange")) { identity=null;apiKey=null }
            if(acceptedCookies.isNotEmpty()) persist()
            val bytes = (if(status in 200..299) connection.inputStream else connection.errorStream)?.use { it.readBytes() } ?: byteArrayOf()
            if(status !in 200..299) {
                val detail = runCatching { json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject["detail"]?.jsonPrimitive?.content }.getOrNull()
                throw ApiError(status, detail ?: "Request failed ($status)",connection.getHeaderField("Retry-After")?.toLongOrNull() ?: 5,
                    "$method $path -> $status, $sent, saved session at start: $loaded")
            }
            return bytes
        } finally { connection.disconnect() }
    }
    fun call(path: String, method: String = "GET", data: JsonElement? = null): JsonElement {
        val bytes = request(path,method,data?.toString()?.toByteArray())
        return if(bytes.isEmpty()) JsonNull else json.parseToJsonElement(bytes.toString(Charsets.UTF_8))
    }
    /** Replaces the custom headers and keeps them with the session. */
    fun setHeaders(value: Map<String,String>) { headers=value; persist() }
    /** Signs out but remembers the server's custom headers for the next sign-in. */
    fun clear() { identity=null;apiKey=null;cookies.clear(); persist() }
    /** Forgets everything stored for this server, headers included. */
    fun forget() { identity=null;apiKey=null;cookies.clear();headers=emptyMap(); vault.write("") }
    fun hasSession() = apiKey!=null || cookies.containsKey("candlr_token")
    /** Trades the signed-in session for an API key, where the server offers them. */
    fun adoptApiKey(config: JsonObject) {
        if(apiKey!=null || !hasSession()) return
        if((config["features"] as? JsonArray)?.any { it.jsonPrimitive.content=="api_keys" } != true) return
        val made = try {
            call("/auth/api-keys","POST",buildJsonObject { put("name","Candlr Android (${android.os.Build.MODEL})") })
        } catch(e: ApiError) { if(e.status==403) return else throw e } // a demo server keeps the session
        apiKey = made.jsonObject["key"]!!.jsonPrimitive.content
        persist()
        // The session has done its job. Sent without the key, which this would revoke too.
        runCatching { request("/auth/logout","POST",useKey=false) }
        cookies.clear(); persist()
    }
    companion object {
        private val reserved = setOf("host","cookie","x-api-key","content-length","content-type","accept","transfer-encoding","connection","upgrade","expect","te","trailer")
        private val token = Regex("^[!#$%&'*+.^_`|~0-9A-Za-z-]+$")
        /** Validates user-entered headers; throws with a message naming the offending header. */
        fun checkHeaders(list: List<Pair<String,String>>): Map<String,String> {
            val out = linkedMapOf<String,String>()
            list.forEach { (rawName,rawValue) ->
                val name = rawName.trim(); val value = rawValue.trim()
                if(name.isEmpty() && value.isEmpty()) return@forEach
                require(token.matches(name)) { "\"$name\" is not a valid header name" }
                require(name.lowercase() !in reserved) { "$name is set by the app and cannot be overridden" }
                require(value.none { it.code < 32 && it != '\t' || it.code == 127 }) { "The value of $name contains control characters" }
                require(out.keys.none { it.equals(name,true) }) { "$name is listed twice" }
                out[name] = value
            }
            require(out.size <= 16) { "Use at most 16 custom headers" }
            return out
        }
        fun normalize(raw: String): String {
            val uri = URI(raw.trim().trimEnd('/'))
            require(uri.scheme?.lowercase() in listOf("https","http") && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.query == null && uri.fragment == null) { "Enter a complete http:// or https:// server address" }
            return uri.toASCIIString().replaceFirst(Regex("^[A-Za-z]+:"),uri.scheme.lowercase()+":").trimEnd('/')
        }
    }
}

class Store(private val context: Context, val api: Api? = null, account: String = "local") {
    private val file = AtomicFile(File(context.filesDir, if(api==null) "standalone.json" else "cache-$account.json"))
    var snapshot: Snapshot = if(file.baseFile.exists()) file.openRead().use { json.decodeFromString<Snapshot>(it.readBytes().toString(Charsets.UTF_8)) } else if(api==null) Snapshot() else Snapshot(types=emptyList())
        private set
    fun localPhotoDirectory() = File(context.filesDir,"photos").also {it.mkdirs()}
    fun commit(value: Snapshot) {
        val stream = file.startWrite()
        try { stream.write(json.encodeToString(value).toByteArray()); file.finishWrite(stream); snapshot = value }
        catch(e: Exception) { file.failWrite(stream); throw e }
    }
    fun refresh() {
        if(api == null) return
        val people = json.decodeFromJsonElement<List<Person>>(api.call("/people"))
        val types = json.decodeFromJsonElement<List<EventType>>(api.call("/event-types"))
        commit(Snapshot(people,types))
    }
    private fun eventBody(e: Event, includeId: Boolean = false) = buildJsonObject {
        if(includeId) put("id",e.id)
        put("event_type_id",e.type.id); put("month",e.month); put("day",e.day)
        put("year",if(e.yearKnown && e.year!=null) JsonPrimitive(e.year) else JsonNull)
        put("year_known",e.yearKnown); put("notes",e.notes?.let(::JsonPrimitive) ?: JsonNull); put("notify",e.notify)
    }
    fun save(person: Person): Person {
        require(person.name.isNotBlank() && person.name.codePointCount(0,person.name.length) <= 100) { "Enter a name of up to 100 characters" }
        require((person.address?.length ?: 0) <= 500) { "Address is too long" }
        require(person.events.isNotEmpty()) { "Add at least one date" }
        person.events.forEach { it.validate() }
        if(api!=null) {
            val saved: Person = json.decodeFromJsonElement(api.call(if(person.id==0) "/cards" else "/cards/${person.id}", if(person.id==0) "POST" else "PUT",buildJsonObject {
                put("name",person.name);put("address",person.address?.let(::JsonPrimitive) ?: JsonNull)
                put("events",JsonArray(person.events.map {eventBody(it,it.id!=0)}))
            }))
            commit(snapshot.copy(people=snapshot.people.filter {it.id!=saved.id}+saved))
            return saved
        }
        var next = snapshot.nextId
        val saved = person.copy(id=if(person.id==0) next++ else person.id, events=person.events.map { it.copy(id=if(it.id==0) next++ else it.id) })
        commit(snapshot.copy(people=snapshot.people.filter { it.id!=saved.id } + saved,nextId=next))
        return saved
    }
    fun delete(ids: Set<Int>) {
        if(api!=null) { api.call("/people/bulk","POST",buildJsonObject { put("action","delete"); put("ids",JsonArray(ids.map(::JsonPrimitive))) }); refresh() }
        else {
            val photos=snapshot.people.filter {it.id in ids}.mapNotNull {it.imageUrl}
            commit(snapshot.copy(people=snapshot.people.filter {it.id !in ids}))
            photos.forEach {File(it).delete()}
        }
    }
    fun bulk(ids: Set<Int>, notify: Boolean? = null, from: Int? = null, to: Int? = null) {
        if(api!=null) {
            api.call("/people/bulk","POST",buildJsonObject {
                put("ids",JsonArray(ids.map(::JsonPrimitive))); put("action",if(notify!=null) "set_notify" else "set_type")
                if(notify!=null) put("notify",notify) else { put("from_event_type_id",from!!); put("to_event_type_id",to!!) }
            }); refresh()
        } else {
            val target = snapshot.types.find { it.id==to }
            val updated = snapshot.people.map { p -> if(p.id !in ids) p else p.copy(events=p.events.map { e ->
                val changed = if(notify!=null) e.copy(notify=notify) else if(e.type.id==from) e.copy(type=target!!) else e
                changed.validate(); changed
            }) }
            commit(snapshot.copy(people=updated))
        }
    }
    fun saveType(type: EventType) {
        require(type.name.isNotBlank() && type.name.codePointCount(0,type.name.length)<=64 && type.interval in 1..1000 && type.unit in listOf("day","week","month","year")) { "Check the name and recurrence" }
        if(api!=null) {
            api.call(if(type.id==0) "/event-types" else "/event-types/${type.id}",if(type.id==0) "POST" else "PUT",buildJsonObject { put("name",type.name); put("interval",type.interval); put("unit",type.unit) }); refresh()
        } else {
            require(snapshot.types.none { it.id!=type.id && it.name.equals(type.name,true) }) { "A type with this name exists" }
            val saved = if(type.id==0) type.copy(id=snapshot.nextId) else type
            val people = snapshot.people.map { it.copy(events=it.events.map { e -> if(e.type.id==saved.id) e.copy(type=saved).also { x -> x.validate() } else e }) }
            commit(snapshot.copy(types=if(type.id==0) snapshot.types+saved else snapshot.types.map {if(it.id==saved.id) saved else it},people=people,nextId=snapshot.nextId+if(type.id==0) 1 else 0))
        }
    }
    fun deleteType(id: Int) {
        require(snapshot.types.find {it.id==id}?.isDefault!=true) {"Built-in event types cannot be deleted"}
        if(api!=null) { api.call("/event-types/$id","DELETE"); refresh() }
        else commit(snapshot.copy(types=snapshot.types.filter { it.id!=id },people=snapshot.people.map { it.copy(events=it.events.filter { e -> e.type.id!=id }) }))
    }
    fun reorder(types: List<EventType>) {
        if(api!=null) { api.call("/event-types/reorder","PUT",buildJsonObject { put("ids",JsonArray(types.map { JsonPrimitive(it.id) })) }); refresh() }
        else commit(snapshot.copy(types=types))
    }
}

fun readLimited(input: java.io.InputStream, max: Int): ByteArray {
    val out=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
    while(true) { val count=input.read(buffer); if(count<0) break; require(out.size()+count<=max) { "File is too large" }; out.write(buffer,0,count) }
    return out.toByteArray()
}

fun accountScope(server: String,id: Int): String = java.security.MessageDigest.getInstance("SHA-256").digest((server+":"+id).toByteArray()).joinToString("") {"%02x".format(it)}
