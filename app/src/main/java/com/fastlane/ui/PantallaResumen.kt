package com.fastlane.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fastlane.datos.Actividad
import com.fastlane.datos.Almacen
import com.fastlane.datos.Parcial
import com.fastlane.datos.parciales
import com.fastlane.datos.ritmo
import com.fastlane.datos.textoKm
import com.fastlane.datos.textoRitmo
import com.fastlane.datos.textoTiempo
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaResumen(a: Actividad, volver: () -> Unit, borrar: () -> Unit) {
    val puntos by remember(a.id) {
        Almacen.dao.puntos(a.id).map { lista -> lista.map { it.aPunto() } }
    }.collectAsState(initial = emptyList())
    val lista = remember(puntos, a.tiempoMs) { parciales(puntos, a.tiempoMs) }
    // Las barras comparan velocidad: la más larga es el km más rápido.
    val masRapido = lista.minOfOrNull { it.tiempoMs / it.distanciaM } ?: 1.0
    var confirmar by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${a.tipo.nombre} · ${textoFecha(a.id)}") },
                navigationIcon = {
                    IconButton(onClick = volver) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                },
                actions = { IconButton(onClick = { confirmar = true }) { Icon(Icons.Filled.Delete, "Borrar") } },
            )
        },
    ) { margen ->
        Column(Modifier.fillMaxSize().padding(margen)) {
            // El mapa queda fijo, fuera de la lista, para poder moverlo con el dedo.
            MapaRuta(puntos, seguir = false, modifier = Modifier.fillMaxWidth().weight(0.45f))
            LazyColumn(Modifier.fillMaxWidth().weight(0.55f).padding(horizontal = 16.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                        Dato(textoKm(a.distanciaM), "km", Modifier.weight(1f))
                        Dato(textoTiempo(a.tiempoMs), "tiempo", Modifier.weight(1f))
                        Dato(textoRitmo(ritmo(a.distanciaM, a.tiempoMs)), "min/km", Modifier.weight(1f))
                    }
                }
                if (lista.isEmpty()) {
                    item { Text("No se registró recorrido suficiente.", Modifier.padding(vertical = 8.dp)) }
                } else {
                    item { Text("Parciales", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp)) }
                    items(lista) { FilaParcial(it, masRapido) }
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
private fun FilaParcial(p: Parcial, masRapido: Double) {
    val ritmoKm = p.tiempoMs / p.distanciaM
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (p.distanciaM < 1000) textoKm(p.distanciaM) else "${p.km}", Modifier.width(48.dp))
        Text(textoRitmo(ritmoKm), Modifier.width(64.dp))
        Box(Modifier.weight(1f)) {
            Box(
                Modifier
                    .fillMaxWidth((masRapido / ritmoKm).toFloat().coerceIn(0.02f, 1f))
                    .height(16.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
            )
        }
    }
}
