package com.fastlane.datos

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.fastlane.calles.RutaCalles
import kotlinx.coroutines.flow.Flow

/** [id] es también el momento de inicio, en milisegundos. */
@Entity(tableName = "actividades")
data class Actividad(
    @PrimaryKey val id: Long,
    val tipo: Tipo,
    val tiempoMs: Long = 0,
    val distanciaM: Double = 0.0,
    val terminada: Boolean = false,
    /** Distancia ajustada a las calles, si se ha calculado alguna vez. */
    val distanciaCallesM: Double? = null,
    /** Qué versión ha elegido el usuario para esta actividad. */
    @ColumnInfo(defaultValue = "0") val porCalles: Boolean = false,
) {
    /** La que cuenta en el historial y en la semana: la de la versión elegida. */
    val distanciaElegidaM get() = distanciaCallesM.takeIf { porCalles } ?: distanciaM
}

@Entity(
    tableName = "puntos",
    foreignKeys = [ForeignKey(Actividad::class, ["id"], ["actividadId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("actividadId")],
)
data class PuntoGuardado(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val actividadId: Long,
    val lat: Double,
    val lon: Double,
    val altitud: Double?,
    val tiempoMs: Long,
    val distanciaM: Double,
    val tramo: Int,
) {
    fun aPunto() = Punto(lat, lon, altitud, tiempoMs, distanciaM, tramo)
}

/** Recorrido ajustado a las calles. El del GPS no se toca nunca. */
@Entity(
    tableName = "puntos_calles",
    foreignKeys = [ForeignKey(Actividad::class, ["id"], ["actividadId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("actividadId")],
)
data class PuntoCalles(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val actividadId: Long,
    val lat: Double,
    val lon: Double,
    val tiempoMs: Long,
    val distanciaM: Double,
    val tramo: Int,
    /** Colocado a mano por el usuario. */
    val fijo: Boolean,
)

// Las funciones de escritura no son "suspend": se llaman en orden desde un único hilo (ver Almacen).
@Dao
abstract class ActividadesDao {
    @Insert abstract fun crear(a: Actividad)
    @Insert abstract fun insertar(p: PuntoGuardado)

    @Query("UPDATE actividades SET tiempoMs = :tiempoMs, distanciaM = :distanciaM WHERE id = :id")
    abstract fun actualizar(id: Long, tiempoMs: Long, distanciaM: Double)

    @Query("UPDATE actividades SET tiempoMs = :tiempoMs, distanciaM = :distanciaM, terminada = 1 WHERE id = :id")
    abstract fun terminar(id: Long, tiempoMs: Long, distanciaM: Double)

    /** El punto y los totales se guardan a la vez: si la app muere, la actividad queda coherente. */
    @Transaction
    open fun guardarPunto(p: PuntoGuardado) {
        insertar(p)
        actualizar(p.actividadId, p.tiempoMs, p.distanciaM)
    }

    @Query("DELETE FROM actividades WHERE terminada = 0 AND distanciaM < 10")
    abstract fun borrarSinTerminarVacias()

    @Query("UPDATE actividades SET terminada = 1 WHERE terminada = 0")
    abstract fun terminarPendientes()

    @Transaction
    open fun recuperar() {
        borrarSinTerminarVacias()
        terminarPendientes()
    }

    @Query("DELETE FROM actividades WHERE id = :id")
    abstract fun borrar(id: Long)

    @Query("SELECT * FROM actividades WHERE terminada = 1 ORDER BY id DESC")
    abstract fun terminadas(): Flow<List<Actividad>>

    @Query("SELECT * FROM puntos WHERE actividadId = :id ORDER BY id")
    abstract fun puntos(id: Long): Flow<List<PuntoGuardado>>

    @Query("SELECT * FROM puntos_calles WHERE actividadId = :id ORDER BY id")
    abstract fun puntosCalles(id: Long): Flow<List<PuntoCalles>>

    @Insert abstract fun insertarCalles(l: List<PuntoCalles>)

    @Query("DELETE FROM puntos_calles WHERE actividadId = :id")
    abstract fun borrarCalles(id: Long)

    @Query("UPDATE actividades SET porCalles = 1, distanciaCallesM = :distanciaM WHERE id = :id")
    abstract fun ponerCalles(id: Long, distanciaM: Double)

    @Query("UPDATE actividades SET porCalles = :porCalles WHERE id = :id")
    abstract fun elegir(id: Long, porCalles: Boolean)

    @Transaction
    open fun guardarCalles(id: Long, ruta: RutaCalles) {
        borrarCalles(id)
        insertarCalles(ruta.puntos.mapIndexed { i, p ->
            PuntoCalles(0, id, p.lat, p.lon, p.tiempoMs, p.distanciaM, p.tramo, i in ruta.fijos)
        })
        ponerCalles(id, ruta.distanciaM)
    }
}

@Database(
    entities = [Actividad::class, PuntoGuardado::class, PuntoCalles::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class BaseDatos : RoomDatabase() {
    abstract fun actividades(): ActividadesDao

    companion object {
        fun abrir(context: Context): BaseDatos =
            Room.databaseBuilder(context, BaseDatos::class.java, "fastlane.db").build()
    }
}
