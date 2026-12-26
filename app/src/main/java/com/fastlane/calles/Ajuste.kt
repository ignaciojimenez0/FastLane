package com.fastlane.calles

import com.fastlane.datos.Punto
import com.fastlane.datos.distancia
import kotlin.math.abs

/**
 * Recorrido por las calles. Son puntos normales, con su tiempo y su distancia, así que el gráfico y
 * los parciales se calculan igual que con los del GPS. [fijos] son los índices de los puntos que ha
 * colocado el usuario arrastrando la ruta.
 */
data class RutaCalles(val puntos: List<Punto>, val fijos: Set<Int> = emptySet()) {
    val distanciaM get() = puntos.lastOrNull()?.distanciaM ?: 0.0
}

internal class Vertice(val pos: XY, val tiempoMs: Double)

/**
 * Ajusta el recorrido a las calles. En vez de llevar cada punto a la calle más cercana, busca la
 * combinación más lógica en conjunto (algoritmo de Viterbi): premia pasar cerca de los puntos del GPS
 * y que la distancia por las calles se parezca a la del GPS. Donde no encaja ninguna calle (campo,
 * plazas) deja los puntos del GPS.
 */
fun ajustarACalles(puntos: List<Punto>, red: RedCalles): RutaCalles {
    val salida = ArrayList<Punto>()
    for (tramo in puntos.groupBy { it.tramo }.values) {
        val origen = tramo.map { Vertice(red.aPlano(it.lat, it.lon), it.tiempoMs.toDouble()) }
        val linea = if (tramo.size < 2 || red.vacia) origen else quitarPicos(ajustarTramo(origen, red))
        agregar(salida, linea, tramo.first().tramo, red)
    }
    return RutaCalles(salida)
}

/** Añade los vértices como puntos, siguiendo la distancia acumulada. */
internal fun agregar(salida: MutableList<Punto>, linea: List<Vertice>, tramo: Int, red: RedCalles) {
    for (v in linea) {
        val p = red.aPosicion(v.pos)
        val previo = salida.lastOrNull()
        val metros = if (previo != null && previo.tramo == tramo) distancia(previo.lat, previo.lon, p.lat, p.lon) else 0.0
        salida += Punto(p.lat, p.lon, null, v.tiempoMs.toLong(), (previo?.distanciaM ?: 0.0) + metros, tramo)
    }
}

private const val SEPARACION_PUNTOS = 15.0
private const val SEPARACION_MINIMA = 4.0
private const val RADIO = 40.0
private const val CANDIDATOS = 8
private const val SIGMA = 8.0
private const val BETA = 8.0

/** Lo que "cuesta" dejar un punto fuera de las calles: como tener la calle a unos 25 m. */
private const val COSTE_FUERA = 5.0
private const val COSTE_CAMBIO = 5.0

private class Opcion(val pos: XY, val calle: EnCalle?, val coste: Double)

private fun ajustarTramo(origen: List<Vertice>, red: RedCalles): List<Vertice> {
    // Con un punto cada 15 m basta; más juntos, el ruido del GPS pesa más que el avance.
    val elegidos = ArrayList<Int>().apply { add(0) }
    var andado = 0.0
    for (i in 1 until origen.lastIndex) {
        // Se mide lo andado y no la línea recta, para no perder la punta al dar media vuelta.
        andado += origen[i].pos.a(origen[i - 1].pos)
        if (andado >= SEPARACION_PUNTOS && origen[i].pos.a(origen[elegidos.last()].pos) >= SEPARACION_MINIMA) {
            elegidos += i
            andado = 0.0
        }
    }
    elegidos += origen.lastIndex

    val opciones = elegidos.map { i ->
        val p = origen[i].pos
        red.cercanos(p, RADIO, CANDIDATOS)
            .map { Opcion(it.pos, it, it.separacion * it.separacion / (2 * SIGMA * SIGMA)) } + Opcion(p, null, COSTE_FUERA)
    }

    // Viterbi: el mejor coste para llegar a cada opción, y desde cuál.
    var costes = DoubleArray(opciones[0].size) { opciones[0][it].coste }
    val vieneDe = ArrayList<IntArray>()
    for (k in 1 until opciones.size) {
        val recto = origen[elegidos[k - 1]].pos.a(origen[elegidos[k]].pos)
        val nuevos = DoubleArray(opciones[k].size) { Double.MAX_VALUE }
        val de = IntArray(opciones[k].size)
        opciones[k - 1].forEachIndexed { i, a ->
            val alcance = a.calle?.let { red.Alcance(it, limite(recto)) }
            opciones[k].forEachIndexed { j, b ->
                val paso = when {
                    a.calle == null && b.calle == null -> 0.0
                    a.calle == null || b.calle == null -> COSTE_CAMBIO + abs(a.pos.a(b.pos) - recto) / BETA
                    else -> alcance!!.metros(b.calle)?.let { abs(it - recto) / BETA } ?: return@forEachIndexed
                }
                val total = costes[i] + paso + b.coste
                if (total < nuevos[j]) {
                    nuevos[j] = total
                    de[j] = i
                }
            }
        }
        costes = nuevos
        vieneDe += de
    }

    val camino = IntArray(opciones.size)
    camino[camino.lastIndex] = costes.indices.minBy { costes[it] }
    for (k in opciones.lastIndex downTo 1) camino[k - 1] = vieneDe[k - 1][camino[k]]

    val linea = ArrayList<Vertice>()
    linea += Vertice(opciones[0][camino[0]].pos, origen[elegidos[0]].tiempoMs)
    for (k in 1 until opciones.size) {
        val a = opciones[k - 1][camino[k - 1]]
        val b = opciones[k][camino[k]]
        val fin = Vertice(b.pos, origen[elegidos[k]].tiempoMs)
        if (a.calle != null && b.calle != null) {
            val recto = origen[elegidos[k - 1]].pos.a(origen[elegidos[k]].pos)
            linea += repartirTiempo(linea.last(), red.Alcance(a.calle, limite(recto)).camino(b.calle), fin)
        } else if (a.calle == null && b.calle == null) {
            // Fuera de las calles se respetan todos los puntos del GPS.
            for (i in elegidos[k - 1] + 1 until elegidos[k]) linea += origen[i]
        }
        linea += fin
    }
    return linea
}

