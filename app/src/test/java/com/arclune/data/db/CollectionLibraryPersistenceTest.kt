package com.arclune.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.data.repository.CollectionLibraryRepositoryImpl
import com.arclune.domain.repository.AlbumSaveTarget
import com.arclune.domain.repository.ArtistFollowTarget
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CollectionLibraryPersistenceTest {

    private lateinit var context: Context
    private val dbName = "collection_library_persistence_test.db"
    private lateinit var db: ArcluneDatabase
    private lateinit var repo: CollectionLibraryRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
        db = Room.databaseBuilder(context, ArcluneDatabase::class.java, dbName)
            .addMigrations(ArcluneDatabase.MIGRATION_11_12)
            .allowMainThreadQueries()
            .build()
        repo = CollectionLibraryRepositoryImpl(
            savedAlbumDao = db.savedAlbumDao(),
            followedArtistDao = db.followedArtistDao(),
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun saveAndUnsaveAlbum_preventsDuplicates_keepsEditionsDistinct_andSurvivesReopen() = runTest {
        val standard = AlbumSaveTarget(
            localAlbumId = "album_std_1",
            routeToken = "album_std_1",
            title = "Gunkali",
            artistName = "Kaavish",
            year = 2020,
            trackCount = 10,
            releaseType = "Album"
        )
        val deluxe = AlbumSaveTarget(
            localAlbumId = "album_dlx_2",
            routeToken = "album_dlx_2",
            title = "Gunkali (Deluxe Edition)",
            artistName = "Kaavish",
            year = 2021,
            trackCount = 14,
            editionTag = "Deluxe",
            releaseType = "Deluxe Edition"
        )

        assertThat(repo.observeIsAlbumSaved(standard).first()).isFalse()
        assertThat(repo.toggleSaveAlbum(standard)).isTrue()
        assertThat(repo.observeIsAlbumSaved(standard).first()).isTrue()

        // Duplicate upsert at DAO level must never create 2 rows
        db.savedAlbumDao().upsert(
            SavedAlbumEntity(
                albumKey = standard.stableKey,
                localAlbumId = standard.localAlbumId,
                routeToken = standard.routeToken,
                title = standard.title,
                artistName = standard.artistName,
                savedAt = 9999L
            )
        )
        assertThat(repo.observeSavedAlbums().first()).hasSize(1)

        // Separate edition remains distinct
        assertThat(repo.toggleSaveAlbum(deluxe)).isTrue()
        val savedAll = repo.observeSavedAlbums().first()
        assertThat(savedAll).hasSize(2)
        assertThat(savedAll.map { it.title }).containsExactly("Gunkali", "Gunkali (Deluxe Edition)")

        // Unsave standard leaves deluxe untouched
        assertThat(repo.toggleSaveAlbum(standard)).isFalse()
        assertThat(repo.observeIsAlbumSaved(standard).first()).isFalse()
        assertThat(repo.observeIsAlbumSaved(deluxe).first()).isTrue()

        // Close and reopen Room DB to verify persistence across process restart
        db.close()
        db = Room.databaseBuilder(context, ArcluneDatabase::class.java, dbName)
            .addMigrations(ArcluneDatabase.MIGRATION_11_12)
            .allowMainThreadQueries()
            .build()
        val reopenedRepo = CollectionLibraryRepositoryImpl(
            savedAlbumDao = db.savedAlbumDao(),
            followedArtistDao = db.followedArtistDao(),
            ioDispatcher = Dispatchers.Unconfined
        )
        assertThat(reopenedRepo.observeIsAlbumSaved(deluxe).first()).isTrue()
        assertThat(reopenedRepo.observeIsAlbumSaved(standard).first()).isFalse()
    }

    @Test
    fun followAndUnfollowArtist_preventsDuplicates_andSurvivesReopen() = runTest {
        val artist = ArtistFollowTarget(
            providerId = "audius",
            providerArtistId = "art_99",
            routeToken = "arclune_cat:artist:audius:art_99",
            name = "Nils Frahm"
        )

        assertThat(repo.observeIsArtistFollowed(artist).first()).isFalse()
        assertThat(repo.toggleFollowArtist(artist)).isTrue()
        assertThat(repo.observeIsArtistFollowed(artist).first()).isTrue()

        // Duplicate prevention via primary key replacement
        db.followedArtistDao().upsert(
            FollowedArtistEntity(
                artistKey = artist.stableKey,
                providerId = artist.providerId,
                providerArtistId = artist.providerArtistId,
                routeToken = artist.routeToken,
                name = artist.name,
                followedAt = 8888L
            )
        )
        assertThat(repo.observeFollowedArtists().first()).hasSize(1)

        // Close and reopen DB
        db.close()
        db = Room.databaseBuilder(context, ArcluneDatabase::class.java, dbName)
            .addMigrations(ArcluneDatabase.MIGRATION_11_12)
            .allowMainThreadQueries()
            .build()
        val reopenedRepo = CollectionLibraryRepositoryImpl(
            savedAlbumDao = db.savedAlbumDao(),
            followedArtistDao = db.followedArtistDao(),
            ioDispatcher = Dispatchers.Unconfined
        )
        assertThat(reopenedRepo.observeIsArtistFollowed(artist).first()).isTrue()

        // Unfollow clears cleanly
        assertThat(reopenedRepo.toggleFollowArtist(artist)).isFalse()
        assertThat(reopenedRepo.observeIsArtistFollowed(artist).first()).isFalse()
        assertThat(reopenedRepo.observeFollowedArtists().first()).isEmpty()
    }
}
