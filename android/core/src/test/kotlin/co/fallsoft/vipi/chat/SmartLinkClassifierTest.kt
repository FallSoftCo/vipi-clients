package co.fallsoft.vipi.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartLinkClassifierTest {
    @Test
    fun classifiesMusicServicesAndSubtypes() {
        val spotifyTrack =
            SmartLinkClassifier.classify("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT")
        assertNotNull(spotifyTrack)
        assertEquals(DrawerBucket.MUSIC, spotifyTrack!!.bucket)
        assertEquals("Spotify", spotifyTrack.serviceLabel)
        assertEquals("Track", spotifyTrack.subtype)
        assertEquals("Spotify · Track", spotifyTrack.title)
        assertFalse(spotifyTrack.bucket.opensInImmersionBrowser)

        val spotifyIntlAlbum =
            SmartLinkClassifier.classify("https://open.spotify.com/intl-es/album/123456")
        assertEquals(DrawerBucket.MUSIC, spotifyIntlAlbum!!.bucket)
        assertEquals("Album", spotifyIntlAlbum.subtype)
        assertEquals("Spotify · Album", spotifyIntlAlbum.title)

        val spotifyPlaylist =
            SmartLinkClassifier.classify("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M")
        assertEquals("Playlist", spotifyPlaylist!!.subtype)
        assertEquals("Spotify · Playlist", spotifyPlaylist.title)

        val spotifyShort = SmartLinkClassifier.classify("https://spotify.link/abc123")
        assertEquals(DrawerBucket.MUSIC, spotifyShort!!.bucket)
        assertEquals("Spotify", spotifyShort.title)

        val appleSong =
            SmartLinkClassifier.classify(
                "https://music.apple.com/us/album/midnights/1649434004?i=1649434005"
            )
        assertEquals(DrawerBucket.MUSIC, appleSong!!.bucket)
        assertEquals("Apple Music", appleSong.serviceLabel)
        assertEquals("Song", appleSong.subtype)
        assertEquals("Apple Music · Song", appleSong.title)

        val appleAlbum =
            SmartLinkClassifier.classify("https://music.apple.com/jp/album/first-love/12345")
        assertEquals("Album", appleAlbum!!.subtype)

        val ytMusic = SmartLinkClassifier.classify("https://music.youtube.com/watch?v=abc123")
        assertEquals(DrawerBucket.MUSIC, ytMusic!!.bucket)
        assertEquals("YouTube Music", ytMusic.serviceLabel)
        assertEquals("Track", ytMusic.subtype)

        val soundCloudTrack = SmartLinkClassifier.classify("https://soundcloud.com/bonobo/kerala")
        assertEquals(DrawerBucket.MUSIC, soundCloudTrack!!.bucket)
        assertEquals("SoundCloud · Track", soundCloudTrack.title)

        val soundCloudPlaylist =
            SmartLinkClassifier.classify("https://soundcloud.com/bonobo/sets/migration")
        assertEquals("Playlist", soundCloudPlaylist!!.subtype)

        val bandcamp = SmartLinkClassifier.classify("https://bonobo.bandcamp.com/album/black-sands")
        assertEquals(DrawerBucket.MUSIC, bandcamp!!.bucket)
        assertEquals("Bandcamp · Album", bandcamp.title)

        val tidal = SmartLinkClassifier.classify("https://tidal.com/browse/track/998877")
        assertEquals(DrawerBucket.MUSIC, tidal!!.bucket)
        assertEquals("TIDAL · Track", tidal.title)
    }

    @Test
    fun classifiesVideoServicesAndInstagramReels() {
        val youtube = SmartLinkClassifier.classify("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertEquals(DrawerBucket.VIDEO, youtube!!.bucket)
        assertEquals("YouTube", youtube.serviceLabel)
        assertEquals("YouTube", youtube.title)

        val youtuBe = SmartLinkClassifier.classify("https://youtu.be/dQw4w9WgXcQ")
        assertEquals(DrawerBucket.VIDEO, youtuBe!!.bucket)
        assertEquals("YouTube", youtuBe.title)

        val shorts = SmartLinkClassifier.classify("https://youtube.com/shorts/abc123")
        assertEquals(DrawerBucket.VIDEO, shorts!!.bucket)
        assertEquals("YouTube · Short", shorts.title)

        val tiktok = SmartLinkClassifier.classify("https://www.tiktok.com/@chef/video/123456789")
        assertEquals(DrawerBucket.VIDEO, tiktok!!.bucket)
        assertEquals("TikTok", tiktok.serviceLabel)
        assertEquals("@chef", tiktok.subtype)

        val vimeo = SmartLinkClassifier.classify("https://vimeo.com/123456789")
        assertEquals(DrawerBucket.VIDEO, vimeo!!.bucket)
        assertEquals("Vimeo", vimeo.title)

        val twitchClip = SmartLinkClassifier.classify("https://clips.twitch.tv/EpicPlay")
        assertEquals(DrawerBucket.VIDEO, twitchClip!!.bucket)
        assertEquals("Twitch · Clip", twitchClip.title)

        val igReel = SmartLinkClassifier.classify("https://www.instagram.com/reel/Cxyz123/")
        assertEquals(DrawerBucket.VIDEO, igReel!!.bucket)
        assertEquals("Instagram", igReel.serviceLabel)
        assertEquals("Reel", igReel.subtype)
        assertEquals("Instagram Reel", igReel.title)

        val igReels = SmartLinkClassifier.classify("https://instagram.com/reels/Cxyz999/")
        assertEquals(DrawerBucket.VIDEO, igReels!!.bucket)
        assertEquals("Instagram Reel", igReels.title)
    }

    @Test
    fun classifiesSocialServicesWithHandleAndSubredditExtraction() {
        val igPost = SmartLinkClassifier.classify("https://www.instagram.com/p/Cabc123/")
        assertEquals(DrawerBucket.SOCIAL, igPost!!.bucket)
        assertEquals("Instagram · Post", igPost.title)

        val igProfile = SmartLinkClassifier.classify("https://www.instagram.com/natgeo/")
        assertEquals(DrawerBucket.SOCIAL, igProfile!!.bucket)
        assertEquals("@natgeo", igProfile.subtype)

        val xPost = SmartLinkClassifier.classify("https://x.com/kotlin/status/123456789")
        assertEquals(DrawerBucket.SOCIAL, xPost!!.bucket)
        assertEquals("X", xPost.serviceLabel)
        assertEquals("@kotlin", xPost.subtype)
        assertEquals("X · @kotlin", xPost.title)

        val twitterPost =
            SmartLinkClassifier.classify("https://mobile.twitter.com/androiddev/status/999")
        assertEquals(DrawerBucket.SOCIAL, twitterPost!!.bucket)
        assertEquals("X · @androiddev", twitterPost.title)

        val xExplore = SmartLinkClassifier.classify("https://x.com/explore")
        assertEquals(DrawerBucket.SOCIAL, xExplore!!.bucket)
        assertNull(xExplore.subtype)
        assertEquals("X", xExplore.title)

        val threadsNet = SmartLinkClassifier.classify("https://www.threads.net/@zuck/post/123")
        assertEquals(DrawerBucket.SOCIAL, threadsNet!!.bucket)
        assertEquals("Threads · @zuck", threadsNet.title)

        val threadsCom = SmartLinkClassifier.classify("https://threads.com/@vipi")
        assertEquals(DrawerBucket.SOCIAL, threadsCom!!.bucket)
        assertEquals("Threads · @vipi", threadsCom.title)

        val redditSub =
            SmartLinkClassifier.classify("https://www.reddit.com/r/kotlin/comments/abc/great_post/")
        assertEquals(DrawerBucket.SOCIAL, redditSub!!.bucket)
        assertEquals("Reddit", redditSub.serviceLabel)
        assertEquals("r/kotlin", redditSub.subtype)
        assertEquals("Reddit · r/kotlin", redditSub.title)

        val reddIt = SmartLinkClassifier.classify("https://redd.it/xyz123")
        assertEquals(DrawerBucket.SOCIAL, reddIt!!.bucket)
        assertEquals("Reddit", reddIt.title)

        val bsky = SmartLinkClassifier.classify("https://bsky.app/profile/jay.bsky.team/post/3k123")
        assertEquals(DrawerBucket.SOCIAL, bsky!!.bucket)
        assertEquals("Bluesky · @jay.bsky.team", bsky.title)
    }

    @Test
    fun classifiesPlacesAndPlansWithPlaceParsing() {
        val gmapsPlace =
            SmartLinkClassifier.classify(
                "https://www.google.com/maps/place/Tartine+Bakery/@37.761,-122.424"
            )
        assertEquals(DrawerBucket.PLACES, gmapsPlace!!.bucket)
        assertEquals("Google Maps", gmapsPlace.serviceLabel)
        assertEquals("Tartine Bakery", gmapsPlace.subtype)
        assertEquals("Google Maps · Tartine Bakery", gmapsPlace.title)

        val gmapsQuery =
            SmartLinkClassifier.classify("https://maps.google.com/?q=Blue+Bottle+Coffee")
        assertEquals(DrawerBucket.PLACES, gmapsQuery!!.bucket)
        assertEquals("Google Maps · Blue Bottle Coffee", gmapsQuery.title)

        val gmapsShort = SmartLinkClassifier.classify("https://maps.app.goo.gl/abc123XYZ")
        assertEquals(DrawerBucket.PLACES, gmapsShort!!.bucket)
        assertEquals("Google Maps", gmapsShort.title)

        val appleMaps = SmartLinkClassifier.classify("https://maps.apple.com/?q=Caf%C3%A9+de+Flore")
        assertEquals(DrawerBucket.PLACES, appleMaps!!.bucket)
        assertEquals("Apple Maps · Café de Flore", appleMaps.title)

        val appleMapsCoords =
            SmartLinkClassifier.classify("https://maps.apple.com/?q=37.77,-122.41")
        assertEquals(DrawerBucket.PLACES, appleMapsCoords!!.bucket)
        assertNull(appleMapsCoords.subtype)

        val yelp =
            SmartLinkClassifier.classify("https://www.yelp.com/biz/tartine-bakery-san-francisco")
        assertEquals(DrawerBucket.PLACES, yelp!!.bucket)
        assertEquals("Yelp · Tartine Bakery San Francisco", yelp.title)

        val openTable =
            SmartLinkClassifier.classify("https://www.opentable.com/r/nopa-san-francisco")
        assertEquals(DrawerBucket.PLACES, openTable!!.bucket)
        assertEquals("OpenTable · Nopa San Francisco", openTable.title)

        val resy = SmartLinkClassifier.classify("https://resy.com/cities/ny/venues/carbone")
        assertEquals(DrawerBucket.PLACES, resy!!.bucket)
        assertEquals("Resy · Carbone", resy.title)

        val airbnb = SmartLinkClassifier.classify("https://www.airbnb.com/rooms/12345678")
        assertEquals(DrawerBucket.PLACES, airbnb!!.bucket)
        assertEquals("Airbnb · Stay", airbnb.title)

        val eventbrite =
            SmartLinkClassifier.classify(
                "https://www.eventbrite.com/e/tokyo-jazz-night-tickets-987654321"
            )
        assertEquals(DrawerBucket.PLACES, eventbrite!!.bucket)
        assertEquals("Eventbrite · Tokyo Jazz Night", eventbrite.title)

        val luma = SmartLinkClassifier.classify("https://lu.ma/design-dinner")
        assertEquals(DrawerBucket.PLACES, luma!!.bucket)
        assertEquals("Luma", luma.title)
    }

    @Test
    fun classifiesArticlesAndPreservesSnapshotMetadata() {
        val bare =
            SmartLinkClassifier.classify(
                "https://www.nytimes.com/2026/05/01/world/kyoto-coffee-culture.html"
            )
        assertEquals(DrawerBucket.ARTICLES, bare!!.bucket)
        assertTrue(bare.bucket.opensInImmersionBrowser)
        assertEquals("nytimes.com", bare.host)
        assertEquals("Kyoto Coffee Culture", bare.title)
        assertFalse(bare.hasSnapshotTitle)

        val withSnapshot =
            SmartLinkClassifier.classify(
                url = "https://www.nytimes.com/2026/05/01/world/kyoto-coffee-culture.html",
                snapshotTitle = "Kyoto’s Quiet Coffee Boom",
                snapshotSiteName = "The New York Times",
            )
        assertEquals(DrawerBucket.ARTICLES, withSnapshot!!.bucket)
        assertEquals("Kyoto’s Quiet Coffee Boom", withSnapshot.title)
        assertEquals("The New York Times", withSnapshot.serviceLabel)
        assertTrue(withSnapshot.hasSnapshotTitle)
    }

    @Test
    fun rejectsHostileSchemesCredentialsPortsAndPrivateHosts() {
        val rejected =
            listOf(
                "javascript:alert(1)",
                "file:///etc/passwd",
                "data:text/html,<h1>phish</h1>",
                "http://example.com/insecure",
                "https://localhost/admin",
                "https://127.0.0.1/secret",
                "https://192.168.1.10/router",
                "https://10.0.0.5/internal",
                "https://172.16.4.1/private",
                "https://printer.local/status",
                "https://service.internal/api",
                "https://hidden.onion/page",
                "https://user:pass@example.com/path",
                "https://example.com:8443/custom-port",
                "https://example.com/bad\u0000byte",
                "https://[::1]/ipv6",
            )
        for (url in rejected) {
            assertFalse(
                "Expected URL rejected: $url",
                SmartLinkClassifier.isValidPublicHttpsUrl(url),
            )
            assertNull("Expected classify null for: $url", SmartLinkClassifier.classify(url))
        }
    }

    @Test
    fun extractsBarePublicHttpsUrlsCleanlyAndDeduplicatesWithSnapshot() {
        val text =
            "Check out (https://en.wikipedia.org/wiki/Java_(programming_language)) and " +
                "https://open.spotify.com/track/abc123! Also ignore http://insecure.example.com " +
                "and javascript:alert(1) and https://127.0.0.1/test, duplicate " +
                "https://open.spotify.com/track/abc123."
        val urls = SmartLinkClassifier.extractPublicHttpsUrls(text)
        assertEquals(
            listOf(
                "https://en.wikipedia.org/wiki/Java_(programming_language)",
                "https://open.spotify.com/track/abc123",
            ),
            urls,
        )

        val combined =
            SmartLinkClassifier.extractLinks(
                text = text,
                snapshotUrl = "https://open.spotify.com/track/abc123",
                snapshotTitle = "Autumn Leaves",
            )
        assertEquals(2, combined.size)
        assertEquals(DrawerBucket.MUSIC, combined[0].bucket)
        assertEquals("Autumn Leaves", combined[0].title)
        assertTrue(combined[0].hasSnapshotTitle)
        assertEquals(DrawerBucket.ARTICLES, combined[1].bucket)

        val snippet =
            SmartLinkClassifier.surroundingSnippet(
                "Listen to this track right now https://open.spotify.com/track/abc123 so good",
                "https://open.spotify.com/track/abc123",
            )
        assertEquals("Listen to this track right now so good", snippet)
    }

    @Test
    fun matchesLocalSearchAcrossFieldsDiacriticsAndMultiTerms() {
        assertTrue(
            SmartLinkClassifier.matchesQuery(
                query = "cafe flore",
                title = "Café de Flore",
                host = "maps.apple.com",
                serviceLabel = "Apple Maps",
                subtype = "Café de Flore",
                snippet = "Meet at 5pm",
                senderName = "Camille",
            )
        )
        assertTrue(
            SmartLinkClassifier.matchesQuery(
                query = "apple camille",
                title = "Café de Flore",
                serviceLabel = "Apple Maps",
                senderName = "Camille",
            )
        )
        assertTrue(
            SmartLinkClassifier.matchesQuery(
                query = "r/kotlin",
                title = "Coroutines tip",
                host = "reddit.com",
                serviceLabel = "Reddit",
                subtype = "r/kotlin",
            )
        )
        assertTrue(
            SmartLinkClassifier.matchesQuery(
                query = "train station",
                title = null,
                serviceLabel = "Voice note",
                transcript = "Let us meet outside the train station",
            )
        )
        assertFalse(
            SmartLinkClassifier.matchesQuery(
                query = "spotify",
                title = "Café de Flore",
                host = "maps.apple.com",
                serviceLabel = "Apple Maps",
            )
        )
    }
}
