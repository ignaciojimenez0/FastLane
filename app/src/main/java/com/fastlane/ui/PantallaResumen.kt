package com.fastlane.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fastlane.calles.DescargaCalles
import com.fastlane.calles.ErrorCalles
import com.fastlane.calles.RedCalles
import com.fastlane.calles.RutaCalles
import com.fastlane.calles.ajustarACalles
import com.fastlane.calles.arrastrar
import com.fastlane.datos.Actividad
import com.fastlane.datos.Almacen
import com.fastlane.datos.Parcial
import com.fastlane.datos.Posicion
import com.fastlane.datos.Punto
import com.fastlane.datos.PuntoRitmo
import com.fastlane.datos.curvaRitmo
import com.fastlane.datos.parciales
import com.fastlane.datos.posicionEn
import com.fastlane.datos.ritmo
import com.fastlane.datos.textoKm
import com.fastlane.datos.textoRitmo
import com.fastlane.datos.textoTiempo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Retoque de la ruta por calles: la última versión de [pasos] es la que se ve; el resto, para deshacer. */
private class Retoque(val red: RedCalles, val pasos: List<RutaCalles>) {
    fun con(ruta: RutaCalles) = Retoque(red, pasos + ruta)
    fun deshacer() = Retoque(red, pasos.dropLast(1))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaResumen(a: Actividad, volver: () -> Unit, borrar: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val gps by remember(a.id) {
        Almacen.dao.puntos(a.id).map { lista -> lista.map { it.aPunto() } }
    }.collectAsState(initial = emptyList())
    val guardada by remember(a.id) {
        Almacen.dao.puntosCalles(a.id).map { l ->
            RutaCalles(
                l.map { Punto(it.lat, it.lon, null, it.tiempoMs, it.distanciaM, it.tramo) },
                l.indices.filter { l[it].fijo }.toSet(),
            )
        }
    }.collectAsState(initial = RutaCalles(emptyList()))

    var retoque by remember { mutableStateOf<Retoque?>(null) }
    var trabajando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmar by remember { mutableStateOf(false) }

    val ruta = retoque?.pasos?.last() ?: guardada.takeIf { a.porCalles && it.puntos.isNotEmpty() }
    val puntos = ruta?.puntos ?: gps
    val distanciaM = ruta?.distanciaM ?: a.distanciaM
    val lista = remember(puntos, a.tiempoMs) { parciales(puntos, a.tiempoMs) }
    val curva = remember(puntos) { curvaRitmo(puntos) }
    // Punto tocado en el gráfico: se señala también en el mapa.
    var elegido by remember(curva) { mutableStateOf<PuntoRitmo?>(null) }

    /** Trabajo largo fuera del hilo de la pantalla, de uno en uno. */
    fun trabajar(accion: suspend () -> Unit) {
        if (trabajando) return
        trabajando = true
        error = null
        scope.launch {
            try {
                accion()
            } catch (e: ErrorCalles) {
                error = e.message
            } finally {
                trabajando = false
            }
        }
    }
    suspend fun red() = withContext(Dispatchers.IO) { RedCalles(DescargaCalles.obtener(context, a.id, gps)) }
    fun ponerPorCalles() {
        if (guardada.puntos.isNotEmpty()) {
            Almacen.escribir { elegir(a.id, true) }
        } else {
            trabajar {
                val red = red()
                if (red.vacia) throw ErrorCalles("No hay calles en esta zona.")
                val nueva = withContext(Dispatchers.Default) { ajustarACalles(gps, red) }
                Almacen.escribir { guardarCalles(a.id, nueva) }
            }
        }
    }

    BackHandler(enabled = retoque != null) { retoque = null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (retoque != null) "Retocar ruta" else "${a.tipo.nombre} - ${textoFecha(a.id)}") },
                navigationIcon = {
                    IconButton(onClick = { if (retoque != null) retoque = null else volver() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver")
                    }
                },
                actions = {
                    if (retoque == null) IconButton(onClick = { confirmar = true }) { Icon(Icons.Filled.Delete, "Borrar") }
                },
            )
        },
    ) { margen ->
        Column(Modifier.fillMaxSize().padding(margen)) {
            // El mapa queda fijo, fuera de la lista, para poder moverlo con el dedo.
            MapaRuta(
                puntos, seguir = false,
                modifier = Modifier.fillMaxWidth().weight(if (retoque != null) 0.75f else 0.45f),
                marca = elegido?.let { posicionEn(puntos, it.distanciaM) },
                fijos = remember(ruta, retoque != null) {
                    if (retoque == null) emptyList() else ruta!!.fijos.map { Posicion(ruta.puntos[it].lat, ruta.puntos[it].lon) }
                },
                alArrastrar = retoque?.let { r ->
                    { gesto ->
                        trabajar {
                            val nueva = withContext(Dispatchers.Default) { arrastrar(r.pasos.last(), gesto, r.red) }
                            if (retoque === r) retoque = r.con(nueva)
                        }
                    }
                },
            )
            if (trabajando) LinearProgressIndicator(Modifier.fillMaxWidth())

            retoque?.let { r ->
                PanelRetoque(
                    r.pasos.last().distanciaM, trabajando, puedeDeshacer = r.pasos.size > 1,
                    deshacer = { retoque = r.deshacer() },
                    recalcular = {
                        trabajar {
                            val nueva = withContext(Dispatchers.Default) { ajustarACalles(gps, r.red) }
                            if (retoque === r) retoque = r.con(nueva)
                        }
                    },
                    cancelar = { retoque = null },
                    guardar = {
                        val final = r.pasos.last()
                        Almacen.escribir { guardarCalles(a.id, final) }
                        retoque = null
                    },
                )
                return@Column
            }

            LazyColumn(Modifier.fillMaxWidth().weight(0.55f).padding(horizontal = 16.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp)) {
                        Dato(textoKm(distanciaM), "km", Modifier.weight(1f))
                        Dato(textoTiempo(a.tiempoMs), "tiempo", Modifier.weight(1f))
                        Dato(textoRitmo(ritmo(distanciaM, a.tiempoMs)), "min/km", Modifier.weight(1f))
                    }
                }
                if (lista.isEmpty()) {
                    item { Text("No se registró recorrido suficiente.", Modifier.padding(vertical = 8.dp)) }
                } else {
                    item {
                        Row(
                            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = ruta == null, enabled = !trabajando,
                                onClick = { Almacen.escribir { elegir(a.id, false) } }, label = { Text("GPS") },
                            )
                            FilterChip(
                                selected = ruta != null, enabled = !trabajando,
                                onClick = { if (ruta == null) ponerPorCalles() }, label = { Text("Por calles") },
                            )
                            if (ruta != null) {
                                TextButton(enabled = !trabajando, onClick = {
                                    trabajar { retoque = Retoque(red(), listOf(ruta)) }
                                }) { Text("Retocar") }
                            }
                        }
                        val aviso = error ?: "Buscando las calles de la zona. Tu recorrido no sale del móvil.".takeIf { trabajando }
                        if (aviso != null) {
                            Text(
                                aviso, style = MaterialTheme.typography.bodyMedium,
                                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    if (curva.isNotEmpty()) item { GraficoRitmo(curva, elegido, { elegido = it }, Modifier.fillMaxWidth().padding(bottom = 20.dp)) }
                    item { Text("Parciales (min/km)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp)) }
                    items(lista) { FilaParcial(it) }
                }
            }
        }
    }

    if (confirmar) {
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text("¿Borrar esta actividad?") },
            text = { Text("Se borrará con su recorrido y no se podrá recuperar.") },
            confirmButton = { TextButton(onClick = { confirmar = false; borrar() }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
internal fun PanelRetoque(
    distanciaM: Double, trabajando: Boolean, puedeDeshacer: Boolean,
    deshacer: () -> Unit, recalcular: () -> Unit, cancelar: () -> Unit, guardar: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("${textoKm(distanciaM)} km", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Acerca el mapa, toca la línea y arrástrala hasta la calle correcta. Fuera de la línea, mueves el mapa.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row {
            TextButton(onClick = deshacer, enabled = puedeDeshacer && !trabajando) { Text("Deshacer") }
            TextButton(onClick = recalcular, enabled = !trabajando) { Text("Volver a calcular") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = cancelar, Modifier.weight(1f)) { Text("Cancelar") }
            Button(onClick = guardar, Modifier.weight(1f), enabled = puedeDeshacer && !trabajando) { Text("Guardar") }
        }
    }
}

@Composable
private fun FilaParcial(p: Parcial) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        // El último, si está incompleto, muestra hasta dónde llegaste (4,63), no lo que mide (0,63).
        Text("${if (p.distanciaM < 1000) textoKm((p.km - 1) * 1000 + p.distanciaM) else p.km} km", Modifier.width(96.dp))
        Text(textoRitmo(p.tiempoMs / p.distanciaM))
    }
}
