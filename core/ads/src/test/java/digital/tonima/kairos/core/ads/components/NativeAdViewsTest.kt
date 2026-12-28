package digital.tonima.kairos.core.ads.components

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.ads.MediaContent
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NativeAdViewsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val style =
        NativeAdStyle(
            background = Color.WHITE,
            title = Color.BLACK,
            body = Color.DKGRAY,
            accent = Color.BLUE,
            onAccent = Color.WHITE,
        )

    @Test
    fun `create configures wrap-content layout params and clipping on NativeAdView`() {
        val adView = NativeAdViews.create(context, style, "Ad")

        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, adView.layoutParams.width)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, adView.layoutParams.height)
        assertTrue(adView.clipChildren)
        assertTrue(adView.clipToPadding)
    }

    @Test
    fun `applyMediaContentLayout collapses mediaView height and hides it when mediaContent has no media`() {
        val adView = NativeAdViews.create(context, style, "Ad")
        val mediaContent =
            mockk<MediaContent> {
                every { hasVideoContent() } returns false
                every { mainImage } returns null
            }

        val hasMedia = NativeAdViews.applyMediaContentLayout(adView.mediaView!!, mediaContent, context)

        val mediaView = adView.mediaView!!
        assertFalse(hasMedia)
        assertEquals(View.GONE, mediaView.visibility)
        assertEquals(0, (mediaView.layoutParams as LinearLayout.LayoutParams).height)
    }

    @Test
    fun `applyMediaContentLayout shows mediaView when mediaContent has mainImage`() {
        val adView = NativeAdViews.create(context, style, "Ad")
        val mediaContent =
            mockk<MediaContent> {
                every { hasVideoContent() } returns false
                every { mainImage } returns ColorDrawable(Color.RED)
            }

        val hasMedia = NativeAdViews.applyMediaContentLayout(adView.mediaView!!, mediaContent, context)

        val mediaView = adView.mediaView!!
        assertTrue(hasMedia)
        assertEquals(View.VISIBLE, mediaView.visibility)
    }
}
