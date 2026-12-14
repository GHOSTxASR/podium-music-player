package app.podium.player.service

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.podium.core.model.SourceId
import app.podium.sources.api.PlayableMedia
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The queue's request for a song's bytes, as the resolver opens it (D-111). */
@RunWith(AndroidJUnit4::class)
class StreamCacheKeyTest {
    private val queued = DataSpec.Builder().setUri(Uri.parse("podium://queue/u1")).setPosition(4096).build()

    private fun media(cacheable: Boolean, uri: String = "https://rr1.googlevideo.com/videoplayback?itag=251&clen=3000000&expire=1") = PlayableMedia(
        uri = uri,
        headers = mapOf("User-Agent" to "test"),
        sourceId = SourceId("ytmusic"),
        cacheKey = "ytmusic|aaaaaaaaaa1|251|3000000",
        cacheable = cacheable,
    )

    @Test
    fun `a whole file the source vouches for is kept under the song, whatever its address`() {
        val first = QueueMediaItems.streamSpec(queued, media(cacheable = true))
        val refreshed = QueueMediaItems.streamSpec(queued, media(cacheable = true, uri = "https://rr7.googlevideo.com/videoplayback?itag=251&clen=3000000&expire=2"))
        assertEquals("ytmusic|aaaaaaaaaa1|251|3000000", first.key)
        assertEquals(first.key, refreshed.key)
        assertEquals("rr1.googlevideo.com", first.uri.host)
        assertEquals(4096, first.position, "where the player asked from")
        assertEquals("test", first.httpRequestHeaders["User-Agent"])
    }

    @Test
    fun `anything else is never cached`() {
        assertNull(QueueMediaItems.streamSpec(queued, media(cacheable = false)).key)
    }
}
