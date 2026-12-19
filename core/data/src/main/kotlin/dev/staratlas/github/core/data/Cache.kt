package dev.staratlas.github.core.data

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
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

@Entity(tableName = "cache_entries")
data class CacheEntryEntity(
    @PrimaryKey val cacheKey: String,
    val payload: String,
    val fetchedAt: Long,
)

@Dao
interface CacheDao {
    @Query("SELECT * FROM cache_entries WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): CacheEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entry: CacheEntryEntity)

    @Query("DELETE FROM cache_entries WHERE cacheKey = :key")
    suspend fun remove(key: String)

    @Query("DELETE FROM cache_entries WHERE fetchedAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long): Int
}

@Database(entities = [CacheEntryEntity::class], version = 1, exportSchema = false)
abstract class CacheDatabase : RoomDatabase() {
    abstract fun cacheDao(): CacheDao

    companion object {
        fun build(context: Context): CacheDatabase =
            Room.databaseBuilder(context.applicationContext, CacheDatabase::class.java, "star_atlas_cache.db")
                .build()
    }
}

data class CachedValue<T>(
    val value: T,
    val fetchedAt: Long,
)

/**
 * Room-backed JSON cache. Keys are scoped by query/route; payloads never contain tokens or account
 * credentials. Expiry policy is applied by the repository so stale entries can still be used as a
 * clearly-labelled offline fallback.
 */
class CacheRepository(
    private val dao: CacheDao,
    private val json: Json,
) {
    suspend fun <T> get(key: String, serializer: KSerializer<T>): CachedValue<T>? {
        val entry = dao.get(key) ?: return null
        return try {
            CachedValue(json.decodeFromString(serializer, entry.payload), entry.fetchedAt)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun <T> put(key: String, serializer: KSerializer<T>, value: T, fetchedAt: Long) {
        dao.put(CacheEntryEntity(key, json.encodeToString(serializer, value), fetchedAt))
    }

    suspend fun remove(key: String) {
        dao.remove(key)
    }

    suspend fun pruneOlderThan(cutoff: Long) {
        dao.deleteOlderThan(cutoff)
    }
}
