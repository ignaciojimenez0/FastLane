package com.fastlane.calles

import com.fastlane.datos.Posicion
import com.fastlane.datos.Punto
import com.fastlane.datos.distancia
import com.fastlane.datos.posicionEn
import kotlin.math.cos

/** Un lugar de la ruta: a cuántos [metros] del principio y entre qué puntos ([indice] y el siguiente). */
data class LugarRuta(val metros: Double, val indice: Int, val pos: Posicion, val separacionM: Double)

/** El usuario ha cogido la ruta en [desde] y la ha soltado en [hasta]. [margenM]: lo que abarca el dedo. */
data class Arrastre(val desde: LugarRuta, val hasta: Posicion, val margenM: Double)

fun lugarMasCercano(puntos: List<Punto>, p: Posicion): LugarRuta? {
    val mLat = 111_195.08
    val mLon = mLat * cos(Math.toRadians(p.lat))
    fun plano(q: Punto) = XY((q.lon - p.lon) * mLon, (q.lat - p.lat) * mLat)
    val cero = XY(0.0, 0.0)
    var mejor: LugarRuta? = null
    for (i in 0 until puntos.lastIndex) {
        if (puntos[i].tramo != puntos[i + 1].tramo) continue
        val a = plano(puntos[i])
        val b = plano(puntos[i + 1])
        val l2 = a.a(b) * a.a(b)
        val t = if (l2 == 0.0) 0.0 else (-(a.x * (b.x - a.x) + a.y * (b.y - a.y)) / l2).coerceIn(0.0, 1.0)
        val q = a.hacia(b, t)
        val d = cero.a(q)
        if (d < (mejor?.separacionM ?: Double.MAX_VALUE)) {
            val metros = puntos[i].distanciaM + (puntos[i + 1].distanciaM - puntos[i].distanciaM) * t
            mejor = LugarRuta(metros, i, Posicion(p.lat + q.y / mLat, p.lon + q.x / mLon), d)
        }
    }
    return mejor
}

private const val RADIO_SOLTAR = 40.0

/**
 * Hace pasar la ruta por donde se ha soltado y recalcula por las calles solo el trozo de alrededor.
 * Lo que ya se había colocado a mano no se mueve, salvo que se coja justo ese punto.
 */
fun arrastrar(ruta: RutaCalles, gesto: Arrastre, red: RedCalles): RutaCalles {
    val ps = ruta.puntos
    val tramo = ps[gesto.desde.indice].tramo
    val primero = ps.indexOfFirst { it.tramo == tramo }
    val ultimo = ps.indexOfLast { it.tramo == tramo }

    // Si se ha cogido un punto ya colocado, se mueve ese en vez de añadir otro.
    val cogido = ruta.fijos.filter { it in primero..ultimo }
        .minByOrNull { kotlin.math.abs(ps[it].distanciaM - gesto.desde.metros) }
        ?.takeIf { kotlin.math.abs(ps[it].distanciaM - gesto.desde.metros) <= gesto.margenM }
    val fijos = if (cogido == null) ruta.fijos else ruta.fijos - cogido
    val metros = cogido?.let { ps[it].distanciaM } ?: gesto.desde.metros
    val origen = posicionEn(ps, metros)!!

    val suelto = red.aPlano(gesto.hasta.lat, gesto.hasta.lon)
    val calle = red.cercanos(suelto, RADIO_SOLTAR, 1).firstOrNull()
    val destino = calle?.pos ?: suelto
    val arrastrado = distancia(origen.lat, origen.lon, gesto.hasta.lat, gesto.hasta.lon)
    // Cuanto más lejos se lleva, más trozo hay que rehacer. Fuera de las calles se une en línea recta.
    val alcance = if (calle != null) (arrastrado * 2.5).coerceIn(150.0, 1000.0) else arrastrado.coerceIn(30.0, 300.0)

    // Los extremos del recorrido también se pueden mover: entonces por ese lado no hay nada que unir.
    val extremo = minOf(gesto.margenM, 15.0)
    val enInicio = metros - ps[primero].distanciaM <= extremo
    val enFinal = !enInicio && ps[ultimo].distanciaM - metros <= extremo
    var a = if (cogido != null) cogido else (primero..ultimo).last { ps[it].distanciaM <= metros }
    var b = if (cogido != null) cogido else (primero..ultimo).first { ps[it].distanciaM >= metros }
    if (cogido != null) { a = maxOf(primero, a - 1); b = minOf(ultimo, b + 1) }
    while (a > primero && a !in fijos && metros - ps[a].distanciaM < alcance) a--
    while (b < ultimo && b !in fijos && ps[b].distanciaM - metros < alcance) b++

    val va = Vertice(red.aPlano(ps[a].lat, ps[a].lon), ps[a].tiempoMs.toDouble())
    val vb = Vertice(red.aPlano(ps[b].lat, ps[b].lon), ps[b].tiempoMs.toDouble())
    val ida = if (enInicio || calle == null) emptyList() else unir(va.pos, destino, red)
    val vuelta = if (enFinal || calle == null) emptyList() else unir(destino, vb.pos, red)
    val nuevo = ArrayList<Vertice>()
    val puesto: Int
    when {
        enInicio -> {
            val v = Vertice(destino, ps[primero].tiempoMs.toDouble())
            nuevo += v
            nuevo += repartirTiempo(v, vuelta, vb)
            puesto = 0
        }
        enFinal -> {
            val v = Vertice(destino, ps[ultimo].tiempoMs.toDouble())
            nuevo += repartirTiempo(va, ida, v)
            nuevo += v
            puesto = nuevo.lastIndex
        }
        else -> {
            nuevo += repartirTiempo(va, ida + destino + vuelta, vb)
            puesto = ida.size
        }
    }

    val antes = if (enInicio) primero else a + 1 // Cuántos puntos se conservan por delante.
    val despues = if (enFinal) ultimo + 1 else b // Desde cuál se conservan por detrás.
    val salida = ArrayList(ps.subList(0, antes))
    agregar(salida, nuevo, tramo, red)
    val corrimiento = salida.size - despues
    if (despues <= ps.lastIndex) {
        val q = ps[despues]
        val previo = salida.lastOrNull()
        val union = if (previo != null && previo.tramo == q.tramo) distancia(previo.lat, previo.lon, q.lat, q.lon) else 0.0
        val desfase = (previo?.distanciaM ?: 0.0) + union - q.distanciaM
        for (i in despues..ps.lastIndex) salida += ps[i].copy(distanciaM = ps[i].distanciaM + desfase)
    }
    val fijosNuevos = fijos.filter { it < antes } + (antes + puesto) + fijos.filter { it >= despues }.map { it + corrimiento }
    return RutaCalles(salida, fijosNuevos.toSet())
}

/** Puntos intermedios por las calles entre dos lugares; vacío (línea recta) si no hay forma razonable. */
private fun unir(a: XY, b: XY, red: RedCalles): List<XY> {
    val ca = red.cercanos(a, RADIO_SOLTAR, 1).firstOrNull() ?: return emptyList()
    val cb = red.cercanos(b, RADIO_SOLTAR, 1).firstOrNull() ?: return emptyList()
    val alcance = red.Alcance(ca, a.a(b) * 5 + 500)
    if (alcance.metros(cb) == null) return emptyList()
    return buildList {
        if (ca.separacion > 0.5) add(ca.pos)
        addAll(alcance.camino(cb))
        if (cb.separacion > 0.5) add(cb.pos)
    }
}
