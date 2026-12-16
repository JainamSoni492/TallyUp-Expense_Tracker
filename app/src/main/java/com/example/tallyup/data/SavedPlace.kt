package com.example.tallyup.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.tallyup.util.PlaceFinder

/** A shop/place the user added or picked. Offered again (offline too) whenever they are near it. */
@Entity(tableName = "saved_places", indices = [Index("name")])
data class SavedPlace(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val lat: Double,
    val lon: Double,
    val createdAt: Long
)

@Dao
interface SavedPlaceDao {
    @Query("SELECT * FROM saved_places ORDER BY name COLLATE NOCASE")
    suspend fun all(): List<SavedPlace>

    @Insert
    suspend fun insert(p: SavedPlace): Long

    @Query("DELETE FROM saved_places WHERE id = :id")
    suspend fun delete(id: Long)
}

/** Saves a place unless one with the same name already exists within 60 m. */
suspend fun SavedPlaceDao.saveIfNew(name: String, lat: Double, lon: Double) {
    val n = name.trim().take(80)
    if (n.isEmpty()) return
    if (all().any { it.name.equals(n, true) && PlaceFinder.meters(lat, lon, it.lat, it.lon) < 60.0 }) return
    insert(SavedPlace(name = n, lat = lat, lon = lon, createdAt = System.currentTimeMillis()))
}
