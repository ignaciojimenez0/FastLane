package com.fastlane.calles

import com.fastlane.datos.Posicion
import java.util.PriorityQueue
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

// Kotlin puro, sin Android, para poder probarlo con JUnit.

/** Una calle o camino de OpenStreetMap: sus nodos, en orden. */
class Via(val nodos: LongArray, val lat: DoubleArray, val lon: DoubleArray)

/** Punto en metros sobre un plano local. */
data class XY(val x: Double, val y: Double) {
    fun a(o: XY) = hypot(x - o.x, y - o.y)
    fun hacia(o: XY, parte: Double) = XY(x + (o.x - x) * parte, y + (o.y - y) * parte)
}

/** Lugar sobre un segmento de calle, a [metros] del comienzo del segmento. */
data class EnCalle(val segmento: Int, val metros: Double, val pos: XY, val separacion: Double)

/** Las calles de una zona como un grafo: cada segmento une dos nodos y se recorre en ambos sentidos. */
class RedCalles(vias: List<Via>) {
    private val latCentro = vias.firstOrNull()?.lat?.firstOrNull() ?: 0.0
    private val lonCentro = vias.firstOrNull()?.lon?.firstOrNull() ?: 0.0
    private val mLat = 111_195.08
    private val mLon = mLat * cos(Math.toRadians(latCentro))

    private val nodos = ArrayList<XY>()
    private val desde: IntArray
    private val hasta: IntArray
    private val largo: DoubleArray
    private val salidas: Array<IntArray>
    private val rejilla = HashMap<Long, MutableList<Int>>()

    val vacia get() = desde.isEmpty()

    init {
        val indice = HashMap<Long, Int>()
        val de = ArrayList<Int>()
        val a = ArrayList<Int>()
        for (v in vias) {
            var previo = -1
            for (i in v.nodos.indices) {
                val n = indice.getOrPut(v.nodos[i]) {
                    nodos += aPlano(v.lat[i], v.lon[i])
                    nodos.lastIndex
                }
                if (previo >= 0 && previo != n) {
                    de += previo
                    a += n
                }
                previo = n
            }
        }
        desde = de.toIntArray()
        hasta = a.toIntArray()
        largo = DoubleArray(desde.size) { nodos[desde[it]].a(nodos[hasta[it]]) }
        val grado = IntArray(nodos.size)
        for (s in desde.indices) { grado[desde[s]]++; grado[hasta[s]]++ }
        salidas = Array(nodos.size) { IntArray(grado[it]) }
        for (s in desde.indices) {
            salidas[desde[s]][--grado[desde[s]]] = s
            salidas[hasta[s]][--grado[hasta[s]]] = s
            // Se apunta el segmento en todas las casillas de la rejilla que toca su rectángulo.
            val p = nodos[desde[s]]
            val q = nodos[hasta[s]]
            for (cx in casilla(minOf(p.x, q.x))..casilla(maxOf(p.x, q.x)))
                for (cy in casilla(minOf(p.y, q.y))..casilla(maxOf(p.y, q.y)))
                    rejilla.getOrPut(clave(cx, cy)) { ArrayList() } += s
        }
    }

    fun aPlano(lat: Double, lon: Double) = XY((lon - lonCentro) * mLon, (lat - latCentro) * mLat)
    fun aPosicion(p: XY) = Posicion(latCentro + p.y / mLat, lonCentro + p.x / mLon)

    private fun casilla(v: Double) = floor(v / CASILLA).toInt()
    private fun clave(cx: Int, cy: Int) = (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)

    /** Los lugares de calles a menos de [radio] metros, del más cercano al más lejano, sin repetidos. */
    fun cercanos(p: XY, radio: Double, maximo: Int): List<EnCalle> {
        val vistos = HashSet<Int>()
        val lista = ArrayList<EnCalle>()
        for (cx in casilla(p.x - radio)..casilla(p.x + radio)) for (cy in casilla(p.y - radio)..casilla(p.y + radio)) {
            for (s in rejilla[clave(cx, cy)] ?: continue) {
                if (!vistos.add(s)) continue
                val c = proyectar(p, s)
                if (c.separacion <= radio) lista += c
            }
        }
        lista.sortBy { it.separacion }
        val elegidos = ArrayList<EnCalle>()
        for (c in lista) {
            // En un cruce, todas sus calles dan el mismo lugar: basta con una.
            if (elegidos.none { it.pos.a(c.pos) < 0.5 }) elegidos += c
            if (elegidos.size == maximo) break
        }
        return elegidos
    }

    private fun proyectar(p: XY, s: Int): EnCalle {
        val a = nodos[desde[s]]
        val b = nodos[hasta[s]]
        val l2 = largo[s] * largo[s]
        val t = if (l2 == 0.0) 0.0 else (((p.x - a.x) * (b.x - a.x) + (p.y - a.y) * (b.y - a.y)) / l2).coerceIn(0.0, 1.0)
        val q = a.hacia(b, t)
        return EnCalle(s, t * largo[s], q, p.a(q))
    }

    /** Búsqueda desde un lugar hacia todo lo que queda a menos de [limite] metros por las calles. */
    inner class Alcance(private val origen: EnCalle, private val limite: Double) {
        private val dist = HashMap<Int, Double>()
        private val previo = HashMap<Int, Int>()

        init {
            val cola = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
            fun probar(n: Int, d: Double, p: Int) {
                if (d <= limite && d < (dist[n] ?: Double.MAX_VALUE)) {
                    dist[n] = d
                    previo[n] = p
                    cola += d to n
                }
            }
            probar(desde[origen.segmento], origen.metros, -1)
            probar(hasta[origen.segmento], largo[origen.segmento] - origen.metros, -1)
            while (cola.isNotEmpty()) {
                val (d, n) = cola.remove()
                if (d > dist.getValue(n)) continue
                for (s in salidas[n]) probar(if (desde[s] == n) hasta[s] else desde[s], d + largo[s], n)
            }
        }

        private fun directo(d: EnCalle) = d.segmento == origen.segmento
        private fun porDesde(d: EnCalle) = dist[desde[d.segmento]]?.plus(d.metros) ?: Double.MAX_VALUE
        private fun porHasta(d: EnCalle) = dist[hasta[d.segmento]]?.plus(largo[d.segmento] - d.metros) ?: Double.MAX_VALUE

        /** Metros por las calles hasta [destino], o null si no se llega. */
        fun metros(destino: EnCalle): Double? {
            if (directo(destino)) return kotlin.math.abs(destino.metros - origen.metros)
            return minOf(porDesde(destino), porHasta(destino)).takeIf { it <= limite }
        }

        /** Cruces y curvas por los que se pasa hasta [destino], sin incluir los extremos. */
        fun camino(destino: EnCalle): List<XY> {
            if (directo(destino) || metros(destino) == null) return emptyList()
            var n = if (porDesde(destino) <= porHasta(destino)) desde[destino.segmento] else hasta[destino.segmento]
            val lista = ArrayList<XY>()
            while (n >= 0) {
                lista += nodos[n]
                n = previo.getValue(n)
            }
            return lista.asReversed()
        }
    }

    private companion object {
        const val CASILLA = 50.0
    }
}
