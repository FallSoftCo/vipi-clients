package co.fallsoft.vipi.auth

import org.junit.Assert.*
import org.junit.Test

class FriendInvitationLinkTest {
    @Test
    fun opaqueLinksAndPlayReferrersRemainDistinctFromUsernameSearch() {
        val token = "Aa_-" + "x".repeat(39)
        val url = "https://api.mambovipi.app/invite/join/$token"
        assertEquals(token, FriendInvitationLink.token(url))
        assertNull(FriendInvitationLink.username(url))
        assertEquals(
            token,
            FriendInvitationLink.referrerToken("utm_source=share&vipi_invite=$token"),
        )
        for (invalid in
            listOf(
                url + "x",
                url.dropLast(1),
                url + "#x",
                url + "?x",
                url.replace("https", "http"),
                url.replace("api.", "unknown."),
                url.replace("_", "%5F"),
                url.replace("/join/", "/Join/"),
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
                httpsUrl + "?extra=1",
                httpsUrl + "#frag",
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
                "co.fallsoft.vipi://invite/Alice_123",
            )) {
            assertEquals("alice_123", FriendInvitationLink.username(url))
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
                "https://api.mambovipi.app/invite/alice?next=evil",
                "https://api.mambovipi.app/invite/alice#fragment",
                "https://api.mambovipi.app/invite/alice/extra",
                "https://api.mambovipi.app/invite/alice/",
                "https://api.mambovipi.app/invite/%61lice",
                "https://api.mambovipi.app/invite/%2falice",
                "https://api.mambovipi.app/invite/аlice",
                "https://api.mambovipi.app/invite/1alice",
                "https://api.mambovipi.app/invite/a",
                "https://api.mambovipi.app/invite/" + "a".repeat(25),
                "https://api.mambovipi.app/invite/admin",
                "https://api.mambovipi.app/invite/vBot",
                "co.fallsoft.vipi://auth/callback?code=untouched&state=untouched",
                "not a URL",
            )) assertNull(url, FriendInvitationLink.username(url))
    }
}
