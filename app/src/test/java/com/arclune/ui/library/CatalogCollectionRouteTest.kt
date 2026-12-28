package com.arclune.ui.library

import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CatalogCollectionRouteTest {

    @Test
    fun localIds_preserveBackwardCompatibility() {
        val localAlbum = CatalogCollectionRoute.parseAlbumTarget("alb_local_12345")
        val localArtist = CatalogCollectionRoute.parseArtistTarget("artist:unknown_slug")

        assertThat(localAlbum).isEqualTo(CatalogCollectionTarget.Local("alb_local_12345"))
        assertThat(localArtist).isEqualTo(CatalogCollectionTarget.Local("artist:unknown_slug"))
        assertThat(CatalogCollectionRoute.parseAlbumTarget("   ")).isEqualTo(CatalogCollectionTarget.Blank)
        assertThat(CatalogCollectionRoute.parseArtistTarget(null)).isEqualTo(CatalogCollectionTarget.Blank)
    }

    @Test
    fun remoteAlbum_roundTripsLosslessly_includingCanonicalProviderAndSpecialCharacters() {
        val exoticAlbumId = "archive/item:2024?track=1#part.A — 日本語 & Café"
        val encoded = CatalogCollectionRoute.albumRouteIdOrNull(
            providerId = "musopen",
            providerAlbumId = exoticAlbumId
        )

        assertThat(encoded).isNotNull()
        assertThat(encoded).doesNotContain("/")
        assertThat(encoded).doesNotContain("?")
        assertThat(encoded).doesNotContain("#")

        val decoded = CatalogCollectionRoute.parseAlbumTarget(encoded)
        assertThat(decoded).isEqualTo(
            CatalogCollectionTarget.RemoteAlbum(
                providerId = "musopen",
                providerAlbumId = exoticAlbumId
            )
        )
    }

    @Test
    fun remoteArtist_roundTripsLosslessly_forSupportedProviders() {
        val artist = CatalogArtist(
            providerId = "iTunes",
            providerArtistId = "159260351",
            name = "Nusrat"
        )
        val encoded = CatalogCollectionRoute.artistRouteIdOrNull(artist)
        assertThat(encoded).isNotNull()

        val decoded = CatalogCollectionRoute.parseArtistTarget(encoded)
        assertThat(decoded).isEqualTo(
            CatalogCollectionTarget.RemoteArtist(
                providerId = "itunes",
                providerArtistId = "159260351"
            )
        )
    }

    @Test
    fun malformedAndIncompleteRemoteTokens_areRejectedAndNeverTreatedAsLocal() {
        val malformedTokens = listOf(
            "arclune_cat",
            "arclune_cat:",
            "arclune_cat:album:",
            "arclune_cat:album:onlyonepart",
            "arclune_cat:album:a.b.c",
            "arclune_cat:album:!!!.???",
            "arclune_cat:playlist:aHR0cHM.aWQ",
            "arclune_cat:artist:aXR1bmVz.MTIz" // artist token passed to album parser
        )

        for (token in malformedTokens) {
            val parsedAlbum = CatalogCollectionRoute.parseAlbumTarget(token)
            assertThat(parsedAlbum).isInstanceOf(CatalogCollectionTarget.Invalid::class.java)
            assertThat(parsedAlbum).isNotInstanceOf(CatalogCollectionTarget.Local::class.java)
        }

        val albumTokenForArtistParser = CatalogCollectionRoute.albumRouteIdOrNull("audius", "alb-99")
        val crossKind = CatalogCollectionRoute.parseArtistTarget(albumTokenForArtistParser)
        assertThat(crossKind).isInstanceOf(CatalogCollectionTarget.Invalid::class.java)
    }

    @Test
    fun unsupportedDestinations_areNotEncoded_andUnsupportedTokensAreRejectedOnDecode() {
        // Blank IDs never encode
        assertThat(CatalogCollectionRoute.albumRouteIdOrNull("audius", "   ")).isNull()
        assertThat(CatalogCollectionRoute.artistRouteIdOrNull("itunes", "")).isNull()

        // JioSaavn has no album/artist detail support
        val jioAlbum = CatalogAlbum(providerId = "jiosaavn", providerAlbumId = "j1", title = "A", artist = "B")
        assertThat(CatalogCollectionRoute.albumRouteIdOrNull(jioAlbum)).isNull()
        assertThat(CatalogCollectionRoute.artistRouteIdOrNull("jiosaavn", "jar1")).isNull()

        // Internet Archive is removed; Musopen supports album detail ONLY (not artist detail)
        assertThat(CatalogCollectionRoute.albumRouteIdOrNull("internet_archive", "ia-alb")).isNull()
        assertThat(CatalogCollectionRoute.albumRouteIdOrNull("musopen", "mo-alb")).isNotNull()
        assertThat(CatalogCollectionRoute.artistRouteIdOrNull("internet_archive", "ia-art")).isNull()
        assertThat(CatalogCollectionRoute.artistRouteIdOrNull("musopen", "mo-art")).isNull()

        // Even if crafted manually with a permissive encoder, strict decode rejects unsupported artist provider
        val craftedMusopenArtist = CatalogCollectionRoute.artistRouteIdOrNull(
            providerId = "musopen",
            providerArtistId = "mo-art",
            isSupported = { true }
        )
        assertThat(CatalogCollectionRoute.parseArtistTarget(craftedMusopenArtist))
            .isInstanceOf(CatalogCollectionTarget.Invalid::class.java)
    }

    @Test
    fun ytmAlbumAndArtistRoutes_areSupportedAndRoundTrip() {
        assertThat(CatalogCollectionRoute.isKnownAlbumDetailSupported("ytm")).isTrue()
        assertThat(CatalogCollectionRoute.isKnownArtistDetailSupported("ytm")).isTrue()

        val albumToken = CatalogCollectionRoute.albumRouteIdOrNull("ytm", "MPREb_abc123")
        val artistToken = CatalogCollectionRoute.artistRouteIdOrNull("ytm", "UC_xyz789")
        assertThat(albumToken).isNotNull()
        assertThat(artistToken).isNotNull()

        val parsedAlbum = CatalogCollectionRoute.parseAlbumTarget(albumToken)
        val parsedArtist = CatalogCollectionRoute.parseArtistTarget(artistToken)
        assertThat(parsedAlbum).isEqualTo(CatalogCollectionTarget.RemoteAlbum("ytm", "MPREb_abc123"))
        assertThat(parsedArtist).isEqualTo(CatalogCollectionTarget.RemoteArtist("ytm", "UC_xyz789"))
    }
}
