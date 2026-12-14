import XCTest
@testable import VipiCore

final class SmartLinkClassifierTests: XCTestCase {
    func testMusicClassificationAndSubtypes() throws {
        let track = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT?si=abc"))
        XCTAssertEqual(track.bucket, .music)
        XCTAssertEqual(track.serviceLabel, "Spotify")
        XCTAssertEqual(track.subtype, "Track")
        XCTAssertEqual(track.title, "Spotify · Track")
        XCTAssertEqual(track.fallbackLabel, "Spotify · Track")

        let intlAlbum = try XCTUnwrap(
            SmartLinkClassifier.classify(
                url: "https://open.spotify.com/intl-es/album/1ATL5GLyefJaxhQzSPVrLX",
                snapshotTitle: "Scorpion"))
        XCTAssertEqual(intlAlbum.bucket, .music)
        XCTAssertEqual(intlAlbum.serviceLabel, "Spotify")
        XCTAssertEqual(intlAlbum.subtype, "Album")
        XCTAssertEqual(intlAlbum.title, "Scorpion")
        XCTAssertEqual(intlAlbum.fallbackLabel, "Spotify · Album")

        let spotifyShort = try XCTUnwrap(SmartLinkClassifier.classify(url: "https://spotify.link/abc123"))
        XCTAssertEqual(spotifyShort.bucket, .music)
        XCTAssertEqual(spotifyShort.serviceLabel, "Spotify")

        let appleSong = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://music.apple.com/us/album/abbey-road/1441164426?i=1441164589"))
        XCTAssertEqual(appleSong.bucket, .music)
        XCTAssertEqual(appleSong.serviceLabel, "Apple Music")
        XCTAssertEqual(appleSong.subtype, "Track")

        let appleAlbum = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://music.apple.com/jp/album/abbey-road/1441164426"))
        XCTAssertEqual(appleAlbum.bucket, .music)
        XCTAssertEqual(appleAlbum.subtype, "Album")
        XCTAssertEqual(appleAlbum.title, "Apple Music · Album")

        let ytMusic = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://music.youtube.com/playlist?list=PL123"))
        XCTAssertEqual(ytMusic.bucket, .music)
        XCTAssertEqual(ytMusic.serviceLabel, "YouTube Music")
        XCTAssertEqual(ytMusic.subtype, "Playlist")

        let soundcloud = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://soundcloud.com/artist/sets/summer-mix"))
        XCTAssertEqual(soundcloud.bucket, .music)
        XCTAssertEqual(soundcloud.serviceLabel, "SoundCloud")
        XCTAssertEqual(soundcloud.subtype, "Playlist")

        let bandcamp = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://khruangbin.bandcamp.com/album/con-todo-el-mundo"))
        XCTAssertEqual(bandcamp.bucket, .music)
        XCTAssertEqual(bandcamp.serviceLabel, "Bandcamp")
        XCTAssertEqual(bandcamp.subtype, "Album")

        let tidal = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://tidal.com/browse/track/77610756"))
        XCTAssertEqual(tidal.bucket, .music)
        XCTAssertEqual(tidal.serviceLabel, "TIDAL")
        XCTAssertEqual(tidal.subtype, "Track")
    }

    func testVideoClassificationIncludingInstagramReels() throws {
        let ytWatch = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        XCTAssertEqual(ytWatch.bucket, .video)
        XCTAssertEqual(ytWatch.serviceLabel, "YouTube")
        XCTAssertEqual(ytWatch.subtype, "Video")
        XCTAssertEqual(ytWatch.host, "youtube.com")

        let ytShort = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://youtube.com/shorts/abcdef12345"))
        XCTAssertEqual(ytShort.bucket, .video)
        XCTAssertEqual(ytShort.subtype, "Short")

        let ytShortDomain = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://youtu.be/dQw4w9WgXcQ"))
        XCTAssertEqual(ytShortDomain.bucket, .video)
        XCTAssertEqual(ytShortDomain.serviceLabel, "YouTube")

        let tiktok = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.tiktok.com/@chef/video/7234567890"))
        XCTAssertEqual(tiktok.bucket, .video)
        XCTAssertEqual(tiktok.serviceLabel, "TikTok")
        XCTAssertEqual(tiktok.subtype, "Video")

        let vimeo = try XCTUnwrap(SmartLinkClassifier.classify(url: "https://vimeo.com/76979871"))
        XCTAssertEqual(vimeo.bucket, .video)
        XCTAssertEqual(vimeo.serviceLabel, "Vimeo")
        XCTAssertEqual(vimeo.subtype, "Video")

        let twitch = try XCTUnwrap(SmartLinkClassifier.classify(url: "https://clips.twitch.tv/FunClip"))
        XCTAssertEqual(twitch.bucket, .video)
        XCTAssertEqual(twitch.serviceLabel, "Twitch")
        XCTAssertEqual(twitch.subtype, "Clip")

        let igReel = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.instagram.com/reel/Cx123456789/"))
        XCTAssertEqual(igReel.bucket, .video)
        XCTAssertEqual(igReel.serviceLabel, "Instagram")
        XCTAssertEqual(igReel.subtype, "Reel")
        XCTAssertEqual(igReel.title, "Instagram · Reel")

        let igReelsPlural = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://instagram.com/reels/Cy999/"))
        XCTAssertEqual(igReelsPlural.bucket, .video)
        XCTAssertEqual(igReelsPlural.subtype, "Reel")
    }

