package com.fastlane.datos

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// Todo lo de este archivo es Kotlin puro, sin Android, para poder probarlo con JUnit.

enum class Tipo(val nombre: String, val velocidadMaxima: Double) {
    /** 12 m/s: más rápido que cualquier corredor; por encima es un salto del GPS. */
    CORRER("Correr", 12.0),
    CAMINAR("Caminar", 5.0),
}

/** Lo que llega del GPS. [tiempoMs] es tiempo en marcha, sin contar las pausas. */
data class Lectura(
    val lat: Double,
    val lon: Double,
    val altitud: Double?,
    val precisionM: Float,
    val velocidad: Float?,
    val tiempoMs: Long,
)

/**
 * Punto ya aceptado. [distanciaM] es la acumulada desde el principio.
 * Entre puntos de distinto [tramo] (pausa o corte del GPS) no se suma distancia ni se dibuja línea.
 */
data class Punto(
    val lat: Double,
    val lon: Double,
    val altitud: Double?,
    val tiempoMs: Long,
    val distanciaM: Double,
    val tramo: Int,
)

data class Parcial(val km: Int, val distanciaM: Double, val tiempoMs: Long)

/** Distancia en metros entre dos coordenadas (haversine). */
fun distancia(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * 6_371_008.8 * asin(min(1.0, sqrt(a)))
}

/** Decide qué lecturas del GPS valen y va sumando la distancia. */
class FiltroGps(private val velocidadMaxima: Double) {
    private var ultimo: Punto? = null
    private var tramo = 0
    private var saltosSeguidos = 0
    private var cortar = false

    /** Tras una pausa: el siguiente punto empieza un tramo nuevo. */
    fun nuevoTramo() {
        cortar = true
        saltosSeguidos = 0
    }

    /** Devuelve el punto aceptado, o null si la lectura se descarta. */
    fun procesar(l: Lectura): Punto? {
        if (l.precisionM > PRECISION_MAXIMA) return null
        val anterior = ultimo ?: return aceptar(l, 0.0)
        if (cortar) {
            tramo++
            return aceptar(l, anterior.distanciaM)
        }

        val segundos = (l.tiempoMs - anterior.tiempoMs) / 1000.0
        if (segundos <= 0) return null
        val metros = distancia(anterior.lat, anterior.lon, l.lat, l.lon)

        if (metros / segundos > velocidadMaxima) {
            // Un salto suelto se ignora. Si se repite, el malo era el punto anterior:
            // se sigue desde aquí sin sumar el salto.
            if (++saltosSeguidos < SALTOS_PARA_CORTAR) return null
            tramo++
            return aceptar(l, anterior.distanciaM)
        }
        saltosSeguidos = 0

        // Parado, el GPS "baila" unos metros. No se pierde nada al ignorarlo: el punto anterior
        // no se mueve, así que un avance lento acaba contando entero.
        // Con límite, por si el móvil da siempre velocidad 0 aunque te muevas.
        if (l.velocidad != null && l.velocidad < VELOCIDAD_PARADO && metros < DERIVA_PARADO) return null
        if (metros < max(4.0, min(10.0, l.precisionM * 0.5))) return null

        return aceptar(l, anterior.distanciaM + metros)
    }

    private fun aceptar(l: Lectura, distanciaM: Double): Punto {
        cortar = false
        saltosSeguidos = 0
        return Punto(l.lat, l.lon, l.altitud, l.tiempoMs, distanciaM, tramo).also { ultimo = it }
    }

    companion object {
        const val PRECISION_MAXIMA = 25f
        const val SALTOS_PARA_CORTAR = 5
        const val VELOCIDAD_PARADO = 0.4f
        const val DERIVA_PARADO = 20.0
    }
}

/** Cronómetro que no cuenta las pausas. Los tiempos son de un reloj que nunca retrocede. */
data class Cronometro(val acumuladoMs: Long = 0, val desde: Long? = null) {
    val enMarcha get() = desde != null
    fun tiempo(ahora: Long): Long = acumuladoMs + (desde?.let { max(0L, ahora - it) } ?: 0L)
    fun arrancar(ahora: Long) = if (enMarcha) this else copy(desde = ahora)
    fun parar(ahora: Long) = Cronometro(tiempo(ahora), null)
}

/** Ritmo en segundos por km, o null si la distancia es demasiado corta para que diga algo. */
fun ritmo(distanciaM: Double, tiempoMs: Long): Double? =
    if (distanciaM < 10 || tiempoMs <= 0) null else tiempoMs / distanciaM

private const val VENTANA_RITMO_MS = 20_000L

