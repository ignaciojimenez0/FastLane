package com.fastlane.datos

import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

private val ES: Locale = Locale.forLanguageTag("es-ES")

/** 25:10 o 1:02:03. */
fun textoTiempo(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(ES, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(ES, "%02d:%02d", s / 60, s % 60)
}

/** Km con dos decimales, hacia abajo: no debe decir 5,00 antes de llegar a 5 km. */
fun textoKm(metros: Double): String = String.format(ES, "%.2f", floor(metros / 10 + 1e-6) / 100)

/** 5:12, sin unidades. Más de una hora por km es estar parado. */
fun textoRitmo(segundosPorKm: Double?): String {
    if (segundosPorKm == null || segundosPorKm >= 3600) return "–:––"
    val s = segundosPorKm.roundToInt()
    return String.format(ES, "%d:%02d", s / 60, s % 60)
}
