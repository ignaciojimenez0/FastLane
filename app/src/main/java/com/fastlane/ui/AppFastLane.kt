package com.fastlane.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.fastlane.calles.DescargaCalles
import com.fastlane.datos.Actividad
import com.fastlane.datos.Almacen
import com.fastlane.grabacion.Grabador

@Composable
fun AppFastLane() {
    val context = LocalContext.current
    val grabacion by Grabador.actual.collectAsState()
    val recienTerminada by Grabador.recienTerminada.collectAsState()
    // null = todavía cargando.
    val actividades by remember { Almacen.dao.terminadas() }.collectAsState(initial = null as List<Actividad>?)
    var enHistorial by rememberSaveable { mutableStateOf(false) }
    var abierta by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(recienTerminada) {
        recienTerminada?.let {
            abierta = it
            Grabador.recienTerminada.value = null
        }
    }

    grabacion?.let {
        PantallaEnMarcha(it)
        return
    }

    val actividad = abierta?.let { id -> actividades?.find { it.id == id } }
    if (actividad != null) {
        BackHandler { abierta = null }
        PantallaResumen(actividad, volver = { abierta = null }, borrar = {
            abierta = null
            Almacen.escribir { borrar(actividad.id) }
            DescargaCalles.olvidar(context, actividad.id)
        })
        return
    }

    BackHandler(enabled = enHistorial) { enHistorial = false }
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = !enHistorial, onClick = { enHistorial = false },
                    icon = { Icon(Icons.Filled.Home, null) }, label = { Text("Inicio") },
                )
                NavigationBarItem(
                    selected = enHistorial, onClick = { enHistorial = true },
                    icon = { Icon(Icons.Filled.DateRange, null) }, label = { Text("Historial") },
                )
            }
        },
    ) { margen ->
        if (enHistorial) PantallaHistorial(actividades, { abierta = it }, Modifier.padding(margen))
        else PantallaInicio(Modifier.padding(margen))
    }
}
