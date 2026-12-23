package com.fastlane.datos

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Acceso a la base de datos. Las escrituras van de una en una y en el orden en que se piden. */
object Almacen {
    lateinit var dao: ActividadesDao
        private set

    @OptIn(ExperimentalCoroutinesApi::class)
    private val escritura = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    fun iniciar(context: Context) {
        dao = BaseDatos.abrir(context).actividades()
        // Al arrancar el proceso no puede haber nada grabando: lo que quede a medias es de un cierre
        // inesperado. Se da por terminado con lo guardado hasta entonces.
        escribir { recuperar() }
    }

    fun escribir(accion: ActividadesDao.() -> Unit) {
        escritura.launch { dao.accion() }
    }
}