/** Ritmo de los últimos 20 segundos. Null si apenas te has movido. */
fun ritmoActual(puntos: List<Punto>, ahoraMs: Long): Double? {
    val ultimo = puntos.lastOrNull() ?: return null
    var primero = ultimo
    for (i in puntos.indices.reversed()) {
        if (puntos[i].tiempoMs < ahoraMs - VENTANA_RITMO_MS) break
        primero = puntos[i]
    }
    val metros = ultimo.distanciaM - primero.distanciaM
    // Si el último punto es reciente se mide hasta él; si no, estás parado y el ritmo debe caer.
    val fin = if (ahoraMs - ultimo.tiempoMs <= 5_000) ultimo.tiempoMs else ahoraMs
    return ritmo(metros, fin - primero.tiempoMs)
}

/** Tiempo de cada kilómetro; el último puede quedar incompleto. */
fun parciales(puntos: List<Punto>, tiempoTotalMs: Long): List<Parcial> {
    val lista = mutableListOf<Parcial>()
    var inicioKmMs = 0L
    for (i in 1 until puntos.size) {
        val a = puntos[i - 1]
        val b = puntos[i]
        while (b.distanciaM >= (lista.size + 1) * 1000.0) {
            // El km se cumple entre dos puntos: se reparte el tiempo en proporción.
            val meta = (lista.size + 1) * 1000.0
            val parte = (meta - a.distanciaM) / (b.distanciaM - a.distanciaM)
            val cruce = a.tiempoMs + ((b.tiempoMs - a.tiempoMs) * parte).toLong()
            lista += Parcial(lista.size + 1, 1000.0, cruce - inicioKmMs)
            inicioKmMs = cruce
        }
    }
    val resto = (puntos.lastOrNull()?.distanciaM ?: 0.0) - lista.size * 1000.0
    if (resto >= 10) lista += Parcial(lista.size + 1, resto, max(0L, tiempoTotalMs - inicioKmMs))
    return lista
}

data class PuntoRitmo(val distanciaM: Double, val segPorKm: Double)

/**
 * Ritmo a lo largo del recorrido, para el gráfico. Cada valor es la media de los metros de alrededor
 * (hasta 100 por cada lado), porque el ritmo punto a punto salta mucho con el GPS.
 */
fun curvaRitmo(puntos: List<Punto>): List<PuntoRitmo> {
    val total = puntos.lastOrNull()?.distanciaM ?: return emptyList()
    if (total < 200) return emptyList()

    // Tiempo sin los huecos entre tramos: ahí no se sumó distancia y saldría un ritmo falso.
    val tiempos = DoubleArray(puntos.size)
    for (i in 1 until puntos.size) {
        val a = puntos[i - 1]
        val b = puntos[i]
        tiempos[i] = tiempos[i - 1] + if (a.tramo == b.tramo) (b.tiempoMs - a.tiempoMs).toDouble() else 0.0
    }
    fun tiempoEn(metros: Double): Double {
        var bajo = 0
        var alto = puntos.lastIndex
        while (bajo < alto) {
            val medio = (bajo + alto) / 2
            if (puntos[medio].distanciaM < metros) bajo = medio + 1 else alto = medio
        }
        if (bajo == 0) return tiempos[0]
        val a = puntos[bajo - 1]
        val parte = (metros - a.distanciaM) / (puntos[bajo].distanciaM - a.distanciaM)
        return tiempos[bajo - 1] + (tiempos[bajo] - tiempos[bajo - 1]) * parte
    }

    val alcance = (total / 10).coerceIn(30.0, 100.0)
    val pasos = (total / 20).toInt().coerceIn(10, 300)
    // Una parada sin pausar daría un pico enorme que aplastaría el resto del gráfico.
    val tope = 2 * tiempos.last() / total
    return (0..pasos).map { i ->
        val d = total * i / pasos
        val desde = max(0.0, d - alcance)
        val hasta = min(total, d + alcance)
        PuntoRitmo(d, min(tope, (tiempoEn(hasta) - tiempoEn(desde)) / (hasta - desde)))
    }
}

/** El menor paso "redondo" de [opciones] con el que caben como mucho [maximo] divisiones. */
fun pasoEje(rango: Double, maximo: Int, opciones: List<Double>): Double =
    opciones.firstOrNull { rango / it <= maximo } ?: (rango / maximo)

data class Posicion(val lat: Double, val lon: Double)

/** Lugar del recorrido en el que se llevaban [metros] recorridos. */
fun posicionEn(puntos: List<Punto>, metros: Double): Posicion? {
    val i = puntos.indexOfFirst { it.distanciaM >= metros }
    if (i < 0) return puntos.lastOrNull()?.let { Posicion(it.lat, it.lon) }
    val b = puntos[i]
    if (i == 0) return Posicion(b.lat, b.lon)
    val a = puntos[i - 1]
    val parte = (metros - a.distanciaM) / (b.distanciaM - a.distanciaM)
    return Posicion(a.lat + (b.lat - a.lat) * parte, a.lon + (b.lon - a.lon) * parte)
}
