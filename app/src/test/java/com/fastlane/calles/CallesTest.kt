package com.fastlane.calles

import com.fastlane.datos.Posicion
import com.fastlane.datos.Punto
import com.fastlane.datos.distancia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs

/** Ciudad de prueba: 11 x 11 calles en cuadrícula, cada 100 m. */
class CallesTest {
    private val m = 1 / 111_195.08
    private val mLon = m / 0.7660444
    private fun pos(x: Double, y: Double) = Posicion(40 + y * m, -3 + x * mLon)
    private fun nodo(i: Int, j: Int) = (i * 100 + j).toLong()

    private val red = RedCalles(
        (0..10).flatMap { i ->
            listOf(
                Via(LongArray(11) { nodo(it, i) }, DoubleArray(11) { pos(0.0, i * 100.0).lat }, DoubleArray(11) { pos(it * 100.0, 0.0).lon }),
                Via(LongArray(11) { nodo(i, it) }, DoubleArray(11) { pos(0.0, it * 100.0).lat }, DoubleArray(11) { pos(i * 100.0, 0.0).lon }),
            )
        }
    )

    /** Recorre las [esquinas] a 3 m/s, un punto cada 2 s, con error de GPS que cambia poco a poco. */
    private fun grabar(vararg esquinas: Pair<Double, Double>, ruido: Double = 0.0, tramo: Int = 0): List<Punto> {
        val azar = Random(3)
        var ex = 0.0
        var ey = 0.0
        val l = ArrayList<Punto>()
        var t = 0L
        for ((a, b) in esquinas.toList().zipWithNext()) {
            val largo = abs(a.first - b.first) + abs(a.second - b.second)
            val n = (largo / 6).toInt()
            for (i in 0 until n) {
                ex = ex * 0.9 + azar.nextGaussian() * ruido * 0.43
                ey = ey * 0.9 + azar.nextGaussian() * ruido * 0.43
                val p = pos(a.first + (b.first - a.first) * i / n + ex, a.second + (b.second - a.second) * i / n + ey)
                val d = l.lastOrNull()?.let { it.distanciaM + distancia(it.lat, it.lon, p.lat, p.lon) } ?: 0.0
                l += Punto(p.lat, p.lon, null, t, d, tramo)
                t += 2000
            }
        }
        return l
    }

    private fun comprobar(ps: List<Punto>) {
        for ((a, b) in ps.zipWithNext()) {
            assertTrue("distancia", b.distanciaM >= a.distanciaM)
            assertTrue("tiempo", b.tiempoMs >= a.tiempoMs)
            val d = if (a.tramo == b.tramo) distancia(a.lat, a.lon, b.lat, b.lon) else 0.0
            assertEquals(d, b.distanciaM - a.distanciaM, 0.01)
        }
    }

    @Test fun `sigue las calles y dobla en las esquinas`() {
        val gps = grabar(50.0 to 0.0, 300.0 to 0.0, 300.0 to 400.0, 800.0 to 400.0, ruido = 5.0)
        val r = ajustarACalles(gps, red)
        comprobar(r.puntos)
        assertEquals(1150.0, r.distanciaM, 20.0)
        assertEquals(gps.first().tiempoMs, r.puntos.first().tiempoMs)
        assertEquals(gps.last().tiempoMs, r.puntos.last().tiempoMs)
        // Pasa por la esquina exacta.
        val esquina = pos(300.0, 400.0)
        assertTrue(r.puntos.any { distancia(it.lat, it.lon, esquina.lat, esquina.lon) < 1 })
    }

    @Test fun `ida y vuelta por la misma calle no se pierde`() {
        val r = ajustarACalles(grabar(50.0 to 0.0, 460.0 to 0.0, 50.0 to 0.0, ruido = 4.0), red)
        comprobar(r.puntos)
        assertEquals(820.0, r.distanciaM, 30.0)
    }

    @Test fun `en el campo se quedan los puntos del GPS`() {
        val gps = grabar(1200.0 to 1200.0, 1500.0 to 1200.0, 1500.0 to 1500.0)
        val r = ajustarACalles(gps, red)
        assertEquals(gps.last().distanciaM, r.distanciaM, 1.0)
        assertEquals(gps.size, r.puntos.size)
    }

