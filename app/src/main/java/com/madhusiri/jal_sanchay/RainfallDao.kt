package com.madhusiri.jal_sanchay

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RainfallDao {
    @Insert
    suspend fun insert(record: RainfallRecord)

    @Query("SELECT * FROM rainfall_records ORDER BY date DESC")
    fun getAllRecords(): Flow<List<RainfallRecord>>

    @Query("SELECT SUM(litersSaved) FROM rainfall_records")
    fun getTotalLitersSaved(): Flow<Double?>

    @Query("SELECT SUM(litersSaved) FROM rainfall_records WHERE date >= :startOfMonth")
    fun getMonthlyLitersSaved(startOfMonth: Long): Flow<Double?>
}
