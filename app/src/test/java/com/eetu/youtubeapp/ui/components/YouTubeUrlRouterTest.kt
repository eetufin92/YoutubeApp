package com.eetu.youtubeapp.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeUrlRouterTest {

    @Test
    fun watchUrlsAreDetectedAcrossYouTubeFormats() {
        assertTrue(YouTubeUrlRouter.isWatchUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(YouTubeUrlRouter.isWatchUrl("https://www.youtube.com/watch?v=abc123&t=42s"))
        assertTrue(YouTubeUrlRouter.isWatchUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertTrue(YouTubeUrlRouter.isWatchUrl("https://m.youtube.com/live/xyz?v=dQw4w9WgXcQ"))
    }

    @Test
    fun shortsAndBrowsePagesAreNotWatchUrls() {
        assertFalse(YouTubeUrlRouter.isWatchUrl("https://m.youtube.com/"))
        assertFalse(YouTubeUrlRouter.isWatchUrl("https://m.youtube.com/watch"))
        assertFalse(YouTubeUrlRouter.isWatchUrl("https://m.youtube.com/watch?v="))
        assertFalse(YouTubeUrlRouter.isWatchUrl("https://m.youtube.com/shorts/abc123"))
        assertFalse(YouTubeUrlRouter.isWatchUrl("https://m.youtube.com/shorts/abc123?v=abc123"))
        assertFalse(YouTubeUrlRouter.isWatchUrl("https://m.youtube.com/results?search_query=kotlin"))
        assertFalse(YouTubeUrlRouter.isWatchUrl("https://m.youtube.com/@GoogleDevelopers"))
        assertFalse(YouTubeUrlRouter.isWatchUrl("https://example.com/watch?v=123"))
        assertFalse(YouTubeUrlRouter.isWatchUrl(null))
    }

    @Test
    fun browseUrlsRouteCorrectly() {
        assertTrue(YouTubeUrlRouter.isBrowseUrl("https://m.youtube.com/"))
        assertTrue(YouTubeUrlRouter.isBrowseUrl("https://m.youtube.com"))
        assertTrue(YouTubeUrlRouter.isBrowseUrl("https://m.youtube.com/results?search_query=compose"))
        assertTrue(YouTubeUrlRouter.isBrowseUrl("https://m.youtube.com/@channelname"))
        assertTrue(YouTubeUrlRouter.isBrowseUrl("https://m.youtube.com/feed/subscriptions"))
        assertTrue(YouTubeUrlRouter.isBrowseUrl("https://m.youtube.com/shorts/abc123"))
        assertFalse(YouTubeUrlRouter.isBrowseUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))

        assertTrue(YouTubeUrlRouter.isHomeUrl("https://m.youtube.com/"))
        assertTrue(YouTubeUrlRouter.isHomeUrl("https://m.youtube.com"))
        assertTrue(YouTubeUrlRouter.isHomeUrl("https://m.youtube.com/index"))
        assertFalse(YouTubeUrlRouter.isHomeUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(YouTubeUrlRouter.isHomeUrl("https://m.youtube.com/results?search_query=compose"))
        assertFalse(YouTubeUrlRouter.isHomeUrl("https://m.youtube.com/feed/subscriptions"))
    }

    @Test
    fun accountAuthAndPostSwitchUrlsAreIdentifiedCorrectly() {
        assertTrue(YouTubeUrlRouter.isAccountAuthUrl("https://accounts.google.com/AccountChooser?service=youtube"))
        assertTrue(YouTubeUrlRouter.isAccountAuthUrl("https://m.youtube.com/#channel_switcher"))
        assertTrue(YouTubeUrlRouter.isAccountAuthUrl("https://accounts.youtube.com/accounts/SetSID?ssdc=1"))
        assertFalse(YouTubeUrlRouter.isAccountAuthUrl("https://m.youtube.com/select_site"))

        assertTrue(YouTubeUrlRouter.isPostSwitchLandingUrl("https://m.youtube.com/select_site"))
        assertTrue(YouTubeUrlRouter.isPostSwitchLandingUrl("https://m.youtube.com/account"))
        assertTrue(YouTubeUrlRouter.isPostSwitchLandingUrl("https://m.youtube.com/feed/you"))
        assertFalse(YouTubeUrlRouter.isPostSwitchLandingUrl("https://m.youtube.com/"))
        assertFalse(YouTubeUrlRouter.isPostSwitchLandingUrl("https://accounts.google.com/AccountChooser"))
    }
}
