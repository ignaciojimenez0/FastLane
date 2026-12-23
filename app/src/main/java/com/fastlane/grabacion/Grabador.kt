package com.fastlane.grabacion

import android.location.Location
import android.os.SystemClock
import com.fastlane.datos.Actividad
import com.fastlane.datos.Almacen
import com.fastlane.datos.Cronometro
import com.fastlane.datos.FiltroGps
import com.fastlane.datos.Lectura
import com.fastlane.datos.Punto
import com.fastlane.datos.PuntoGuardado
import com.fastlane.datos.Tipo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Grabacion(
    val id: Long,
    val tipo: Tipo,
    val crono: Cronometro,
    val puntos: List<Punto> = emptyList(),
    /** Precisión en metros de la última lectura y cuándo llegó (reloj elapsedRealtime). */
    val precisionM: Float? = null,
    val ultimaLectura: Long = 0,
) {
    val pausada get() = !crono.enMarcha
    val distanciaM get() = puntos.lastOrNull()?.distanciaM ?: 0.0
}

/**
 * La actividad que se está grabando. Vive en memoria mientras dura el servicio y cada punto se
 * guarda al momento en la base de datos. Usar solo desde el hilo principal.
 */
object Grabador {
    private val _actual = MutableStateFlow<Grabacion?>(null)
    val actual: StateFlow<Grabacion?> = _actual

    /** Id de la que se acaba de terminar, para abrir su resumen. */
    val recienTerminada = MutableStateFlow<Long?>(null)

    private var filtro = FiltroGps(Tipo.CORRER.velocidadMaxima)

    private fun ahora() = SystemClock.elapsedRealtime()

    fun iniciar(tipo: Tipo) {
        if (_actual.value != null) return
        filtro = FiltroGps(tipo.velocidadMaxima)
        val id = System.currentTimeMillis()
        Almacen.escribir { crear(Actividad(id, tipo)) }
        _actual.value = Grabacion(id, tipo, Cronometro().arrancar(ahora()))
    }

    fun pausar() {
        val g = _actual.value ?: return
        if (g.pausada) return
        val crono = g.crono.parar(ahora())
        _actual.value = g.copy(crono = crono)
        Almacen.escribir { actualizar(g.id, crono.acumuladoMs, g.distanciaM) }
    }

    fun reanudar() {
        val g = _actual.value ?: return
        if (!g.pausada) return
        filtro.nuevoTramo()
        _actual.value = g.copy(crono = g.crono.arrancar(ahora()))
    }

    fun terminar() {
        val g = _actual.value ?: return
        val tiempo = g.crono.tiempo(ahora())
        Almacen.escribir { terminar(g.id, tiempo, g.distanciaM) }
        recienTerminada.value = g.id
        _actual.value = null
    }

    fun nuevaUbicacion(l: Location) {
        val g = _actual.value ?: return
        val momento = l.elapsedRealtimeNanos / 1_000_000
        val precision = if (l.hasAccuracy()) l.accuracy else Float.MAX_VALUE
        val conSenal = g.copy(precisionM = precision, ultimaLectura = momento)
        val desde = g.crono.desde
        // En pausa, o si es una lectura de antes de empezar, solo sirve para saber si hay señal.
        if (desde == null || momento < desde) {
            _actual.value = conSenal
            return
        }
        val punto = filtro.procesar(
            Lectura(
                lat = l.latitude,
                lon = l.longitude,
                altitud = if (l.hasAltitude()) l.altitude else null,
                precisionM = precision,
                velocidad = if (l.hasSpeed()) l.speed else null,
                tiempoMs = g.crono.tiempo(momento),
            )
        )
        if (punto == null) {
            _actual.value = conSenal
            return
        }
        _actual.value = conSenal.copy(puntos = g.puntos + punto)
        Almacen.escribir {
            guardarPunto(
                PuntoGuardado(
                    actividadId = g.id, lat = punto.lat, lon = punto.lon, altitud = punto.altitud,
                    tiempoMs = punto.tiempoMs, distanciaM = punto.distanciaM, tramo = punto.tramo,
                )
            )
        }
    }
}
