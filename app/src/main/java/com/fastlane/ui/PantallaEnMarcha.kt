package com.fastlane.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fastlane.datos.FiltroGps
import com.fastlane.datos.ritmo
import com.fastlane.datos.ritmoActual
import com.fastlane.datos.textoKm
import com.fastlane.datos.textoRitmo
import com.fastlane.datos.textoTiempo
import com.fastlane.grabacion.Grabacion
import com.fastlane.grabacion.Grabador
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PantallaEnMarcha(g: Grabacion) {
    val ahora by produceState(SystemClock.elapsedRealtime()) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    val tiempo = g.crono.tiempo(ahora)
    val sinSenal = ahora - g.ultimaLectura > 10_000 || (g.precisionM ?: Float.MAX_VALUE) > FiltroGps.PRECISION_MAXIMA

    Scaffold { margen ->
        Column(Modifier.fillMaxSize().padding(margen)) {
            Text(
                when {
                    g.pausada -> "En pausa"
                    sinSenal -> "Sin buena señal GPS"
                    else -> g.tipo.nombre
                },
                style = MaterialTheme.typography.titleMedium,
                color = if (g.pausada || sinSenal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            Text(
                textoTiempo(tiempo),
                fontSize = 68.sp,
                lineHeight = 76.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                Dato(textoKm(g.distanciaM), "km", Modifier.weight(1f))
                Dato(
                    textoRitmo(if (g.pausada) null else ritmoActual(g.puntos, tiempo)),
                    "ritmo actual", Modifier.weight(1f),
                )
                Dato(textoRitmo(ritmo(g.distanciaM, tiempo)), "ritmo medio", Modifier.weight(1f))
            }
            MapaRuta(g.puntos, seguir = true, modifier = Modifier.fillMaxWidth().weight(1f))
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = { if (g.pausada) Grabador.reanudar() else Grabador.pausar() },
                    modifier = Modifier.weight(1f).height(64.dp),
                ) { Text(if (g.pausada) "Reanudar" else "Pausar", style = MaterialTheme.typography.titleMedium) }
                BotonMantener("Mantén para terminar", Modifier.weight(1f).height(64.dp)) { Grabador.terminar() }
            }
        }
    }
}

@Composable
fun Dato(valor: String, etiqueta: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(valor, fontSize = 30.sp, maxLines = 1)
        Text(
            etiqueta, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}

/** Botón que se rellena mientras se mantiene pulsado y actúa al completarse (1 segundo). */
@Composable
private fun BotonMantener(texto: String, modifier: Modifier = Modifier, alCompletar: () -> Unit) {
    val avance = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onLongClick(label = "Terminar") { alCompletar(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val relleno = scope.launch {
                        avance.animateTo(1f, tween(1000, easing = LinearEasing))
                        alCompletar()
                    }
                    tryAwaitRelease()
                    relleno.cancel()
                    scope.launch { avance.animateTo(0f, tween(150)) }
                })
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(avance.value).background(MaterialTheme.colorScheme.primaryContainer))
        Text(
            texto, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        )
    }
}
