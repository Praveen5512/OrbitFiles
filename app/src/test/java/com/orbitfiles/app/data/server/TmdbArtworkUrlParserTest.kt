package com.orbitfiles.app.data.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbArtworkUrlParserTest {

    @Test
    fun `parses valid local artwork proxy urls`() {
        val parsed = AndroidTmdbMetadataProvider.parseLocalArtworkUrl("/api/tmdb/artwork?size=w500&path=%2Fabc123.jpg")
        assertEquals("w500" to "/abc123.jpg", parsed)

        val backdrop = AndroidTmdbMetadataProvider.parseLocalArtworkUrl("http://127.0.0.1:8080/api/tmdb/artwork?size=w780&path=%2Fback_drop.png")
        assertEquals("w780" to "/back_drop.png", backdrop)
    }

    @Test
    fun `rejects invalid sizes, routes, or traversal paths`() {
        assertNull(AndroidTmdbMetadataProvider.parseLocalArtworkUrl("/api/tmdb/artwork?size=original&path=%2Fabc.jpg"))
        assertNull(AndroidTmdbMetadataProvider.parseLocalArtworkUrl("/api/tmdb/artwork?size=w500&path=..%2Fsecret.jpg"))
        assertNull(AndroidTmdbMetadataProvider.parseLocalArtworkUrl("/api/other?size=w500&path=%2Fabc.jpg"))
        assertNull(AndroidTmdbMetadataProvider.parseLocalArtworkUrl("/api/tmdb/artwork"))
    }
}