    @Test fun `las pausas siguen siendo tramos separados`() {
        val a = grabar(0.0 to 0.0, 200.0 to 0.0)
        val b = grabar(500.0 to 500.0, 700.0 to 500.0, tramo = 1)
            .map { it.copy(tiempoMs = it.tiempoMs + a.last().tiempoMs, distanciaM = it.distanciaM + a.last().distanciaM) }
        val r = ajustarACalles(a + b, red)
        comprobar(r.puntos)
        assertEquals(setOf(0, 1), r.puntos.map { it.tramo }.toSet())
        assertEquals(388.0, r.distanciaM, 10.0)
    }

    @Test fun `quita picos cortos y respeta las vueltas de verdad`() {
        fun v(x: Double, y: Double, t: Double) = Vertice(XY(x, y), t)
        fun largo(l: List<Vertice>) = l.zipWithNext().sumOf { (a, b) -> a.pos.a(b.pos) }
        val pico = listOf(v(0.0, 0.0, 0.0), v(50.0, 0.0, 1.0), v(50.0, 10.0, 2.0), v(50.0, 0.0, 3.0), v(100.0, 0.0, 4.0))
        assertEquals(100.0, largo(quitarPicos(pico)), 2.5)
        val vuelta = listOf(v(0.0, 0.0, 0.0), v(50.0, 0.0, 1.0), v(100.0, 0.0, 2.0), v(50.0, 0.0, 3.0), v(0.0, 0.0, 4.0))
        assertEquals(200.0, largo(quitarPicos(vuelta)), 0.0)
    }

    private fun arrastrar(r: RutaCalles, desde: Posicion, hasta: Posicion) =
        arrastrar(r, Arrastre(lugarMasCercano(r.puntos, desde)!!, hasta, 15.0), red)

    private fun pasaPor(r: RutaCalles, p: Posicion) = lugarMasCercano(r.puntos, p)!!.separacionM < 1

    @Test fun `arrastrar lleva la ruta a la calle paralela`() {
        val r = ajustarACalles(grabar(0.0 to 0.0, 1000.0 to 0.0), red)
        val n = arrastrar(r, pos(500.0, 0.0), pos(510.0, 95.0))
        comprobar(n.puntos)
        assertEquals(1, n.fijos.size)
        assertTrue(pasaPor(n, pos(510.0, 100.0)))
        assertEquals(r.distanciaM + 200, n.distanciaM, 1.0)
        assertEquals(r.puntos.first(), n.puntos.first())
        assertEquals(r.puntos.last().tiempoMs, n.puntos.last().tiempoMs)
    }

    @Test fun `lo colocado a mano se respeta y se puede volver a mover`() {
        val r = ajustarACalles(grabar(0.0 to 0.0, 1000.0 to 0.0), red)
        val uno = arrastrar(r, pos(300.0, 0.0), pos(350.0, 100.0))
        val dos = arrastrar(uno, pos(700.0, 0.0), pos(650.0, 100.0))
        comprobar(dos.puntos)
        assertEquals(2, dos.fijos.size)
        assertTrue(pasaPor(dos, pos(350.0, 100.0)) && pasaPor(dos, pos(650.0, 100.0)))
        // Coger el primero lo mueve; no añade un tercero.
        val tres = arrastrar(dos, pos(350.0, 100.0), pos(350.0, 200.0))
        comprobar(tres.puntos)
        assertEquals(2, tres.fijos.size)
        assertTrue(pasaPor(tres, pos(350.0, 200.0)) && pasaPor(tres, pos(650.0, 100.0)))
    }

    @Test fun `se pueden mover la salida y la llegada`() {
        val r = ajustarACalles(grabar(200.0 to 0.0, 800.0 to 0.0), red)
        val i = arrastrar(r, pos(200.0, 0.0), pos(100.0, 0.0))
        comprobar(i.puntos)
        assertEquals(r.distanciaM + 100, i.distanciaM, 1.0)
        val f = arrastrar(i, pos(794.0, 0.0), pos(900.0, 0.0))
        comprobar(f.puntos)
        assertEquals(800.0, f.distanciaM, 1.0)
        assertEquals(setOf(0, f.puntos.lastIndex), f.fijos)
    }

    @Test fun `fuera de las calles se une en linea recta`() {
        val r = ajustarACalles(grabar(0.0 to 0.0, 1000.0 to 0.0), red)
        val n = arrastrar(r, pos(450.0, 0.0), pos(450.0, 50.0))
        comprobar(n.puntos)
        assertTrue(pasaPor(n, pos(450.0, 50.0)))
        assertTrue(n.distanciaM - r.distanciaM in 10.0..60.0)
    }
}
