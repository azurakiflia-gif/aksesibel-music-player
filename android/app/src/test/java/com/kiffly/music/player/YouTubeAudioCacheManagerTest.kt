package com.kiffly.music.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeAudioCacheManagerTest {

    @Test
    fun defaultClientProfiles_includesFallbackChainInPriorityOrder() {
        val profiles = YouTubeAudioCacheManager.defaultClientProfiles()
        assertEquals(listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID"), profiles.map { it.name })
        assertTrue(profiles.all { it.userAgent.isNotBlank() && it.clientId.isNotBlank() })
    }

    @Test
    fun orderClientProfiles_promotesLastWorkingClientFirst() {
        val ordered = YouTubeAudioCacheManager.orderClientProfiles("IOS")
        assertEquals(listOf("IOS", "VISIONOS", "ANDROID_VR", "ANDROID"), ordered.map { it.name })

        val unknown = YouTubeAudioCacheManager.orderClientProfiles("UNKNOWN")
        assertEquals(listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID"), unknown.map { it.name })
    }

    @Test
    fun buildRangeUrl_handlesQueryAndBareUrls() {
        assertEquals(
            "https://example.com/videoplayback?expire=1&range=0-63",
            YouTubeAudioCacheManager.buildRangeUrl("https://example.com/videoplayback?expire=1", 0L, 63L)
        )
        assertEquals(
            "https://example.com/videoplayback?range=100-200",
            YouTubeAudioCacheManager.buildRangeUrl("https://example.com/videoplayback", 100L, 200L)
        )
    }

    @Test
    fun isProbeHttpSuccess_rejects403AndEmptyResponses() {
        assertTrue(YouTubeAudioCacheManager.isProbeHttpSuccess(200, 16))
        assertTrue(YouTubeAudioCacheManager.isProbeHttpSuccess(206, 1))
        assertFalse(YouTubeAudioCacheManager.isProbeHttpSuccess(200, 0))
        assertFalse(YouTubeAudioCacheManager.isProbeHttpSuccess(403, 64))
        assertFalse(YouTubeAudioCacheManager.isProbeHttpSuccess(401, 64))
    }

    @Test
    fun parseResolvedStreams_carriesClientUserAgentAndPrioritizesItags() {
        val json = """
            {
              "playabilityStatus": { "status": "OK" },
              "streamingData": {
                "adaptiveFormats": [
                  { "itag": 140, "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "url": "https://cdn/140", "contentLength": "200000" },
                  { "itag": 251, "mimeType": "audio/webm; codecs=\"opus\"", "url": "https://cdn/251", "contentLength": "190000" },
                  { "itag": 18, "mimeType": "video/mp4; codecs=\"avc1.42001E\"", "height": 360, "url": "https://cdn/18", "contentLength": "900000" }
                ]
              }
            }
        """.trimIndent()

        val parsed = YouTubeAudioCacheManager.parseResolvedStreamsFromPlayerJson(
            body = json,
            userAgent = "TestUA/1.0",
            clientName = "IOS"
        )
        assertNotNull(parsed)
        assertEquals("https://cdn/140", parsed!!.audioHigh?.url)
        assertEquals("https://cdn/251", parsed.audioStudioCache?.url)
        assertEquals("IOS", parsed.audioHigh?.clientName)
        assertEquals("TestUA/1.0", parsed.audioHigh?.userAgent)
        assertEquals(1, parsed.videoTracks.size)
    }

    @Test
    fun parseResolvedStreams_returnsNullForNonOkOrProgressiveFallback() {
        val blockedJson = """{ "playabilityStatus": { "status": "LOGIN_REQUIRED" } }"""
        assertNull(YouTubeAudioCacheManager.parseResolvedStreamsFromPlayerJson(blockedJson, "UA", "ANDROID_VR"))

        val progOnlyJson = """
            {
              "playabilityStatus": { "status": "OK" },
              "streamingData": {
                "formats": [
                  { "itag": 18, "mimeType": "video/mp4; codecs=\"avc1.42001E\"", "height": 360, "url": "https://cdn/prog18", "contentLength": "800000" }
                ]
              }
            }
        """.trimIndent()
        val parsed = YouTubeAudioCacheManager.parseResolvedStreamsFromPlayerJson(progOnlyJson, "UA", "ANDROID")
        assertNotNull(parsed)
        assertEquals("https://cdn/prog18", parsed!!.audioHigh?.url)
    }
}
