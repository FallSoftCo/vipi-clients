package co.fallsoft.vipi.auth

import org.junit.Assert.*
import org.junit.Test

class FriendInvitationLinkTest {
    @Test
    fun opaqueLinksAndPlayReferrersRemainDistinctFromUsernameSearch() {
        val token = "Aa_-" + "x".repeat(39)
        val url = "https://api.mambovipi.app/invite/join/$token"
        assertEquals(token, FriendInvitationLink.token(url))
        assertEquals(
            token,
            FriendInvitationLink.token("co.fallsoft.vipi://invite/join/$token"),
        )
        assertEquals(
            token,
            FriendInvitationLink.token(
                "HTTPS://API.MAMBOVIPI.APP/invite/join/$token/?fbclid=IwAR123&utm_source=ig#top"
            ),
        )
        assertEquals(
            token,
            FriendInvitationLink.token(
                "https://mambovipi.app/invite/join/$token?igsh=abc123&ref=share"
            ),
        )
        assertEquals(
            token,
            FriendInvitationLink.token("CO.FALLSOFT.VIPI://INVITE/join/$token?utm_medium=social#s"),
        )
        assertNull(FriendInvitationLink.username(url))
        assertEquals(
            token,
            FriendInvitationLink.referrerToken("utm_source=share&vipi_invite=$token"),
        )
        for (invalid in
            listOf(
                url + "x",
                url.dropLast(1),
                url + "//",
                url.replace("https", "http"),
                url.replace("api.", "unknown."),
                url.replace("_", "%5F"),
                url.replace("/join/", "/Join/"),
                "https://user@api.mambovipi.app/invite/join/$token",
                "https://api.mambovipi.app:443/invite/join/$token",
            )) assertNull(invalid, FriendInvitationLink.token(invalid))
        for (invalid in
            listOf(
                "vipi_invite=$token&vipi_invite=$token",
                "utm_source=$token",
                "vipi_invite=%2F$token",
            )) assertNull(invalid, FriendInvitationLink.referrerToken(invalid))
    }

    @Test
    fun groupInviteLinksAndReferrersRemainDistinctFromFriendLinks() {
        val token = "Bb_-" + "y".repeat(39)
        val httpsUrl = FriendInvitationLink.groupUrl(token)
        assertEquals("https://api.mambovipi.app/invite/group/$token", httpsUrl)
        assertEquals(token, FriendInvitationLink.groupToken(httpsUrl))
        assertEquals(
            token,
            FriendInvitationLink.groupToken("co.fallsoft.vipi://invite/group/$token"),
        )
        assertEquals(
            token,
            FriendInvitationLink.groupToken("$httpsUrl/?fbclid=xyz&utm_campaign=grp#frag"),
        )
        assertEquals(
            token,
            FriendInvitationLink.groupToken("HTTPS://MAMBOVIPI.APP/invite/group/$token?igsh=999"),
        )
        assertNull(FriendInvitationLink.token(httpsUrl))
        assertNull(FriendInvitationLink.username(httpsUrl))
        assertEquals(
            token,
            FriendInvitationLink.referrerGroupToken("utm_source=share&vipi_group_invite=$token"),
        )
        assertNull(FriendInvitationLink.referrerToken("vipi_group_invite=$token"))
        assertNull(FriendInvitationLink.referrerGroupToken("vipi_invite=$token"))
        for (invalid in
            listOf(
                httpsUrl + "z",
                httpsUrl.dropLast(1),
                httpsUrl + "//",
                httpsUrl.replace("https", "http"),
                httpsUrl.replace("/group/", "/Group/"),
                "https://api.mambovipi.app/invite/join/$token",
            )) assertNull(invalid, FriendInvitationLink.groupToken(invalid))
    }

    @Test
    fun invitationAcceptsBothEntryPointsWithoutAnAuthOrMessageAction() {
        for (url in
            listOf(
                "https://api.mambovipi.app/invite/Alice_123",
                "https://api.mambovipi.app/invite/Alice_123/",
                "https://api.mambovipi.app/invite/Alice_123?fbclid=IwAR999&utm_source=wa#frag",
                "https://mambovipi.app/invite/Alice_123?igsh=xyz&ref=story",
                "co.fallsoft.vipi://invite/Alice_123",
                "co.fallsoft.vipi://invite/Alice_123/?utm_medium=dm",
            )) {
            assertEquals(url, "alice_123", FriendInvitationLink.username(url))
        }
        assertEquals(
            "friend",
            FriendInvitationLink.username("HTTPS://API.MAMBOVIPI.APP/invite/friend"),
        )
    }

    @Test
    fun rejectsImpersonationMalformedLinksAndAuthenticationCallbacks() {
        for (url in
            listOf(
                "https://evil.example/invite/alice",
                "http://api.mambovipi.app/invite/alice",
                "https://api.mambovipi.app.evil.example/invite/alice",
                "https://alice@api.mambovipi.app/invite/bob",
                "https://api.mambovipi.app:443/invite/alice",
                "https://api.mambovipi.app/invite/alice/extra",
                "https://api.mambovipi.app/invite/alice//",
                "https://api.mambovipi.app/invite/%61lice",
                "https://api.mambovipi.app/invite/%2falice",
                "https://api.mambovipi.app/invite/аlice",
                "https://api.mambovipi.app/invite/1alice",
                "https://api.mambovipi.app/invite/a",
                "https://api.mambovipi.app/invite/" + "a".repeat(25),
                "https://api.mambovipi.app/invite/admin",
                "https://api.mambovipi.app/invite/vBot",
                "https://api.mambovipi.app/invite/join",
                "https://api.mambovipi.app/invite/group",
                "https://mambovipi.app/invite/JOIN",
                "co.fallsoft.vipi://invite/Group",
                "co.fallsoft.vipi://auth/callback?code=untouched&state=untouched",
                "not a URL",
            )) assertNull(url, FriendInvitationLink.username(url))
    }

    @Test
    fun malformedInviteUrlsDetectedWithoutCapturingOAuthOrExternalLinks() {
        for (malformed in
            listOf(
                "https://api.mambovipi.app/invite/join/truncated",
                "https://api.mambovipi.app/invite/group/short",
                "https://mambovipi.app/invite/!!",
                "co.fallsoft.vipi://invite/join/bad",
                "co.fallsoft.vipi://invite/",
            )) {
            assertTrue(malformed, FriendInvitationLink.isInviteUrl(malformed))
            assertNull(FriendInvitationLink.token(malformed))
            assertNull(FriendInvitationLink.groupToken(malformed))
            assertNull(FriendInvitationLink.username(malformed))
        }
        for (nonInvite in
            listOf(
                "co.fallsoft.vipi://auth/callback?code=abc&state=xyz",
                "https://evil.example/invite/join/truncated",
                "https://api.mambovipi.app/privacy",
                "not a URL",
            )) {
            assertFalse(nonInvite, FriendInvitationLink.isInviteUrl(nonInvite))
        }
    }
}
