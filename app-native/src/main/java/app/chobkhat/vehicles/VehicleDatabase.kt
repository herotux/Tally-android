package app.chobkhat.vehicles

import android.content.Context
import android.net.Uri
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "vehicles", indices = [Index("archived"), Index("plate")])
data class VehicleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val vehicleType: String,
    val brand: String,
    val model: String,
    val modelYear: String,
    val plate: String,
    val chassisNumber: String,
    val engineNumber: String,
    val purchasedAt: Long?,
    val purchasePriceMinor: Long?,
    val odometerKm: Long,
    val archived: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "vehicle_entries", indices = [Index("vehicleId"), Index("occurredAt"), Index("kind")])
data class VehicleEntryEntity(
    @PrimaryKey val id: String,
    val vehicleId: String,
    val kind: String,
    val category: String,
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val occurredAt: Long,
    val odometerKm: Long?,
    val accountId: String,
    val transactionId: String,
    val note: String,
    val createdAt: Long
)

@Entity(tableName = "vehicle_services", indices = [Index("vehicleId"), Index("performedAt"), Index("nextDueAt")])
data class VehicleServiceEntity(
    @PrimaryKey val id: String,
    val vehicleId: String,
    val title: String,
    val description: String,
    val performedAt: Long,
    val odometerKm: Long?,
    val costMinor: Long?,
    val nextDueAt: Long?,
    val nextDueOdometerKm: Long?,
    val createdAt: Long
)

@Entity(tableName = "vehicle_documents", indices = [Index("vehicleId"), Index("expiryAt")])
data class VehicleDocumentEntity(
    @PrimaryKey val id: String,
    val vehicleId: String,
    val title: String,
    val documentType: String,
    val uri: String,
    val issuedAt: Long?,
    val expiryAt: Long?,
    val note: String,
    val createdAt: Long
)

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicles WHERE archived = 0 ORDER BY updatedAt DESC")
    fun observeVehicles(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles WHERE id = :id LIMIT 1")
    suspend fun getVehicle(id: String): VehicleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVehicle(item: VehicleEntity)

    @Query("UPDATE vehicles SET archived = 1, updatedAt = :now WHERE id = :id")
    suspend fun archiveVehicle(id: String, now: Long)

    @Query("SELECT * FROM vehicle_entries WHERE vehicleId = :vehicleId ORDER BY occurredAt DESC")
    fun observeEntries(vehicleId: String): Flow<List<VehicleEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntry(item: VehicleEntryEntity)

    @Query("DELETE FROM vehicle_entries WHERE id = :id")
    suspend fun deleteEntry(id: String)

    @Query("SELECT * FROM vehicle_services WHERE vehicleId = :vehicleId ORDER BY performedAt DESC")
    fun observeServices(vehicleId: String): Flow<List<VehicleServiceEntity>>

    @Query("SELECT * FROM vehicle_services WHERE nextDueAt IS NOT NULL")
    suspend fun getAllServices(): List<VehicleServiceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertService(item: VehicleServiceEntity)

    @Query("SELECT * FROM vehicle_documents WHERE vehicleId = :vehicleId ORDER BY expiryAt IS NULL, expiryAt ASC, createdAt DESC")
    fun observeDocuments(vehicleId: String): Flow<List<VehicleDocumentEntity>>

    @Query("SELECT * FROM vehicle_documents WHERE expiryAt IS NOT NULL")
    suspend fun getAllDocuments(): List<VehicleDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(item: VehicleDocumentEntity)

    @Query("DELETE FROM vehicle_documents WHERE id = :id")
    suspend fun deleteDocument(id: String)
}

@Database(
    entities = [VehicleEntity::class, VehicleEntryEntity::class, VehicleServiceEntity::class, VehicleDocumentEntity::class],
    version = 1,
    exportSchema = true
)
abstract class VehicleDatabase : RoomDatabase() {
    abstract fun vehicles(): VehicleDao

    companion object {
        @Volatile private var instance: VehicleDatabase? = null

        fun closeForRestore() = synchronized(this) {
            instance?.close()
            instance = null
        }

        fun get(context: Context): VehicleDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                VehicleDatabase::class.java,
                "chobkhat_vehicles.db"
            ).build().also { instance = it }
        }
    }
}

object VehicleCategories {
    val expenses = listOf("سوخت", "تعمیرات", "قطعات", "روغن و فیلتر", "بیمه", "عوارض و جریمه", "معاینه فنی", "شست‌وشو", "پارکینگ", "سایر")
    val incomes = listOf("کرایه", "اجاره خودرو", "فروش خدمات", "سایر درآمدها")
    val serviceTypes = listOf("تعویض روغن", "فیلترها", "لنت ترمز", "باتری", "لاستیک", "تسمه", "سرویس دوره‌ای", "تعمیرات", "سایر")
    val documentTypes = listOf("بیمه شخص ثالث", "بیمه بدنه", "کارت خودرو", "سند خودرو", "معاینه فنی", "گواهی‌نامه", "فاکتور", "سایر مدارک")
}
