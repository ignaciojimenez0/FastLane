package com.fastlane.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.fastlane.datos.PuntoRitmo
import com.fastlane.datos.pasoEje
import com.fastlane.datos.textoKm
import com.fastlane.datos.textoRitmo
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

private val PASOS_RITMO = listOf(15.0, 30.0, 60.0, 120.0, 300.0, 600.0)
private val PASOS_KM = listOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0)
private val MARGEN_IZQUIERDO = 48.dp
private val MARGEN_DERECHO = 12.dp

/** Línea del ritmo (vertical, min/km) según la distancia (horizontal, km). Más arriba = más rápido. */
@Composable
fun GraficoRitmo(
    curva: List<PuntoRitmo>,
    elegido: PuntoRitmo?,
    alElegir: (PuntoRitmo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val medidor = rememberTextMeasurer()
    val colores = MaterialTheme.colorScheme
    val letra = MaterialTheme.typography.bodySmall.copy(color = colores.onSurfaceVariant)

    val totalKm = curva.last().distanciaM / 1000
    val rapido = curva.minOf { it.segPorKm }
    val lento = curva.maxOf { it.segPorKm }
    // Al menos un minuto de rango: si no, un ritmo constante parecería una montaña rusa.
    val centro = (rapido + lento) / 2
    val medioRango = max(30.0, (lento - rapido) / 2)
    val pasoRitmo = pasoEje(medioRango * 2, 4, PASOS_RITMO)
    val arriba = max(0.0, floor((centro - medioRango) / pasoRitmo) * pasoRitmo)
    val abajo = ceil((centro + medioRango) / pasoRitmo) * pasoRitmo
    val pasoKm = pasoEje(totalKm, 6, PASOS_KM)

    Column(modifier) {
        Text("Ritmo (min/km)", style = MaterialTheme.typography.titleMedium)
        Text(
            elegido?.let { "Km ${textoKm(it.distanciaM)}: ${textoRitmo(it.segPorKm)} min/km" }
                ?: "Desliza el dedo para ver el ritmo y el lugar",
            style = MaterialTheme.typography.bodyMedium,
            color = if (elegido == null) colores.onSurfaceVariant else colores.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .semantics {
                    contentDescription = "Gráfico del ritmo por distancia. El más rápido, " +
                        "${textoRitmo(rapido)} por km; el más lento, ${textoRitmo(lento)} por km."
                }
                .pointerInput(curva) { detectTapGestures { alElegir(masCercano(curva, it.x, size.width, this)) } }
                // Solo el arrastre horizontal: el vertical sigue moviendo la pantalla.
                .pointerInput(curva) {
                    detectHorizontalDragGestures { cambio, _ ->
                        alElegir(masCercano(curva, cambio.position.x, size.width, this))
                    }
                },
        ) {
            val izq = MARGEN_IZQUIERDO.toPx()
            val der = size.width - MARGEN_DERECHO.toPx()
            val alto0 = 8.dp.toPx()
            val base = size.height - 24.dp.toPx()
            fun x(metros: Double) = (izq + (der - izq) * (metros / 1000 / totalKm)).toFloat()
            fun y(ritmo: Double) = (alto0 + (base - alto0) * ((ritmo - arriba) / (abajo - arriba))).toFloat()

            var r = arriba
            while (r <= abajo + 0.1) {
                drawLine(colores.outlineVariant, Offset(izq, y(r)), Offset(der, y(r)), 1.dp.toPx())
                val t = medidor.measure(textoRitmo(r), letra)
                drawText(t, topLeft = Offset(izq - t.size.width - 8.dp.toPx(), y(r) - t.size.height / 2f))
                r += pasoRitmo
            }
            for (i in 0..floor(totalKm / pasoKm + 1e-6).toInt()) {
                val km = i * pasoKm
                val numero = if (pasoKm < 1) textoKm(km * 1000 + 0.01).dropLast(1) else km.toInt().toString()
                val t = medidor.measure(if (i == 0) "0 km" else numero, letra)
                val cx = (x(km * 1000) - t.size.width / 2f).coerceAtMost(size.width - t.size.width)
                drawText(t, topLeft = Offset(cx, base + 6.dp.toPx()))
            }

            elegido?.let {
                drawLine(colores.outline, Offset(x(it.distanciaM), alto0), Offset(x(it.distanciaM), base), 1.dp.toPx())
            }
            val linea = Path()
            curva.forEachIndexed { i, p ->
                if (i == 0) linea.moveTo(x(p.distanciaM), y(p.segPorKm)) else linea.lineTo(x(p.distanciaM), y(p.segPorKm))
            }
            drawPath(linea, colores.primary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            elegido?.let {
                val c = Offset(x(it.distanciaM), y(it.segPorKm))
                drawCircle(colores.surface, 7.dp.toPx(), c)
                drawCircle(colores.primary, 5.dp.toPx(), c)
            }
        }
    }
}

private fun masCercano(curva: List<PuntoRitmo>, x: Float, ancho: Int, d: androidx.compose.ui.unit.Density): PuntoRitmo {
    val izq = with(d) { MARGEN_IZQUIERDO.toPx() }
    val der = ancho - with(d) { MARGEN_DERECHO.toPx() }
    val metros = curva.last().distanciaM * ((x - izq) / (der - izq)).coerceIn(0f, 1f)
    return curva.minBy { abs(it.distanciaM - metros) }
}
