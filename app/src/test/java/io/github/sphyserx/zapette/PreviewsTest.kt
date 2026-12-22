package io.github.sphyserx.zapette

import android.widget.ImageView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreviewsTest {
    private val url = "https://images.example/programme.jpg"
    private val view = ImageView(RuntimeEnvironment.getApplication())

    private fun show() {
        Previews.into(view, url)
        drain(Previews::class.java, threads = 3)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun aPictureThatFailedIsAskedForAgain() {
        FakeNetwork.answer { throw IOException("unreachable") }
        show()
        show()
        assertEquals(2, FakeNetwork.requests.size)
    }
}
