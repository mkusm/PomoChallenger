package com.kusm.pomo

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

class PomoApp : Application() {
    lateinit var engine: Engine
        private set

    override fun onCreate() {
        super.onCreate()
        engine = Engine(this)
        engine.onProcessStart()
    }
}

val Context.engine: Engine get() = (applicationContext as PomoApp).engine

/** The app language is a setting, independent of the system locale. */
object Locales {
    fun wrap(base: Context, language: String): Context {
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale.forLanguageTag(language))
        return base.createConfigurationContext(config)
    }
}
