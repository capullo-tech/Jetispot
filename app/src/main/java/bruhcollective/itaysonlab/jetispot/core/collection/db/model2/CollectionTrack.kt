package bruhcollective.itaysonlab.jetispot.core.collection.db.model2

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lcTracks")
data class CollectionTrack(
  @PrimaryKey val id: String,
  val uri: String,
  val name: String,
  val albumId: String,
  val albumName: String,
  @ColumnInfo(defaultValue = "") val mainArtistName: String,
  val mainArtistId: String,
  val rawArtistsData: String,
  val hasLyrics: Boolean,
  val isExplicit: Boolean,
  val duration: Int,
  val picture: String,
  @ColumnInfo(defaultValue = "") val descriptors: String,
  val addedAt: Int
)