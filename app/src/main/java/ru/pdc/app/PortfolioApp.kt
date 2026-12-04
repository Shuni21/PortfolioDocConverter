package ru.pdc.app

import android.app.Application
import ru.pdc.app.data.AppSettings

class PortfolioApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Тема применяется до создания любых Activity.
        AppSettings(this).applyTheme()
    }
}
