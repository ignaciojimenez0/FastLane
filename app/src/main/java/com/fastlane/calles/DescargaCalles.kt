package com.fastlane.calles

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import com.fastlane.datos.Punto
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.cos
import kotlin.math.floor

/** Fallo que se le puede enseñar al usuario tal cual. */
class ErrorCalles(mensaje: String) : Exception(mensaje)

/**
 * Descarga las calles de OpenStreetMap (servidores públicos Overpass). Solo se piden cuadrículas de
 * alrededor de 1 km: el recorrido no sale del móvil.
 */
object DescargaCalles {
    private val SERVIDORES = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
    )
    private const val LADO = 0.01 // grados
    private const val MARGEN_M = 300.0
    private const val MAXIMO_CUADRICULAS = 80
    private const val SIN_USAR =
        "motorway|motorway_link|construction|proposed|raceway|abandoned|razed|platform|corridor|elevator|bus_guideway"

    /** Las calles de alrededor del recorrido. La primera vez necesita internet; luego quedan guardadas. */
    fun obtener(context: Context, id: Long, puntos: List<Punto>): List<Via> {
        val archivo = archivo(context, id)
        if (archivo.exists()) {
            try {
                return leer(archivo)
            } catch (_: IOException) {
                archivo.delete()
            }
        }
        val zonas = cuadriculas(puntos)
        if (zonas.size > MAXIMO_CUADRICULAS) throw ErrorCalles("El recorrido abarca una zona demasiado grande.")
        val consulta = consulta(zonas)
        // Son servidores públicos y a ratos están saturados: dos vueltas, con una pausa en medio.
        for ((intento, servidor) in (SERVIDORES + SERVIDORES).withIndex()) {
            if (intento == SERVIDORES.size) Thread.sleep(4_000)
            try {
                return pedir(servidor, consulta).also { guardar(archivo, it) }
            } catch (_: IOException) {
                // Se prueba con el siguiente servidor.
            } catch (_: IllegalStateException) {
                // Respuesta que no es el JSON esperado: igual.
            }
        }
        throw ErrorCalles("No se han podido descargar las calles. Comprueba la conexión o prueba más tarde.")
    }

    fun olvidar(context: Context, id: Long) {
        archivo(context, id).delete()
    }

    private fun archivo(context: Context, id: Long) = File(context.cacheDir, "calles-$id.bin")

    internal fun cuadriculas(puntos: List<Punto>): Set<Pair<Int, Int>> {
        val zonas = LinkedHashSet<Pair<Int, Int>>()
        for (p in puntos) {
            val dLat = MARGEN_M / 111_195
            val dLon = dLat / cos(Math.toRadians(p.lat))
            for (la in listOf(p.lat - dLat, p.lat + dLat)) for (lo in listOf(p.lon - dLon, p.lon + dLon))
                zonas += floor(la / LADO).toInt() to floor(lo / LADO).toInt()
        }
        return zonas
    }

    internal fun consulta(zonas: Set<Pair<Int, Int>>) = buildString {
        append("[out:json][timeout:40];(")
        for ((la, lo) in zonas) {
            append("way[highway][highway!~\"^($SIN_USAR)$\"]")
            append(String.format(Locale.ROOT, "(%.2f,%.2f,%.2f,%.2f);", la * LADO, lo * LADO, (la + 1) * LADO, (lo + 1) * LADO))
        }
        append(");out skel geom qt;")
    }

    private fun pedir(servidor: String, consulta: String): List<Via> {
        val c = URL(servidor).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.doOutput = true
            c.setRequestProperty("User-Agent", "FastLane-Android/1.0")
            c.setRequestProperty("Accept-Encoding", "gzip")
            c.outputStream.use { it.write("data=${URLEncoder.encode(consulta, "UTF-8")}".toByteArray()) }
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val entrada = if (c.contentEncoding == "gzip") GZIPInputStream(c.inputStream) else c.inputStream
            return entrada.use { interpretar(it) }
        } finally {
            c.disconnect()
        }
    }

    /** Se lee sobre la marcha: en una ciudad grande son muchos megas para tenerlos enteros en memoria. */
    internal fun interpretar(entrada: InputStream): List<Via> {
        val vias = ArrayList<Via>()
        val r = JsonReader(entrada.bufferedReader())
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "elements" -> {
                r.beginArray()
                while (r.hasNext()) leerVia(r)?.let { vias += it }
                r.endArray()
            }
            // Overpass avisa así de que ha cortado la respuesta a medias.
            "remark" -> throw IOException(r.nextString())
            else -> r.skipValue()
        }
        r.endObject()
        return vias
    }

    private fun leerVia(r: JsonReader): Via? {
        val nodos = ArrayList<Long>()
        val lat = ArrayList<Double>()
        val lon = ArrayList<Double>()
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "nodes" -> {
                r.beginArray()
                while (r.hasNext()) nodos += r.nextLong()
                r.endArray()
            }
            "geometry" -> {
                r.beginArray()
                while (r.hasNext()) {
                    if (r.peek() == JsonToken.NULL) throw IOException("Geometría incompleta")
                    r.beginObject()
                    while (r.hasNext()) when (r.nextName()) {
                        "lat" -> lat += r.nextDouble()
                        "lon" -> lon += r.nextDouble()
                        else -> r.skipValue()
                    }
                    r.endObject()
                }
                r.endArray()
            }
            else -> r.skipValue()
        }
        r.endObject()
        if (nodos.size < 2 || nodos.size != lat.size || nodos.size != lon.size) return null
        return Via(nodos.toLongArray(), lat.toDoubleArray(), lon.toDoubleArray())
    }

    private fun guardar(archivo: File, vias: List<Via>) {
        try {
            val temporal = File(archivo.path + ".tmp")
            DataOutputStream(temporal.outputStream().buffered()).use { d ->
                d.writeInt(vias.size)
                for (v in vias) {
                    d.writeInt(v.nodos.size)
                    for (i in v.nodos.indices) {
                        d.writeLong(v.nodos[i])
                        d.writeDouble(v.lat[i])
                        d.writeDouble(v.lon[i])
                    }
                }
            }
            temporal.renameTo(archivo)
        } catch (_: IOException) {
            // Sin espacio, por ejemplo: se volverán a descargar la próxima vez.
        }
    }

    private fun leer(archivo: File): List<Via> = DataInputStream(archivo.inputStream().buffered()).use { d ->
        List(d.readInt()) {
            val n = d.readInt()
            val nodos = LongArray(n)
            val lat = DoubleArray(n)
            val lon = DoubleArray(n)
            for (i in 0 until n) {
                nodos[i] = d.readLong()
                lat[i] = d.readDouble()
                lon[i] = d.readDouble()
            }
            Via(nodos, lat, lon)
        }
    }
}
