package ar.edu.dai.robotmonitor.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "robots")
data class RobotEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sector: String,
    val battery: Int,
    val status: String,
    val updatedAt: Long
)

// guarda cuándo fue la última consulta OK, para saber si una lista vacía es real
@Entity(tableName = "sync_info")
data class SyncInfoEntity(
    @PrimaryKey val id: Int = SINGLE_ROW_ID,
    val lastSuccessAt: Long,
    val robotCount: Int
) {
    companion object { const val SINGLE_ROW_ID = 0 }
}

@Dao
abstract class RobotDao {
    @Query("SELECT * FROM robots ORDER BY id")
    abstract fun observarTodos(): Flow<List<RobotEntity>>

    @Query("SELECT * FROM sync_info WHERE id = 0")
    abstract fun observarSync(): Flow<SyncInfoEntity?>

    @Query("DELETE FROM robots")
    abstract suspend fun eliminarTodos()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertarTodos(robots: List<RobotEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun guardarSync(info: SyncInfoEntity)

    // todo en una transacción: si falla algo queda la flota anterior
    @Transaction
    open suspend fun reemplazarFlota(robots: List<RobotEntity>, info: SyncInfoEntity) {
        eliminarTodos()
        insertarTodos(robots)
        guardarSync(info)
    }
}

@Database(entities = [RobotEntity::class, SyncInfoEntity::class], version = 2, exportSchema = false)
abstract class RobotDatabase : RoomDatabase() {
    abstract fun robotDao(): RobotDao

    companion object {
        @Volatile private var instance: RobotDatabase? = null
        fun get(context: Context): RobotDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext,
                RobotDatabase::class.java, "robots.db")
                .fallbackToDestructiveMigration() // la v1 nunca se usó
                .build().also { instance = it }
        }
    }
}
