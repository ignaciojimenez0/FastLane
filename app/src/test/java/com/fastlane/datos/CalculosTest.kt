package com.fastlane.datos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class CalculosTest {
    private val metroLat = 1 / 111_195.08

    /** Lectura a [norte] metros del origen. */
    private fun lectura(norte: Double, seg: Double, este: Double = 0.0, precision: Float = 5f, vel: Float? = null) =
        Lectura(40.0 + norte * metroLat, -3.0 + este * metroLat / 0.76604, null, precision, vel, (seg * 1000).toLong())

    private fun punto(m: Double, seg: Double, tramo: Int = 0) = Punto(0.0, 0.0, null, (seg * 1000).toLong(), m, tramo)

    @Test fun `distancia conocida`() {
        // Un grado de latitud son unos 111,2 km.
        assertEquals(111_195.0, distancia(40.0, -3.0, 41.0, -3.0), 5.0)
        assertEquals(0.0, distancia(40.0, -3.0, 40.0, -3.0), 0.0)
    }

    @Test fun `carrera recta a ritmo constante`() {
        val f = FiltroGps(Tipo.CORRER.velocidadMaxima)
        val ps = (0..1000).mapNotNull { f.procesar(lectura(it * 3.0, it.toDouble(), vel = 3f)) }
        assertEquals(3000.0, ps.last().distanciaM, 5.0)
        assertEquals(333.3, ritmo(ps.last().distanciaM, ps.last().tiempoMs)!!, 1.0)
    }

    @Test fun `caminar despacio tambien cuenta`() {
        val f = FiltroGps(Tipo.CAMINAR.velocidadMaxima)
        val ps = (0..600).mapNotNull { f.procesar(lectura(it * 1.0, it.toDouble(), vel = 1f)) }
        assertEquals(600.0, ps.last().distanciaM, 5.0)
    }

    @Test fun `parado con ruido no suma`() {
        val f = FiltroGps(Tipo.CORRER.velocidadMaxima)
        val azar = Random(1)
        val ps = (0..600).mapNotNull {
            f.procesar(lectura(azar.nextGaussian() * 3, it.toDouble(), azar.nextGaussian() * 3, vel = 0.1f))
        }
        assertEquals(0.0, ps.last().distanciaM, 0.0)
    }

    @Test fun `si el movil da siempre velocidad cero se cuenta igual`() {
        val f = FiltroGps(Tipo.CORRER.velocidadMaxima)
        val ps = (0..1000).mapNotNull { f.procesar(lectura(it * 3.0, it.toDouble(), vel = 0f)) }
        assertEquals(3000.0, ps.last().distanciaM, 21.0)
    }

    @Test fun `corriendo con ruido el error es pequeno`() {
        val f = FiltroGps(Tipo.CORRER.velocidadMaxima)
        val azar = Random(2)
        // El error real del GPS cambia poco a poco, no a golpes en cada lectura.
        var n = 0.0
        var e = 0.0
        val ps = (0..1800).mapNotNull {
            n = n * 0.95 + azar.nextGaussian() * 0.5
            e = e * 0.95 + azar.nextGaussian() * 0.5
            f.procesar(lectura(it * 3.0 + n, it.toDouble(), e, vel = 3f))
        }
        assertEquals(5400.0, ps.last().distanciaM, 5400 * 0.03)
    }

    @Test fun `mala precision se descarta`() {
        val f = FiltroGps(12.0)
        assertNull(f.procesar(lectura(0.0, 0.0, precision = 60f)))
        assertNotNull(f.procesar(lectura(0.0, 1.0, precision = 8f)))
    }

    @Test fun `un salto suelto se ignora`() {
        val f = FiltroGps(12.0)
        f.procesar(lectura(0.0, 0.0))
        assertNull(f.procesar(lectura(500.0, 2.0)))
        assertEquals(9.0, f.procesar(lectura(9.0, 3.0))!!.distanciaM, 0.1)
    }

    @Test fun `si el punto malo era el primero se recupera sin sumar el salto`() {
        val f = FiltroGps(12.0)
        f.procesar(lectura(5000.0, 0.0))
        val ps = (1..60).mapNotNull { f.procesar(lectura(it * 3.0, it.toDouble())) }
        assertEquals(1, ps.first().tramo)
        assertEquals(0.0, ps.first().distanciaM, 0.0)
        assertTrue(ps.last().distanciaM in 150.0..180.0)
    }

    @Test fun `lo recorrido en pausa no cuenta`() {
        val f = FiltroGps(12.0)
        f.procesar(lectura(0.0, 0.0))
        f.procesar(lectura(30.0, 10.0))
        f.nuevoTramo()
        val p = f.procesar(lectura(300.0, 10.0))!!
        assertEquals(30.0, p.distanciaM, 0.1)
        assertEquals(1, p.tramo)
        assertEquals(60.0, f.procesar(lectura(330.0, 20.0))!!.distanciaM, 0.1)
    }

    @Test fun `cronometro sin pausas`() {
        var c = Cronometro().arrancar(1000)
        assertEquals(5000, c.tiempo(6000))
        c = c.parar(6000)
        assertEquals(5000, c.tiempo(99_000))
        c = c.arrancar(100_000)
        assertEquals(7000, c.tiempo(102_000))
    }

    @Test fun `parciales con interpolacion y resto`() {
        val ps = listOf(punto(0.0, 0.0), punto(990.0, 297.0), punto(1010.0, 303.0), punto(2500.0, 750.0))
        val r = parciales(ps, 760_000)
        assertEquals(3, r.size)
        assertEquals(300_000.0, r[0].tiempoMs.toDouble(), 2.0)
        assertEquals(300_000.0, r[1].tiempoMs.toDouble(), 2.0)
        assertEquals(500.0, r[2].distanciaM, 0.01)
        assertEquals(760_000, r.sumOf { it.tiempoMs })
    }

    @Test fun `parciales sin datos`() {
        assertTrue(parciales(emptyList(), 0).isEmpty())
        assertTrue(parciales(listOf(punto(0.0, 0.0)), 5000).isEmpty())
    }

    @Test fun `varios km de golpe tras un tunel`() {
        val r = parciales(listOf(punto(0.0, 0.0), punto(3000.0, 900.0)), 900_000)
        assertEquals(listOf(300_000L, 300_000L, 300_000L), r.map { it.tiempoMs })
    }

    @Test fun `ritmo actual usa solo lo reciente y se borra al parar`() {
        val ps = (0..100).map { punto(it * 2.0, it.toDouble()) } + (101..130).map { punto(200 + (it - 100) * 4.0, it.toDouble()) }
        assertEquals(250.0, ritmoActual(ps, 130_000)!!, 1.0)
        assertNull(ritmoActual(ps, 160_000))
        assertNull(ritmoActual(emptyList(), 0))
    }

    @Test fun `formatos`() {
        assertEquals("00:00", textoTiempo(0))
        assertEquals("25:10", textoTiempo(1_510_999))
        assertEquals("1:02:03", textoTiempo(3_723_000))
        assertEquals("4,99", textoKm(4999.0))
        assertEquals("5,00", textoKm(5000.0))
        assertEquals("5:12", textoRitmo(312.0))
        assertEquals("6:00", textoRitmo(359.7))
        assertEquals("–:––", textoRitmo(null))
    }
}
