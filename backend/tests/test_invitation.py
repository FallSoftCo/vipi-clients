"""Public invitation pages need no account lookup or authenticated session."""

import httpx
from html import unescape
from fastapi import FastAPI

from vipi.public_pages import install


async def test_invitation_preserves_name_without_disclosing_a_profile():
    app = FastAPI()
    install(app)  # Deliberately no database, identity service, or user records.
    async with httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app), base_url="https://vipi.test"
    ) as client:
        response = await client.get("/invite/Alice_123")
        assert response.status_code == 200
        assert "@alice_123" in response.text
        assert "New chat" in response.text and "username" in response.text
        assert 'href="co.fallsoft.vipi://invite/alice_123"' in response.text
        assert "Tap Find friend" in response.text
        assert "in testing" in response.text and "after store approval" in response.text
        assert "Set-Cookie" not in response.headers
        assert response.headers["Referrer-Policy"] == "no-referrer"
        assert response.headers["Cache-Control"] == "no-store"
        assert response.headers["X-Robots-Tag"] == "noindex, nofollow, noarchive"
        assert "<script" not in response.text
        assert "<form" not in response.text
        assert (
            "apps.apple.com" not in response.text
            and "play.google.com" not in response.text
        )
        # A well-formed but nonexistent username behaves identically. This link
        # never confirms whether a person has an account or exposes their name.
        unknown = await client.get("/invite/nobody_has_this_name")
        assert unknown.status_code == 200
        assert "@nobody_has_this_name" in unknown.text


async def test_invalid_invitation_cannot_inject_content_or_impersonate_system():
    app = FastAPI()
    install(app)
    async with httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app), base_url="https://vipi.test"
    ) as client:
        for name in (
            "vbot",
            "admin",
            "a",
            "1alice",
            "a" * 25,
            "%3Cscript%3E",
            "%22onload%3Dalert(1)",
        ):
            response = await client.get("/invite/" + name)
            assert response.status_code == 404
            assert "This invitation isn't valid" in unescape(response.text)
            assert "<script>" not in response.text and "onload=" not in response.text
            assert response.headers["X-Robots-Tag"].startswith("noindex")


async def test_link_associations_bind_only_production_apps_and_invite_route():
    app = FastAPI()
    install(app)
    async with httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app), base_url="https://vipi.test"
    ) as client:
        apple = await client.get("/.well-known/apple-app-site-association")
        assert apple.status_code == 200
        assert apple.headers["content-type"] == "application/json"
        assert apple.json()["applinks"]["details"] == [
            {
                "appIDs": ["3TNL2455JT.co.fallsoft.vipi"],
                "components": [
                    {"/": "/invite/*", "comment": "Open a friend invitation in Vipi"}
                ],
            }
        ]
        android = await client.get("/.well-known/assetlinks.json")
        assert android.status_code == 200
        target = android.json()[0]["target"]
        assert target["package_name"] == "co.fallsoft.vipi"
        assert target["namespace"] == "android_app"
        # No debug or locally upload-signed installation is declared trusted.
        assert target["sha256_cert_fingerprints"] == [
            "42:58:FE:AF:D4:BF:C9:EE:88:5D:A6:F1:FF:CE:AE:6A:BF:98:C0:03:93:04:C2:29:1F:D3:E6:23:0A:DB:EF:82"
        ]


async def test_one_time_invite_landing_carries_only_the_selected_store_handoff():
    import logging
    from urllib.parse import parse_qs, urlsplit
    from html.parser import HTMLParser

    class Links(HTMLParser):
        def __init__(self):
            super().__init__()
            self.hrefs = []
            self.banner = None
            self.preview_image = None

        def handle_starttag(self, tag, attrs):
            attrs = dict(attrs)
            if tag == "a":
                self.hrefs.append(attrs["href"])
            if tag == "meta" and attrs.get("name") == "apple-itunes-app":
                self.banner = attrs["content"]
            if tag == "meta" and attrs.get("property") == "og:image":
                self.preview_image = attrs["content"]

    app = FastAPI()
    install(app)
    token = "S" * 43
    path = "/invite/join/" + token
    url = "https://api.mambovipi.app" + path
    async with httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app), base_url="https://vipi.test"
    ) as client:
        page = await client.get(path)
        assert page.status_code == 200
        assert (
            page.headers["Cache-Control"] == "no-store"
            and page.headers["Referrer-Policy"] == "no-referrer"
        )
        assert page.headers["X-Robots-Tag"] == "noindex, nofollow, noarchive"
        assert (
            "set-cookie" not in page.headers
            and "<script" not in page.text
            and "<form" not in page.text
        )
        links = Links()
        links.feed(page.text)
        # Safari stays in the browser for same-domain links. Use its banner
        # and the original message as the iPhone return path.
        assert url not in links.hrefs
        assert "https://apps.apple.com/app/id6832624092" in links.hrefs
        assert (
            "app-id=6832624092" in links.banner
            and "app-clip-bundle-id=co.fallsoft.vipi.Clip" in links.banner
        )
        assert (
            "app-argument=" + url in links.banner
            and "app-clip-display=card" in links.banner
        )
        assert links.preview_image == "https://mambovipi.app/assets/icon.png"
        play = next(
            link for link in links.hrefs if link.startswith("https://play.google.com/")
        )
        assert parse_qs(urlsplit(play).query) == {
            "id": ["co.fallsoft.vipi"],
            "referrer": ["vipi_invite=" + token],
        }
        assert not any(link.startswith("co.fallsoft.vipi:") for link in links.hrefs)
        assert (await client.head(path)).content == b""
        bad = await client.get("/invite/join/bad%3Cscript%3E")
        assert bad.status_code == 404 and "<script>" not in bad.text
        assoc = (await client.get("/.well-known/apple-app-site-association")).json()
        assert assoc["appclips"] == {"apps": ["3TNL2455JT.co.fallsoft.vipi.Clip"]}
    access = logging.getLogger("uvicorn.access")
    record = access.makeRecord(
        access.name,
        logging.INFO,
        "",
        0,
        "%s %s %s %s %s",
        ("peer", "GET", path + "?x=1", "1.1", 200),
        None,
    )
    assert not access.filter(record)
    record.args = ("peer", "POST", "/v1/invitations/claim?token=" + token, "1.1", 422)
    assert not access.filter(record)
    record.args = ("peer", "GET", "/help", "1.1", 200)
    assert access.filter(record)