    func testSocialClassificationAndHandleSubredditExtraction() throws {
        let igPost = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.instagram.com/p/Cx123456789/"))
        XCTAssertEqual(igPost.bucket, .social)
        XCTAssertEqual(igPost.serviceLabel, "Instagram")
        XCTAssertEqual(igPost.subtype, "Post")

        let igProfile = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://instagram.com/natgeo"))
        XCTAssertEqual(igProfile.bucket, .social)
        XCTAssertEqual(igProfile.subtype, "@natgeo")

        let xPost = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://x.com/swiftlang/status/1800000000"))
        XCTAssertEqual(xPost.bucket, .social)
        XCTAssertEqual(xPost.serviceLabel, "X")
        XCTAssertEqual(xPost.subtype, "@swiftlang")
        XCTAssertEqual(xPost.title, "X · @swiftlang")

        let twitterProfile = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://twitter.com/apple"))
        XCTAssertEqual(twitterProfile.bucket, .social)
        XCTAssertEqual(twitterProfile.serviceLabel, "X")
        XCTAssertEqual(twitterProfile.subtype, "@apple")

        let threadsNet = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.threads.net/@zuck/post/C123"))
        XCTAssertEqual(threadsNet.bucket, .social)
        XCTAssertEqual(threadsNet.serviceLabel, "Threads")
        XCTAssertEqual(threadsNet.subtype, "@zuck")

        let threadsCom = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.threads.com/@threads"))
        XCTAssertEqual(threadsCom.bucket, .social)
        XCTAssertEqual(threadsCom.subtype, "@threads")

        let reddit = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.reddit.com/r/swift/comments/1abc/concurrency"))
        XCTAssertEqual(reddit.bucket, .social)
        XCTAssertEqual(reddit.serviceLabel, "Reddit")
        XCTAssertEqual(reddit.subtype, "r/swift")
        XCTAssertEqual(reddit.title, "Reddit · r/swift")

        let redditShort = try XCTUnwrap(SmartLinkClassifier.classify(url: "https://redd.it/1abcde"))
        XCTAssertEqual(redditShort.bucket, .social)
        XCTAssertEqual(redditShort.serviceLabel, "Reddit")

        let bsky = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://bsky.app/profile/jay.bsky.social/post/3k123"))
        XCTAssertEqual(bsky.bucket, .social)
        XCTAssertEqual(bsky.serviceLabel, "Bluesky")
        XCTAssertEqual(bsky.subtype, "@jay.bsky.social")
    }

    func testPlacesClassificationAndPlaceExtraction() throws {
        let gmaps = try XCTUnwrap(
            SmartLinkClassifier.classify(
                url: "https://www.google.com/maps/place/Tartine+Bakery/@37.7614,-122.4241"))
        XCTAssertEqual(gmaps.bucket, .places)
        XCTAssertEqual(gmaps.serviceLabel, "Google Maps")
        XCTAssertEqual(gmaps.subtype, "Tartine Bakery")
        XCTAssertEqual(gmaps.title, "Google Maps · Tartine Bakery")

        let gmapsSubdomain = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://maps.google.com/?q=Blue+Bottle+Coffee"))
        XCTAssertEqual(gmapsSubdomain.bucket, .places)
        XCTAssertEqual(gmapsSubdomain.subtype, "Blue Bottle Coffee")

        let gmapsShort = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://maps.app.goo.gl/xyz987"))
        XCTAssertEqual(gmapsShort.bucket, .places)
        XCTAssertEqual(gmapsShort.serviceLabel, "Google Maps")

        let appleMaps = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://maps.apple.com/?q=Ramen+Nagi&ll=37.44,-122.16"))
        XCTAssertEqual(appleMaps.bucket, .places)
        XCTAssertEqual(appleMaps.serviceLabel, "Apple Maps")
        XCTAssertEqual(appleMaps.subtype, "Ramen Nagi")
        XCTAssertEqual(appleMaps.title, "Apple Maps · Ramen Nagi")

        let yelp = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.yelp.com/biz/nopa-san-francisco"))
        XCTAssertEqual(yelp.bucket, .places)
        XCTAssertEqual(yelp.serviceLabel, "Yelp")
        XCTAssertEqual(yelp.subtype, "Nopa San Francisco")

        let openTable = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.opentable.com/r/zuni-cafe-san-francisco"))
        XCTAssertEqual(openTable.bucket, .places)
        XCTAssertEqual(openTable.serviceLabel, "OpenTable")

        let resy = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://resy.com/cities/sf/venues/state-bird-provisions"))
        XCTAssertEqual(resy.bucket, .places)
        XCTAssertEqual(resy.serviceLabel, "Resy")
        XCTAssertEqual(resy.subtype, "State Bird Provisions")

        let airbnb = try XCTUnwrap(SmartLinkClassifier.classify(url: "https://www.airbnb.com/rooms/12345678"))
        XCTAssertEqual(airbnb.bucket, .places)
        XCTAssertEqual(airbnb.serviceLabel, "Airbnb")
        XCTAssertEqual(airbnb.subtype, "Stay")

        let eventbrite = try XCTUnwrap(
            SmartLinkClassifier.classify(
                url: "https://www.eventbrite.com/e/sunset-jazz-night-tickets-987654321"))
        XCTAssertEqual(eventbrite.bucket, .places)
        XCTAssertEqual(eventbrite.serviceLabel, "Eventbrite")
        XCTAssertEqual(eventbrite.subtype, "Sunset Jazz Night")

        let luma = try XCTUnwrap(SmartLinkClassifier.classify(url: "https://lu.ma/swift-meetup"))
        XCTAssertEqual(luma.bucket, .places)
        XCTAssertEqual(luma.serviceLabel, "Luma")
        XCTAssertEqual(luma.subtype, "Event")
    }