private fun limite(recto: Double) = recto * 3 + 150

/** Da tiempo a los puntos intermedios en proporción a la distancia. */
internal fun repartirTiempo(a: Vertice, medio: List<XY>, b: Vertice): List<Vertice> {
    if (medio.isEmpty()) return emptyList()
    var metros = 0.0
    var previo = a.pos
    val acumulado = medio.map { p -> metros += previo.a(p); previo = p; metros }
    val total = metros + previo.a(b.pos)
    return medio.mapIndexed { i, p ->
        Vertice(p, a.tiempoMs + (b.tiempoMs - a.tiempoMs) * if (total > 0) acumulado[i] / total else 0.0)
    }
}

private const val PICO_MAXIMO = 25.0

/**
 * Quita los piquitos de ida y vuelta de menos de 25 m que deja el ruido del GPS, como asomarse a una
 * calle lateral. Si el camino vuelve sobre sí mismo más metros, es que de verdad diste la vuelta.
 */
internal fun quitarPicos(entrada: List<Vertice>): List<Vertice> {
    val l = ArrayList<Vertice>()
    for (v in entrada) if (l.isEmpty() || l.last().pos.a(v.pos) > 0.05) l += v
    if (l.size == 1 && entrada.size > 1) l += entrada.last()
    var i = 1
    while (i < l.lastIndex) {
        val s = retroceso(l, i)
        if (s < 1 || s >= PICO_MAXIMO) {
            i++
            continue
        }
        // Todo lo que está a menos de s metros del pico se cambia por el punto donde se separan.
        val union = andar(l, i, s, -1)!!
        val a = vecino(l, i, s, -1)
        val b = vecino(l, i, s, 1)
        val tiempo = when {
            a < 0 -> l.first().tiempoMs
            b > l.lastIndex -> l.last().tiempoMs
            else -> (l[a + 1].tiempoMs + l[b - 1].tiempoMs) / 2
        }
        for (n in b - 1 downTo a + 1) l.removeAt(n)
        l.add(a + 1, Vertice(union, tiempo))
        // Al quitar un pico puede quedar otro alrededor.
        i = maxOf(1, a)
    }
    return l
}

/** Primer vértice a más de [metros] del [i] en ese sentido; se sale de la lista si no lo hay. */
private fun vecino(l: List<Vertice>, i: Int, metros: Double, sentido: Int): Int {
    var n = i
    var andado = 0.0
    while (n in l.indices && andado <= metros + 0.05) {
        val siguiente = n + sentido
        if (siguiente in l.indices) andado += l[n].pos.a(l[siguiente].pos)
        n = siguiente
    }
    return n
}

/** Cuántos metros coinciden la ida y la vuelta alrededor del vértice [i] (hasta el máximo). */
private fun retroceso(l: List<Vertice>, i: Int): Double {
    var s = 0.0
    while (s < PICO_MAXIMO) {
        val p = andar(l, i, s + 1, -1) ?: return s
        val q = andar(l, i, s + 1, 1) ?: return s
        if (p.a(q) > 0.5) return s
        s += 1
    }
    return s
}

private fun andar(l: List<Vertice>, i: Int, metros: Double, sentido: Int): XY? {
    var n = i
    var falta = metros
    while (n + sentido in l.indices) {
        val tramo = l[n].pos.a(l[n + sentido].pos)
        if (tramo >= falta) return l[n].pos.hacia(l[n + sentido].pos, falta / tramo)
        falta -= tramo
        n += sentido
    }
    return null
}
