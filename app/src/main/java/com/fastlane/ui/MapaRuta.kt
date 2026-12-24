package com.fastlane.ui

import android.graphics.Color
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fastlane.datos.Posicion
import com.fastlane.datos.Punto
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

/** Mapa gratuito con datos de OpenStreetMap, sin clave. */
private const val ESTILO = "https://tiles.openfreemap.org/styles/liberty"

/** Si el mapa no carga (sin internet), fondo liso: la ruta se tiene que ver igual. */
private const val ESTILO_VACIO =
    """{"version":8,"sources":{},"layers":[{"id":"fondo","type":"background","paint":{"background-color":"#ECEDEF"}}]}"""

private const val RUTA = "ruta"
private const val EXTREMOS = "extremos"
private const val MARCA = "marca"

/**
 * Dibuja el recorrido. Con [seguir] la cámara va con el último punto; si no, encuadra la ruta entera.
 * [marca] es un lugar que se señala con un punto azul.
 */
@Composable
fun MapaRuta(puntos: List<Punto>, seguir: Boolean, modifier: Modifier = Modifier, marca: Posicion? = null) {
    val context = LocalContext.current
    val densidad = LocalDensity.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    var mapa by remember { mutableStateOf<MapLibreMap?>(null) }
    var estilo by remember { mutableStateOf<Style?>(null) }
    var encuadrado by remember { mutableStateOf(false) }

    val vista = remember {
        MapLibre.getInstance(context)
        MapView(context).apply {
            onCreate(Bundle())
            var reserva = false
            getMapAsync { m ->
                mapa = m
                m.uiSettings.isRotateGesturesEnabled = false
                m.uiSettings.isTiltGesturesEnabled = false
                addOnDidFailLoadingMapListener {
                    if (estilo == null && !reserva) {
                        reserva = true
                        m.setStyle(Style.Builder().fromJson(ESTILO_VACIO)) { estilo = prepararCapas(it) }
                    }
                }
                m.setStyle(Style.Builder().fromUri(ESTILO)) { estilo = prepararCapas(it) }
            }
        }
    }

    // MapView necesita que se le avise a mano del ciclo de vida de la pantalla.
    DisposableEffect(ciclo, vista) {
        val observador = LifecycleEventObserver { _, evento ->
            when (evento) {
                Lifecycle.Event.ON_START -> vista.onStart()
                Lifecycle.Event.ON_RESUME -> vista.onResume()
                Lifecycle.Event.ON_PAUSE -> vista.onPause()
                Lifecycle.Event.ON_STOP -> vista.onStop()
                else -> Unit
            }
        }
        ciclo.addObserver(observador)
        onDispose {
            ciclo.removeObserver(observador)
            if (ciclo.currentState.isAtLeast(Lifecycle.State.RESUMED)) vista.onPause()
            if (ciclo.currentState.isAtLeast(Lifecycle.State.STARTED)) vista.onStop()
            vista.onDestroy()
        }
    }

    LaunchedEffect(estilo, puntos) {
        val s = estilo ?: return@LaunchedEffect
        val m = mapa ?: return@LaunchedEffect
        dibujar(s, puntos, seguir)
        val ultimo = puntos.lastOrNull() ?: return@LaunchedEffect
        val aqui = LatLng(ultimo.lat, ultimo.lon)
        if (seguir) {
            // La primera vez se acerca; después respeta el zoom que elijas.
            if (encuadrado) m.animateCamera(CameraUpdateFactory.newLatLng(aqui))
            else m.moveCamera(CameraUpdateFactory.newLatLngZoom(aqui, 16.0))
            encuadrado = true
        } else if (!encuadrado) {
            encuadrado = true
            val lugares = puntos.map { LatLng(it.lat, it.lon) }
            if (ultimo.distanciaM < 30) {
                m.moveCamera(CameraUpdateFactory.newLatLngZoom(aqui, 16.0))
            } else {
                val margen = with(densidad) { 36.dp.roundToPx() }
                val limites = LatLngBounds.Builder().includes(lugares).build()
                // Tras medir la vista: sin tamaño no se puede encuadrar.
                vista.post { m.moveCamera(CameraUpdateFactory.newLatLngBounds(limites, margen)) }
            }
        }
    }

    LaunchedEffect(estilo, marca) {
        val lugar = marca?.let { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }
        estilo?.getSourceAs<GeoJsonSource>(MARCA)?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(lugar)))
    }

    AndroidView(factory = { vista }, modifier = modifier)
}

private fun prepararCapas(s: Style): Style {
    s.addSource(GeoJsonSource(RUTA))
    s.addSource(GeoJsonSource(EXTREMOS))
    s.addSource(GeoJsonSource(MARCA))
    s.addLayer(
        LineLayer("ruta-borde", RUTA).withProperties(
            lineColor(Color.WHITE), lineWidth(8f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    s.addLayer(
        LineLayer("ruta-linea", RUTA).withProperties(
            lineColor(Color.rgb(230, 74, 0)), lineWidth(5f),
            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    s.addLayer(
        CircleLayer("extremos-circulo", EXTREMOS).withProperties(
            circleRadius(7f), circleStrokeWidth(3f), circleStrokeColor(Color.WHITE),
            circleColor(org.maplibre.android.style.expressions.Expression.toColor(
                org.maplibre.android.style.expressions.Expression.get("color")
            )),
        )
    )
    s.addLayer(
        CircleLayer("marca-circulo", MARCA).withProperties(
            circleRadius(9f), circleStrokeWidth(3f), circleStrokeColor(Color.WHITE), circleColor(Color.rgb(23, 105, 224)),
        )
    )
    return s
}

private fun dibujar(s: Style, puntos: List<Punto>, seguir: Boolean) {
    // Un trazo por tramo: entre pausas no se dibuja línea.
    val trazos = puntos.groupBy { it.tramo }.values.filter { it.size > 1 }
        .map { tramo -> LineString.fromLngLats(tramo.map { Point.fromLngLat(it.lon, it.lat) }) }
    s.getSourceAs<GeoJsonSource>(RUTA)
        ?.setGeoJson(Feature.fromGeometry(MultiLineString.fromLineStrings(trazos)))

    fun extremo(p: Punto, color: String) = Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat))
        .apply { addStringProperty("color", color) }
    // Verde la salida; el final, azul en marcha (donde estás) y oscuro al terminar.
    val extremos = listOfNotNull(
        puntos.firstOrNull()?.let { extremo(it, "#1B8A3A") },
        puntos.lastOrNull()?.let { extremo(it, if (seguir) "#1769E0" else "#22252A") },
    )
    s.getSourceAs<GeoJsonSource>(EXTREMOS)?.setGeoJson(FeatureCollection.fromFeatures(extremos))
}
