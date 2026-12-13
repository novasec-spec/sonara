package com.novasec.sonara

import com.novasec.sonara.online.OnlineLogic
import com.novasec.sonara.online.OnlineSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Samples are trimmed copies of real answers from Audius, the Internet Archive and Radio Browser. */
class Milestone4Test {

    private val audius = """
        {"data":[
          {"id":"ZRRBr6","title":"Baila","duration":184,"genre":"Electronic","permalink":"/rixx/baila",
           "is_streamable":true,"is_stream_gated":false,"is_downloadable":true,"is_download_gated":false,
           "orig_filename":"Baila.mp3","license":"All rights reserved",
           "artwork":{"150x150":"https://a/150.jpg","480x480":"https://a/480.jpg","1000x1000":"https://a/1000.jpg"},
           "user":{"id":"u1","name":"Rixx","handle":"rixx"}},
          {"id":"Gated1","title":"Locked","duration":200,"is_streamable":true,"is_stream_gated":true,"user":{"name":"X"}},
          {"id":"NoDl","title":"Stream only","duration":61,"is_streamable":true,"is_stream_gated":false,
           "is_downloadable":true,"is_download_gated":true,"artwork":null,"user":{"name":"","handle":"handleonly"}},
          {"id":"Off","title":"Off","duration":10,"is_streamable":false,"user":{"name":"Y"}}
        ]}
    """.trimIndent()

    @Test fun audiusSkipsLockedTracksAndOffersOnlyAllowedDownloads() {
        val t = OnlineLogic.parseAudiusTracks(audius)
        assertEquals(listOf("ZRRBr6", "NoDl"), t.map { it.id })
        val a = t[0]
        assertEquals("Rixx", a.artist)
        assertEquals(184_000L, a.durationMs)
        assertEquals("https://a/480.jpg", a.artworkUrl)
        assertEquals("https://api.audius.co/v1/tracks/ZRRBr6/stream?app_name=SONARA", a.streamUrl)
        assertEquals("https://api.audius.co/v1/tracks/ZRRBr6/download?app_name=SONARA", a.downloadUrl)
        assertEquals("Rixx - Baila.mp3", a.downloadName)
        assertEquals("https://audius.co/rixx/baila", a.pageUrl)
        val b = t[1]
        assertFalse(b.canDownload)
        assertNull(b.artworkUrl)
        assertEquals("handleonly", b.artist)
    }

    @Test fun audiusUrlsEncodeGenresAndQueries() {
        assertTrue(OnlineLogic.audiusTrendingUrl("Hip-Hop/Rap").endsWith("&genre=Hip-Hop%2FRap"))
        assertTrue(OnlineLogic.audiusTrendingUrl("Drum & Bass").endsWith("&genre=Drum%20%26%20Bass"))
        assertTrue(OnlineLogic.audiusSearchUrl("lo fi").endsWith("&query=lo%20fi"))
    }

    @Test fun keysRoundTrip() {
        val k = OnlineLogic.key(OnlineSource.ARCHIVE, "ird059/01 - Song.mp3")
        assertEquals("net:archive:ird059/01 - Song.mp3", k)
        assertEquals(OnlineSource.ARCHIVE to "ird059/01 - Song.mp3", OnlineLogic.parseKey(k))
        assertNull(OnlineLogic.parseKey("12345"))
        assertNull(OnlineLogic.parseKey("net:nope:1"))
        assertFalse(OnlineLogic.isOnlineKey("42"))
    }

    private val archiveSearch = """
        {"response":{"numFound":3,"docs":[
          {"identifier":"cc001","title":"Night Drive","creator":["Lumen","Other"],"licenseurl":"http://creativecommons.org/licenses/by-nc-sa/3.0/","downloads":900,"date":"2009-03-01T00:00:00Z"},
          {"identifier":"nolicense","title":"No licence"},
          {"identifier":"cc002","title":"Rain","creator":"Mist","licenseurl":"https://creativecommons.org/publicdomain/zero/1.0/","downloads":12}
        ]}}
    """.trimIndent()

    @Test fun archiveSearchKeepsOnlyCreativeCommonsItems() {
        val items = OnlineLogic.parseArchiveSearch(archiveSearch)
        assertEquals(listOf("cc001", "cc002"), items.map { it.id })
        assertEquals("Lumen", items[0].creator)
        assertEquals("2009-03-01", items[0].date)
        assertEquals("https://archive.org/services/img/cc001", items[0].thumbUrl)
    }

    @Test fun archiveSearchUrlIsEncoded() {
        val u = OnlineLogic.archiveSearchUrl("deep house!")
        assertTrue(u.startsWith("https://archive.org/advancedsearch.php?q="))
        assertTrue(u.contains("fl%5B%5D=identifier"))
        assertTrue(u.contains("deep%20AND%20house"))
        assertFalse(u.contains("!"))
        assertTrue(u.endsWith("&output=json"))
    }

