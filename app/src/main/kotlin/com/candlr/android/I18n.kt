package com.candlr.android

import android.content.Context
import android.util.Log
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The app's six languages, matching the web. Screens are written in English; every string shown to the
 * user goes through [tr] (or [trf] for patterns with {placeholders}), which looks it up in
 * assets/i18n/<language>.json and falls back to the English text.
 */
object I18n {
    val languages = listOf("en","de","es","fr","it","pt-PT")
    var code = "en"; private set
    private var table: Map<String,String> = emptyMap()
    private var loaded = false

    /** "system" follows the phone when it speaks one of the six languages, otherwise English. */
    fun resolve(preference: String?): String {
        if(preference in languages) return preference!!
        val phone=Locale.getDefault()
        return languages.firstOrNull { it==phone.toLanguageTag() } ?: languages.firstOrNull { it.substringBefore('-')==phone.language } ?: "en"
    }

    fun init(context: Context, preference: String?) {
        code=resolve(preference)
        table=if(code=="en") emptyMap() else runCatching {
            context.assets.open("i18n/$code.json").use { Json.parseToJsonElement(it.readBytes().toString(Charsets.UTF_8)).jsonObject.mapValues { (_,v) -> v.jsonPrimitive.content } }
        }.getOrDefault(emptyMap())
        loaded=true
    }

    /** For code that runs without an activity, such as the reminder worker. */
    fun ensure(context: Context) {
        if(!loaded) init(context,context.getSharedPreferences("preferences",0).getString("language","system"))
    }

    fun locale(): Locale = Locale.forLanguageTag(code)

    fun tr(text: String): String {
        if(code=="en") return text
        return table[text] ?: text.also { if(BuildConfig.DEBUG && text.any(Char::isLetter)) Log.d("i18n","missing: $text") }
    }

    fun trf(pattern: String, vararg args: Pair<String,Any?>): String {
        var result=tr(pattern)
        for((name,value) in args) result=result.replace("{$name}",value.toString())
        return result
    }
}

fun tr(text: String) = I18n.tr(text)
fun trf(pattern: String, vararg args: Pair<String,Any?>) = I18n.trf(pattern,*args)

fun android.content.Context.findActivity(): android.app.Activity? =
    generateSequence(this) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()
