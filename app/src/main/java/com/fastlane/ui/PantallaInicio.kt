package com.fastlane.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.fastlane.datos.FiltroGps
import com.fastlane.datos.Tipo
import com.fastlane.grabacion.Gps
import com.fastlane.grabacion.ServicioGrabacion
import kotlinx.coroutines.delay

@Composable
fun PantallaInicio(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var tipo by rememberSaveable { mutableStateOf(Tipo.CORRER) }
    var permiso by remember { mutableStateOf(Gps.tienePermiso(context)) }
    var denegado by rememberSaveable { mutableStateOf(false) }
    var activado by remember { mutableStateOf(Gps.activado(context)) }
    var precision by remember { mutableStateOf<Float?>(null) }
    var ultima by remember { mutableLongStateOf(0L) }

    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permiso = Gps.tienePermiso(context)
        denegado = !permiso
    }

    // Mientras se ve esta pantalla el GPS va buscando señal, para empezar con buena precisión.
    LifecycleResumeEffect(permiso) {
        permiso = Gps.tienePermiso(context)
        val gps = Gps(context) {
            precision = if (it.hasAccuracy()) it.accuracy else null
            ultima = SystemClock.elapsedRealtime()
        }
        gps.empezar()
        onPauseOrDispose { gps.parar() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            activado = Gps.activado(context)
            if (SystemClock.elapsedRealtime() - ultima > 5_000) precision = null
            delay(1_000)
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("FastLane", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(32.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tipo.entries.forEach {
                FilterChip(selected = it == tipo, onClick = { tipo = it }, label = { Text(it.nombre) })
            }
        }
        Spacer(Modifier.height(40.dp))
        Button(
            onClick = {
                if (permiso) {
                    ServicioGrabacion.iniciar(context, tipo)
                } else {
                    pedir.launch(
                        buildList {
                            add(Manifest.permission.ACCESS_FINE_LOCATION)
                            add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        }.toTypedArray()
                    )
                }
            },
            enabled = !permiso || activado,
            shape = CircleShape,
            modifier = Modifier.size(180.dp),
        ) {
            Text(
                if (permiso) "Empezar" else "Permitir ubicación",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(32.dp))

        val p = precision
        Text(
            when {
                !permiso && denegado -> "Sin la ubicación precisa no se puede medir el recorrido. Actívala en los ajustes de la app."
                !permiso -> "FastLane necesita tu ubicación precisa para medir el recorrido. Los datos se quedan en el móvil."
                !activado -> "La ubicación del móvil está apagada."
                p == null -> "Buscando señal GPS… Puedes empezar ya, pero el principio será menos exacto."
                p <= FiltroGps.PRECISION_MAXIMA -> "GPS listo (±${p.toInt()} m)"
                else -> "Señal GPS débil (±${p.toInt()} m). Mejor a cielo abierto."
            },
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!permiso && denegado) {
            TextButton(onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            }) { Text("Abrir ajustes") }
        } else if (permiso && !activado) {
            TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) {
                Text("Encender ubicación")
            }
        }
    }
}
