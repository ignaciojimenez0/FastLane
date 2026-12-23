package com.fastlane.grabacion

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat

/** GPS del propio Android, sin los servicios de Google. */
class Gps(private val context: Context, private val alRecibir: (Location) -> Unit) {
    private val gestor = context.getSystemService(LocationManager::class.java)

    // Con todos los métodos: antes de Android 11 el sistema los llama y sin ellos la app se cierra.
    private val oyente = object : LocationListener {
        override fun onLocationChanged(location: Location) = alRecibir(location)
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
        @Suppress("OVERRIDE_DEPRECATION") // Solo para Android 9 y anteriores.
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    @SuppressLint("MissingPermission") // Se comprueba en tienePermiso.
    fun empezar(): Boolean {
        if (!tienePermiso(context) || LocationManager.GPS_PROVIDER !in gestor.allProviders) return false
        gestor.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, oyente, Looper.getMainLooper())
        return true
    }

    fun parar() = gestor.removeUpdates(oyente)

    companion object {
        fun tienePermiso(context: Context) = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        fun activado(context: Context) = context.getSystemService(LocationManager::class.java)
            .isProviderEnabled(LocationManager.GPS_PROVIDER)
    }
}
