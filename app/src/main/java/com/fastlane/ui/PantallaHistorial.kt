package com.fastlane.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fastlane.datos.Actividad
import com.fastlane.datos.Tipo
import com.fastlane.datos.ritmo
import com.fastlane.datos.textoKm
import com.fastlane.datos.textoRitmo
import com.fastlane.datos.textoTiempo
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val FECHA = DateTimeFormatter.ofPattern("d MMM yyyy, H:mm", Locale.forLanguageTag("es-ES"))

fun textoFecha(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(FECHA)

private fun inicioSemana(): Long = LocalDate.now()
    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

@Composable
fun PantallaHistorial(actividades: List<Actividad>?, abrir: (Long) -> Unit, modifier: Modifier = Modifier) {
    var filtro by rememberSaveable { mutableStateOf<Tipo?>(null) }
    if (actividades == null) return
    val visibles = actividades.filter { filtro == null || it.tipo == filtro }
    val lunes = inicioSemana()
    val semana = visibles.filter { it.id >= lunes }

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            Text("Esta semana", style = MaterialTheme.typography.titleMedium)
            Text("${textoKm(semana.sumOf { it.distanciaElegidaM })} km", style = MaterialTheme.typography.displaySmall)
            Text(
                "${semana.size} ${if (semana.size == 1) "actividad" else "actividades"} - ${textoTiempo(semana.sumOf { it.tiempoMs })}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = filtro == null, onClick = { filtro = null }, label = { Text("Todo") })
                Tipo.entries.forEach {
                    FilterChip(selected = filtro == it, onClick = { filtro = it }, label = { Text(it.nombre) })
                }
            }
        }
        if (visibles.isEmpty()) {
            Text("Todavía no hay actividades.", Modifier.padding(16.dp))
        }
        LazyColumn {
            items(visibles, key = { it.id }) { a ->
                ListItem(
                    modifier = Modifier.clickable { abrir(a.id) },
                    overlineContent = { Text("${a.tipo.nombre} - ${textoFecha(a.id)}") },
                    headlineContent = { Text("${textoKm(a.distanciaElegidaM)} km") },
                    supportingContent = {
                        Text("${textoTiempo(a.tiempoMs)} - ${textoRitmo(ritmo(a.distanciaElegidaM, a.tiempoMs))} /km")
                    },
                )
                HorizontalDivider()
            }
        }
    }
}
