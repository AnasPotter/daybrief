package com.anas.secretary.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class VideoDlTest {
    @Test fun videoPostsAreVideoLinks() {
        listOf(
            "https://www.tiktok.com/@someone/video/7106594312292453675",
            "https://vm.tiktok.com/ZMabc123/",
            "https://www.youtube.com/watch?v=jNQXAC9IVRw",
            "https://youtu.be/jNQXAC9IVRw",
            "https://www.youtube.com/shorts/tPEE9ZwTmy0",
            "https://www.instagram.com/reel/abc123/",
            "https://x.com/someone/status/123",
            "https://www.twitch.tv/videos/123456",
            "https://clips.twitch.tv/SomeClip",
            "https://vimeo.com/76979871",
            "https://www.facebook.com/reel/123456",
            "https://fb.watch/abc123/",
            "https://www.dailymotion.com/video/x8abc",
        ).forEach { assertTrue(it, VideoDl.isVideoLink(it)) }
    }

    @Test fun listsAndLiveChannelsAreNot() {
        listOf(
            "https://www.tiktok.com/@someone",
            "https://www.twitch.tv/somechannel",
            "https://www.youtube.com/@someone",
            "https://www.instagram.com/someone/",
            "https://www.facebook.com/someone",
            "https://vimeo.com/someone",
            "https://www.pinterest.com/someone/",
            "https://example.com/video/1",
            null,
            "not a link",
        ).forEach { assertFalse(it.toString(), VideoDl.isVideoLink(it)) }
    }

    @Test fun lengthLabels() {
        assertEquals("0:01", VideoDl.length(900))
        assertEquals("0:24", VideoDl.length(24_000))
        assertEquals("10:35", VideoDl.length(635_000))
    }

    @Test fun reasonsPeopleUnderstand() {
        assertEquals("This video needs a login (private or age-restricted)", VideoDl.reason(Exception("ERROR: Sign in to confirm your age")))
        assertEquals("This video isn't available any more", VideoDl.reason(Exception("ERROR: Video unavailable")))
        assertEquals("Couldn't download this video", VideoDl.reason(Exception("something odd")))
    }

    @Test fun qualityCapsHeight() {
        assertEquals("res:720,vcodec:h264,acodec:aac", VideoDl.sort("720"))
        assertEquals("res:1080,vcodec:h264,acodec:aac", VideoDl.sort("1080"))
    }
}
