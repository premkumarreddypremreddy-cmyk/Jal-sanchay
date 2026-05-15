package com.madhusiri.jal_sanchay

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "rainfall_records")
data class RainfallRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val date: Long,
    val rainfallMm: Double,
    val litersSaved: Double
)
