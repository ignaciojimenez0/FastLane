package com.fastlane

import android.app.Application
import com.fastlane.datos.Almacen

class FastLaneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Almacen.iniciar(this)
    }
}
