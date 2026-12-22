package com.kiffly.music.data.remote

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeAuthAndParserTest {

    @Test
    fun extractCookieValue_parsesValidCookieHeader() {
        val cookie = "VISITOR_INFO1_LIVE=abc; SAPISID=my_sapisid/123; __Secure-3PAPISID=sec3p_456; PREF=hl=id"
        assertEquals("my_sapisid/123", YouTubeAuthUtils.extractCookieValue(cookie, "SAPISID"))
        assertEquals("sec3p_456", YouTubeAuthUtils.extractCookieValue(cookie, "__Secure-3PAPISID"))
        assertEquals("hl=id", YouTubeAuthUtils.extractCookieValue(cookie, "PREF"))
        assertNull(YouTubeAuthUtils.extractCookieValue(cookie, "MISSING"))
    }

    @Test
    fun hasRequiredYouTubeAuthCookies_detectsSignedInSession() {
        assertFalse(YouTubeAuthUtils.hasRequiredYouTubeAuthCookies(""))
        assertFalse(YouTubeAuthUtils.hasRequiredYouTubeAuthCookies("VISITOR_INFO1_LIVE=xyz; PREF=hl=id"))
        assertTrue(YouTubeAuthUtils.hasRequiredYouTubeAuthCookies("SAPISID=abc123; SID=sid123"))
        assertTrue(YouTubeAuthUtils.hasRequiredYouTubeAuthCookies("__Secure-3PAPISID=abc123"))
        assertTrue(YouTubeAuthUtils.hasRequiredYouTubeAuthCookies("__Secure-1PAPISID=abc123"))
    }

    @Test
    fun buildAuthorizationHeader_producesExpectedDeterministicSapiSidHash() {
        val cookie = "SAPISID=test_sid; __Secure-1PAPISID=one_p; __Secure-3PAPISID=three_p"
        val ts = 1700000000L
        val origin = "https://www.youtube.com"
        val header = YouTubeAuthUtils.buildAuthorizationHeader(cookie, origin, ts)
        assertNotNull(header)

        val expectedBase = YouTubeAuthUtils.sha1Hex("$ts test_sid $origin")
        val expected1p = YouTubeAuthUtils.sha1Hex("$ts one_p $origin")
        val expected3p = YouTubeAuthUtils.sha1Hex("$ts three_p $origin")
        assertEquals(
            "SAPISIDHASH ${ts}_$expectedBase SAPISID1PHASH ${ts}_$expected1p SAPISID3PHASH ${ts}_$expected3p",
            header
        )
    }

    @Test
    fun mergeCookieHeaders_mergesAndDeduplicatesKeys() {
        val merged = YouTubeAuthUtils.mergeCookieHeaders(
            "A=1; B=old",
            null,
            "B=new; C=3"
        )
        assertEquals("1", YouTubeAuthUtils.extractCookieValue(merged, "A"))
        assertEquals("new", YouTubeAuthUtils.extractCookieValue(merged, "B"))
        assertEquals("3", YouTubeAuthUtils.extractCookieValue(merged, "C"))
    }

    @Test
    fun normalizePlaylistId_andPrivacyHelpers_workCorrectly() {
        assertEquals("PL123456", YouTubeAuthUtils.normalizePlaylistId("VLPL123456"))
        assertEquals("WL", YouTubeAuthUtils.normalizePlaylistId("VLWL"))
        assertEquals("PLabc", YouTubeAuthUtils.normalizePlaylistId("PLabc"))

        assertEquals("PUBLIC", YouTubeAuthUtils.sanitizePrivacyStatus("Publik"))
        assertEquals("UNLISTED", YouTubeAuthUtils.sanitizePrivacyStatus("Tidak publik"))
        assertEquals("PRIVATE", YouTubeAuthUtils.sanitizePrivacyStatus("unknown"))
        assertEquals("Publik", YouTubeAuthUtils.privacyStatusLabel("PUBLIC"))
        assertEquals("Tidak Publik", YouTubeAuthUtils.privacyStatusLabel("UNLISTED"))
        assertEquals("Pribadi", YouTubeAuthUtils.privacyStatusLabel("PRIVATE"))
    }

    @Test
    fun parseInnertubeConfig_extractsKeyVersionVisitorAndAuthUser() {
        val html = """
            <script>
            ytcfg.set({"INNERTUBE_API_KEY":"AIzaTestKey123","INNERTUBE_CLIENT_VERSION":"2.20261201.01.00","VISITOR_DATA":"Cgt123","SESSION_INDEX":"1","DELEGATED_SESSION_ID":"999999"});
            </script>
        """.trimIndent()
        val cfg = YouTubeAccountService.parseInnertubeConfig(html)
        assertEquals("AIzaTestKey123", cfg.apiKey)
        assertEquals("2.20261201.01.00", cfg.clientVersion)
        assertEquals("Cgt123", cfg.visitorData)
        assertEquals("1", cfg.authUser)
        assertEquals("999999", cfg.delegatedSessionId)
    }

    @Test
    fun parseAccountProfileJson_extractsActiveAccountHeader() {
        val raw = """
            {
              "actions": [{
                "openPopupAction": {
                  "popup": {
                    "multiPageMenuRenderer": {
                      "header": {
                        "activeAccountHeaderRenderer": {
                          "accountName": { "simpleText": "Budi Santoso" },
                          "channelHandle": { "simpleText": "@budisantoso" },
                          "email": { "simpleText": "budi@example.com" },
                          "accountPhoto": {
                            "thumbnails": [
                              { "url": "https://example.com/small.jpg", "width": 44 },
                              { "url": "https://example.com/large.jpg", "width": 176 }
                            ]
                          }
                        }
                      }
                    }
                  }
                }
              }]
            }
        """.trimIndent()
        @Suppress("DEPRECATION")
        val json = JsonParser().parse(raw).asJsonObject
        val profile = YouTubeAccountService.parseAccountProfileJson(json)
        assertNotNull(profile)
        assertEquals("Budi Santoso", profile!!.name)
        assertEquals("@budisantoso", profile.handle)
        assertEquals("budi@example.com", profile.email)
        assertEquals("https://example.com/large.jpg", profile.avatarUrl)
    }

    @Test
    fun parseVideoFeedJson_parsesVideosAndSkipsShortsAndCapturesContinuation() {
        val raw = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "richGridRenderer": {
                          "contents": [
                            {
                              "richItemRenderer": {
                                "content": {
                                  "videoRenderer": {
                                    "videoId": "dQw4w9WgXcQ",
                                    "title": { "runs": [{ "text": "Lagu Rekomendasi Satu" }] },
                                    "ownerText": { "runs": [{ "text": "Artis Satu" }] },
                                    "lengthText": { "simpleText": "3:45" }
                                  }
                                }
                              }
                            },
                            {
                              "richItemRenderer": {
                                "content": {
                                  "shortsLockupViewModel": { "entityId": "short-1" }
                                }
                              }
                            },
                            {
                              "richItemRenderer": {
                                "content": {
                                  "lockupViewModel": {
                                    "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                                    "contentId": "abcDEF12345",
                                    "metadata": {
                                      "lockupMetadataViewModel": {
                                        "title": { "content": "Video Rekomendasi Dua" },
                                        "metadata": {
                                          "contentMetadataViewModel": {
                                            "metadataRows": [{
                                              "metadataParts": [{ "text": { "content": "Channel Dua" } }]
                                            }]
                                          }
                                        }
                                      }
                                    },
                                    "contentImage": {
                                      "thumbnailViewModel": {
                                        "overlays": [{
                                          "thumbnailBottomOverlayViewModel": {
                                            "badges": [{
                                              "thumbnailBadgeViewModel": { "text": "4:20" }
                                            }]
                                          }
                                        }]
                                      }
                                    }
                                  }
                                }
                              }
                            },
                            {
                              "continuationItemRenderer": {
                                "continuationEndpoint": {
                                  "continuationCommand": { "token": "next_page_token_1" }
                                }
                              }
                            }
                          ]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()
        @Suppress("DEPRECATION")
        val json = JsonParser().parse(raw).asJsonObject
        val page = YouTubeAccountService.parseVideoFeedJson(json, apiKey = "KEY1", isPersonalized = true)
        assertEquals(2, page.songs.size)
        assertEquals("dQw4w9WgXcQ", page.songs[0].id)
        assertEquals("Lagu Rekomendasi Satu", page.songs[0].title)
        assertEquals("Artis Satu", page.songs[0].artist)
        assertEquals("3:45", page.songs[0].duration)
        assertEquals("abcDEF12345", page.songs[1].id)
        assertEquals("Video Rekomendasi Dua", page.songs[1].title)
        assertEquals("Channel Dua", page.songs[1].artist)
        assertEquals("4:20", page.songs[1].duration)
        assertEquals("next_page_token_1", page.nextContinuationToken)
        assertTrue(page.isPersonalized)
    }

    @Test
    fun parsePlaylistsJson_supportsLockupAndLegacyAndSortsSystemFirst() {
        val raw = """
            {
              "items": [
                {
                  "lockupViewModel": {
                    "contentType": "LOCKUP_CONTENT_TYPE_PLAYLIST",
                    "contentId": "PLcustom123",
                    "metadata": {
                      "lockupMetadataViewModel": {
                        "title": { "content": "Musik Kerja" },
                        "metadata": {
                          "contentMetadataViewModel": {
                            "metadataRows": [
                              { "metadataParts": [{ "text": { "content": "Publik" } }, { "text": { "content": "15 video" } }] }
                            ]
                          }
                        }
                      }
                    },
                    "contentImage": {
                      "collectionThumbnailViewModel": {
                        "primaryThumbnail": {
                          "thumbnailViewModel": {
                            "image": {
                              "sources": [{ "url": "https://i.ytimg.com/vi/abc/hqdefault.jpg", "width": 480 }]
                            }
                          }
                        }
                      }
                    }
                  }
                },
                {
                  "gridPlaylistRenderer": {
                    "playlistId": "LL",
                    "title": { "simpleText": "Video yang Disukai" },
                    "videoCountText": { "simpleText": "42 video" }
                  }
                },
                {
                  "gridPlaylistRenderer": {
                    "playlistId": "WL",
                    "title": { "simpleText": "Tonton Nanti" },
                    "videoCountText": { "simpleText": "8 video" }
                  }
                }
              ]
            }
        """.trimIndent()
        @Suppress("DEPRECATION")
        val json = JsonParser().parse(raw).asJsonObject
        val list = YouTubeAccountService.parsePlaylistsJson(json)
        assertEquals(3, list.size)
        assertEquals("WL", list[0].id)
        assertTrue(list[0].isSystemPlaylist)
        assertEquals("LL", list[1].id)
        assertTrue(list[1].isSystemPlaylist)
        assertEquals("PLcustom123", list[2].id)
        assertEquals("Musik Kerja", list[2].title)
        assertEquals("PUBLIC", list[2].privacyStatus)
        assertEquals(15, list[2].videoCount)
        assertEquals("https://i.ytimg.com/vi/abc/hqdefault.jpg", list[2].thumbnailUrl)
        assertTrue(list[2].isEditable)
    }

    @Test
    fun parsePlaylistDetailJson_extractsSetVideoIdAndMetadata() {
        val raw = """
            {
              "header": {
                "playlistHeaderRenderer": {
                  "title": { "simpleText": "Favorit Akustik" },
                  "privacy": "UNLISTED",
                  "ownerText": { "runs": [{ "text": "Budi Santoso" }] },
                  "isEditable": true
                }
              },
              "contents": {
                "playlistVideoListRenderer": {
                  "contents": [
                    {
                      "playlistVideoRenderer": {
                        "videoId": "vid11111111",
                        "setVideoId": "SET_ID_001",
                        "title": { "runs": [{ "text": "Akustik Santai" }] },
                        "shortBylineText": { "runs": [{ "text": "Musisi Indie" }] },
                        "lengthSeconds": "215"
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        @Suppress("DEPRECATION")
        val json = JsonParser().parse(raw).asJsonObject
        val detail = YouTubeAccountService.parsePlaylistDetailJson(json, playlistId = "VLPL999", apiKey = "KEY")
        assertEquals("PL999", detail.playlistId)
        assertEquals("Favorit Akustik", detail.title)
        assertEquals("UNLISTED", detail.privacyStatus)
        assertEquals("Budi Santoso", detail.author)
        assertTrue(detail.isEditable)
        assertEquals(1, detail.items.size)
        assertEquals("SET_ID_001", detail.items[0].setVideoId)
        assertEquals("vid11111111", detail.items[0].song.id)
        assertEquals("03:35", detail.items[0].song.duration)
    }

    @Test
    fun extractMusicChipContinuationToken_findsIndonesianAndEnglishMusicChips() {
        val rawId = """
            {
              "header": {
                "feedFilterChipBarRenderer": {
                  "contents": [
                    { "chipCloudChipRenderer": { "text": { "runs": [{ "text": "Semua" }] } } },
                    {
                      "chipCloudChipRenderer": {
                        "text": { "runs": [{ "text": "Musik" }] },
                        "navigationEndpoint": {
                          "continuationCommand": { "token": "chip_music_token_id" }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        @Suppress("DEPRECATION")
        val jsonId = JsonParser().parse(rawId).asJsonObject
        assertEquals("chip_music_token_id", YouTubeAccountService.extractMusicChipContinuationToken(jsonId))

        val rawEn = rawId.replace("\"Musik\"", "\"Music\"").replace("chip_music_token_id", "chip_music_token_en")
        @Suppress("DEPRECATION")
        val jsonEn = JsonParser().parse(rawEn).asJsonObject
        assertEquals("chip_music_token_en", YouTubeAccountService.extractMusicChipContinuationToken(jsonEn))
    }

    @Test
    fun parseMusicHomeJson_parsesResponsiveAndTwoRowWatchItemsAndSkipsNonWatchItems() {
        val raw = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "musicResponsiveListItemRenderer": {
                        "playlistItemData": { "videoId": "songAAA1111" },
                        "flexColumns": [
                          {
                            "musicResponsiveListItemFlexColumnRenderer": {
                              "text": { "runs": [{ "text": "Lagu Pop Terbaik" }] }
                            }
                          },
                          {
                            "musicResponsiveListItemFlexColumnRenderer": {
                              "text": {
                                "runs": [
                                  { "text": "Lagu" },
                                  { "text": " • " },
                                  { "text": "Penyanyi Hebat" },
                                  { "text": " • " },
                                  { "text": "3:42" }
                                ]
                              }
                            }
                          }
                        ]
                      }
                    },
                    {
                      "musicTwoRowItemRenderer": {
                        "title": { "runs": [{ "text": "Album Tanpa VideoId" }] },
                        "navigationEndpoint": {
                          "browseEndpoint": { "browseId": "MPREb_123" }
                        }
                      }
                    },
                    {
                      "musicTwoRowItemRenderer": {
                        "title": { "runs": [{ "text": "Video Musik Keren" }] },
                        "subtitle": { "runs": [{ "text": "Band Nusantara" }, { "text": " • " }, { "text": "1,2 jt ditonton" }] },
                        "navigationEndpoint": {
                          "watchEndpoint": { "videoId": "songBBB2222" }
                        },
                        "thumbnailRenderer": {
                          "musicThumbnailRenderer": {
                            "thumbnail": {
                              "thumbnails": [{ "url": "https://example.com/thumb.jpg", "width": 544 }]
                            }
                          }
                        }
                      }
                    }
                  ],
                  "continuations": [
                    { "nextContinuationData": { "continuation": "ytmusic_cont_token" } }
                  ]
                }
              }
            }
        """.trimIndent()
        @Suppress("DEPRECATION")
        val json = JsonParser().parse(raw).asJsonObject
        val page = YouTubeAccountService.parseMusicHomeJson(json, apiKey = "KEY_M")
        assertTrue(page.isPersonalized)
        assertTrue(page.isMusicOnly)
        assertEquals("youtube_music", page.feedSource)
        assertEquals("ytmusic_cont_token", page.nextContinuationToken)
        assertEquals(2, page.songs.size)
        assertEquals("songAAA1111", page.songs[0].id)
        assertEquals("Lagu Pop Terbaik", page.songs[0].title)
        assertEquals("Penyanyi Hebat", page.songs[0].artist)
        assertEquals("3:42", page.songs[0].duration)
        assertEquals("songBBB2222", page.songs[1].id)
        assertEquals("Video Musik Keren", page.songs[1].title)
        assertEquals("Band Nusantara", page.songs[1].artist)
        assertEquals("https://example.com/thumb.jpg", page.songs[1].thumbnailUrl)
    }
}