    private val archiveMeta = """
        {"server":"ia800","dir":"/1/items/cc001","metadata":{"identifier":"cc001","title":"Night Drive","creator":"Lumen",
          "licenseurl":"http://creativecommons.org/licenses/by/3.0/","subject":"electronic; ambient"},
         "files":[
          {"name":"02 Second.flac","format":"Flac","track":"2"},
          {"name":"02 Second.mp3","format":"VBR MP3","title":"Second","track":"2/3","length":"125.5"},
          {"name":"01_First_Song.mp3","format":"VBR MP3","track":"1/3","length":"3:05"},
          {"name":"cover.jpg","format":"JPEG"}
        ]}
    """.trimIndent()

    @Test fun archiveTracksPickMp3InTrackOrder() {
        val t = OnlineLogic.parseArchiveTracks("cc001", archiveMeta)
        assertEquals(listOf("First Song", "Second"), t.map { it.title })
        assertEquals(185_000L, t[0].durationMs)
        assertEquals(125_500L, t[1].durationMs)
        assertEquals("https://archive.org/download/cc001/01_First_Song.mp3", t[0].streamUrl)
        assertEquals("https://archive.org/download/cc001/02%20Second.mp3", t[1].downloadUrl)
        assertEquals("Lumen", t[0].artist)
        assertEquals("Night Drive", t[0].album)
        assertEquals("electronic", t[0].genre)
        assertTrue(t.all { it.canDownload })
    }

    @Test fun archiveItemsWithoutCreativeCommonsGiveNoTracks() {
        val noCc = archiveMeta.replace("http://creativecommons.org/licenses/by/3.0/", "http://example.com/all-rights")
        assertTrue(OnlineLogic.parseArchiveTracks("cc001", noCc).isEmpty())
    }

    @Test fun licenceLabels() {
        assertEquals("CC BY-NC-SA 3.0", OnlineLogic.licenseLabel("http://creativecommons.org/licenses/by-nc-sa/3.0/"))
        assertEquals("CC0", OnlineLogic.licenseLabel("https://creativecommons.org/publicdomain/zero/1.0/"))
        assertNull(OnlineLogic.licenseLabel(null))
    }

    @Test fun lengthsAndTrackNumbers() {
        assertEquals(3_723_000L, OnlineLogic.parseLength("1:02:03"))
        assertEquals(0L, OnlineLogic.parseLength("abc"))
        assertEquals(3, OnlineLogic.trackNumber("03/10"))
        assertEquals(0, OnlineLogic.trackNumber(""))
    }

    private val radio = """
        [
          {"stationuuid":"s1","name":"Kameme FM","url":"http://x","url_resolved":"https://stream.example/kameme.aac","favicon":"https://example/fav.png",
           "tags":"talk,kikuyu","country":"Kenya","countrycode":"KE","codec":"AAC","bitrate":64,"hls":0,"lastcheckok":1,"homepage":"https://kameme.example"},
          {"stationuuid":"s2","name":"Broken","url_resolved":"http://dead","lastcheckok":0},
          {"stationuuid":"s3","name":"HLS Jazz","url_resolved":"https://hls.example/live/playlist.m3u8","favicon":"","codec":"UNKNOWN","bitrate":0,"hls":1,"lastcheckok":1},
          {"stationuuid":"s4","name":"Kameme FM","url_resolved":"https://stream.example/kameme.aac","lastcheckok":1}
        ]
    """.trimIndent()

    @Test fun radioStationsSkipBrokenAndDuplicates() {
        val s = OnlineLogic.parseRadioStations(radio)
        assertEquals(listOf("s1", "s3"), s.map { it.id })
        assertTrue(s.all { it.isLive && !it.canDownload })
        assertEquals("Kenya · AAC 64 kbps", s[0].artist)
        assertEquals("talk", s[0].genre)
        assertFalse(s[0].hls)
        assertTrue(s[1].hls)
        assertNull(s[1].artworkUrl)
        assertEquals("Internet radio", s[1].artist)
    }

    @Test fun radioTags() {
        val t = OnlineLogic.parseRadioTags("""[{"name":"pop","stationcount":5000},{"name":"","stationcount":1}]""")
        assertEquals(1, t.size)
        assertEquals("pop", t[0].name)
    }

    @Test fun safeFileNames() {
        assertEquals("AC_DC - Back_In.mp3", OnlineLogic.safeFileName("AC/DC - Back:In.mp3"))
        assertEquals("track", OnlineLogic.safeFileName("..."))
    }
}
