package com.candlr.android

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

class MainActivity: ComponentActivity() {
    private var requestedPerson by mutableIntStateOf(0)
    private var requestedScope by mutableStateOf<String?>(null)
    private var requestedShares by mutableStateOf(false)
    private fun readIntent(value: Intent) {requestedPerson=value.getIntExtra("person_id",0);requestedScope=value.getStringExtra("scope");requestedShares=value.getBooleanExtra("open_shares",false)}
    override fun onNewIntent(intent: Intent) {super.onNewIntent(intent);readIntent(intent)}
    private val model: AppModel by viewModels()
    /** The chosen language applies to resources, dates and the string table before any screen is built. */
    override fun attachBaseContext(base: android.content.Context) {
        I18n.init(base,base.getSharedPreferences("preferences",0).getString("language","system"))
        java.util.Locale.setDefault(I18n.locale())
        val config=android.content.res.Configuration(base.resources.configuration).apply { setLocale(I18n.locale()) }
        super.attachBaseContext(base.createConfigurationContext(config))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash=installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { !(model.ready || model.setup) }
        readIntent(intent)
        enableEdgeToEdge()
        scheduleReminders(this)
        setContent {
            LaunchedEffect(model.ready,requestedShares) {
                if(model.ready && requestedShares && requestedScope==reminderScope(this@MainActivity)) {
                    model.route="Settings";model.settingsPage="Shared with me";requestedShares=false
                }
            }
            LaunchedEffect(model.ready,requestedPerson) {
                if(model.ready && requestedPerson!=0 && requestedScope==reminderScope(this@MainActivity)) {
                    model.detail=model.snapshot.people.find {it.id==requestedPerson};model.route="Events";requestedPerson=0
                }
            }
            CandlrApp(model)
        }
    }
}