    func testArticlesAndSecurityRejections() throws {
        let article = try XCTUnwrap(
            SmartLinkClassifier.classify(
                url: "https://www.nytimes.com/2026/05/01/world/story.html",
                snapshotTitle: "Morning Briefing",
                snapshotSiteName: "The New York Times"))
        XCTAssertEqual(article.bucket, .articles)
        XCTAssertTrue(article.bucket.opensInImmersionBrowser)
        XCTAssertEqual(article.host, "nytimes.com")
        XCTAssertEqual(article.serviceLabel, "The New York Times")
        XCTAssertEqual(article.title, "Morning Briefing")

        // Non-maps google.com URL stays in articles, not places.
        let googleSearch = try XCTUnwrap(
            SmartLinkClassifier.classify(url: "https://www.google.com/search?q=swift"))
        XCTAssertEqual(googleSearch.bucket, .articles)

        // Reject unsafe schemes, credentials, non-443 ports, and private/local hosts.
        let rejected = [
            "http://open.spotify.com/track/123",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "data:text/html,<h1>hi</h1>",
            "https://user:pass@example.com/path",
            "https://localhost/test",
            "https://printer.local/doc",
            "https://corp.internal/wiki",
            "https://127.0.0.1/api",
            "https://192.168.1.1/admin",
            "https://10.0.0.1/secret",
            "https://169.254.169.254/latest",
            "https://[::1]/loopback",
            "https://example.com:8443/path",
            "https://8.8.8.8/dns"
        ]
        for bad in rejected {
            XCTAssertNil(SmartLinkClassifier.classify(url: bad), "Expected rejection for \(bad)")
        }
    }

    func testExtractPublicURLsDeduplicatesAndHandlesPunctuation() {
        let text = """
            Listen to https://open.spotify.com/track/abc123! Also see \
            (https://en.wikipedia.org/wiki/Swift_(programming_language)), \
            duplicate HTTPS://OPEN.SPOTIFY.COM/track/abc123, \
            unsafe http://example.com and javascript:alert(1) and https://192.168.1.5/x, \
            and meet at "https://maps.apple.com/?q=Tartine".
            """
        let extracted = SmartLinkClassifier.extractPublicURLs(from: text)
        XCTAssertEqual(
            extracted,
            [
                "https://open.spotify.com/track/abc123",
                "https://en.wikipedia.org/wiki/Swift_(programming_language)",
                "https://maps.apple.com/?q=Tartine"
            ])
    }

    func testLocalSearchQueryMatching() {
        XCTAssertTrue(
            SmartLinkClassifier.matches(
                query: "",
                title: "Café de Flore",
                host: "maps.apple.com",
                serviceLabel: "Apple Maps",
                subtype: "Café de Flore",
                snippet: "Dinner Friday"))
        XCTAssertTrue(
            SmartLinkClassifier.matches(
                query: "cafe maps friday",
                title: "Café de Flore",
                host: "maps.apple.com",
                serviceLabel: "Apple Maps",
                subtype: "Café de Flore",
                snippet: "Dinner Friday"))
        XCTAssertTrue(
            SmartLinkClassifier.matches(
                query: "reddit swift",
                title: "Strict Concurrency Tips",
                host: "reddit.com",
                serviceLabel: "Reddit",
                subtype: "r/swift",
                snippet: nil))
        XCTAssertFalse(
            SmartLinkClassifier.matches(
                query: "spotify jazz",
                title: "Morning Briefing",
                host: "nytimes.com",
                serviceLabel: "NYTimes",
                subtype: nil,
                snippet: "World news"))
    }
}
