package com.fastlane.grabacion

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.fastlane.MainActivity
import com.fastlane.R
import com.fastlane.datos.Tipo
import com.fastlane.datos.textoKm
import com.fastlane.datos.textoTiempo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/** Mantiene viva la grabación con la pantalla apagada. El estado está en [Grabador]. */
class ServicioGrabacion : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gps by lazy { Gps(this) { Grabador.nuevaUbicacion(it) } }
    private var bloqueo: PowerManager.WakeLock? = null
    private var iniciado = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            INICIAR -> iniciar(Tipo.valueOf(intent.getStringExtra(TIPO) ?: Tipo.CORRER.name))
            PAUSAR -> Grabador.pausar()
            REANUDAR -> Grabador.reanudar()
        }
        if (!iniciado) stopSelf()
        // Android no deja relanzar solo un servicio de ubicación en segundo plano. Si lo mata, lo
        // guardado hasta entonces se recupera al abrir la app.
        return START_NOT_STICKY
    }

    @SuppressLint("InlinedApi") // ServiceCompat ya ignora el tipo en Android 9 y anteriores.
    private fun iniciar(tipo: Tipo) {
        if (iniciado) return
        crearCanal()
        try {
            ServiceCompat.startForeground(
                this, ID_AVISO, aviso(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } catch (_: SecurityException) {
            return // Han quitado el permiso de ubicación justo ahora.
        }
        if (!gps.empezar()) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            return
        }
        iniciado = true
        // Que el procesador no se duerma entre lecturas del GPS. Con límite, por seguridad.
        bloqueo = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fastlane:grabacion")
            .apply { acquire(12 * 60 * 60 * 1000L) }

        Grabador.iniciar(tipo)
        scope.launch {
            // La notificación cambia al pausar y cada 50 m; el tiempo lo cuenta ella sola.
            Grabador.actual
                .distinctUntilChangedBy { g -> g?.let { it.pausada to (it.distanciaM / 50).toInt() } }
                .collect { g ->
                    if (g == null) stopSelf()
                    else getSystemService(NotificationManager::class.java).notify(ID_AVISO, aviso(g))
                }
        }
    }

    override fun onDestroy() {
        gps.parar()
        scope.cancel()
        bloqueo?.let { if (it.isHeld) it.release() }
        if (iniciado) Grabador.terminar() // Sin efecto si ya se había terminado.
        super.onDestroy()
    }

    private fun aviso(g: Grabacion?): Notification {
        val abrir = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val b = NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentIntent(abrir)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (g == null) return b.setContentTitle("Empezando…").build()

        val km = "${textoKm(g.distanciaM)} km"
        val tiempo = g.crono.tiempo(SystemClock.elapsedRealtime())
        if (g.pausada) {
            b.setContentTitle("En pausa").setContentText("$km · ${textoTiempo(tiempo)}").setShowWhen(false)
                .addAction(0, "Reanudar", accion(REANUDAR))
        } else {
            b.setContentTitle("${g.tipo.nombre}: $km")
                .setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis() - tiempo)
                .addAction(0, "Pausar", accion(PAUSAR))
        }
        return b.build()
    }

    private fun accion(nombre: String): PendingIntent = PendingIntent.getService(
        this, 0, Intent(this, ServicioGrabacion::class.java).setAction(nombre), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun crearCanal() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CANAL, "Actividad en marcha", NotificationManager.IMPORTANCE_LOW)
        )
    }

    companion object {
        private const val CANAL = "grabacion"
        private const val ID_AVISO = 1
        private const val INICIAR = "iniciar"
        private const val PAUSAR = "pausar"
        private const val REANUDAR = "reanudar"
        private const val TIPO = "tipo"

        fun iniciar(context: Context, tipo: Tipo) = ContextCompat.startForegroundService(
            context,
            Intent(context, ServicioGrabacion::class.java).setAction(INICIAR).putExtra(TIPO, tipo.name),
        )
    }
}
