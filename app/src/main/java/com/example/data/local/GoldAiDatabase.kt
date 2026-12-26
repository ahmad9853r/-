package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.Candle

@Entity(
    tableName = "cached_candles",
    primaryKeys = ["symbol", "timeframe", "openTimeMs"],
)
data class CandleEntity(
    val symbol: String,
    val timeframe: String,
    val openTimeMs: Long,
    val closeTimeMs: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val tradeCount: Int,
) {
    fun toDomain(): Candle = Candle(
        openTimeMs = openTimeMs,
        closeTimeMs = closeTimeMs,
        open = open,
        high = high,
        low = low,
        close = close,
        volume = volume,
        tradeCount = tradeCount,
    )

    companion object {
        fun fromDomain(symbol: String, timeframe: String, candle: Candle): CandleEntity =
            CandleEntity(
                symbol = symbol,
                timeframe = timeframe,
                openTimeMs = candle.openTimeMs,
                closeTimeMs = candle.closeTimeMs,
                open = candle.open,
                high = candle.high,
                low = candle.low,
                close = candle.close,
                volume = candle.volume,
                tradeCount = candle.tradeCount,
            )
    }
}

@Dao
interface CandleDao {
    @Query(
        "SELECT * FROM cached_candles WHERE symbol = :symbol AND timeframe = :timeframe " +
            "ORDER BY openTimeMs ASC"
    )
    suspend fun getCandles(symbol: String, timeframe: String): List<CandleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCandles(candles: List<CandleEntity>)

    @Query(
        "DELETE FROM cached_candles WHERE symbol = :symbol AND timeframe = :timeframe " +
            "AND openTimeMs NOT IN (" +
            "SELECT openTimeMs FROM cached_candles WHERE symbol = :symbol AND timeframe = :timeframe " +
            "ORDER BY openTimeMs DESC LIMIT :keepLimit)"
    )
    suspend fun trimCandles(symbol: String, timeframe: String, keepLimit: Int = 350)
}

@Database(
    entities = [CandleEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class GoldAiDatabase : RoomDatabase() {
    abstract fun candleDao(): CandleDao

    companion object {
        @Volatile
        private var INSTANCE: GoldAiDatabase? = null

        fun getInstance(context: Context): GoldAiDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GoldAiDatabase::class.java,
                    "gold_ai_local.db",
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
