package com.example.car_logger.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gas_price_snapshots",
    indices = [Index(value = ["epochDay"])]
)
data class GasPriceSnapshotEntity(
    @PrimaryKey val dateIso: String,
    val epochDay: Long,
    val stateCode: String,
    val pricePerGallon: Double,
    val fetchedAtMs: Long
)
