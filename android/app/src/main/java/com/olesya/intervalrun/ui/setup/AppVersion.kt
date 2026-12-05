package com.olesya.intervalrun.ui.setup

import com.olesya.intervalrun.BuildConfig

/** «Версия 0.261025.1505» — какая сборка стоит на телефоне (номер — дата и время сборки). */
object AppVersion {
    fun text(versionName: String = BuildConfig.VERSION_NAME): String = "Версия $versionName"
}
