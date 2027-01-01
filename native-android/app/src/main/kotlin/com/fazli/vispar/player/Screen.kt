package com.fazli.vispar.player

import android.content.Context
import android.graphics.Color
import android.os.Looper
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.fazli.vispar.R
import kotlinx.coroutines.flow.MutableStateFlow

/** The picture, fitted into the page, and over it the subtitles that the page does not draw itself. */
@OptIn(UnstableApi::class)
class Screen(context: Context) : FrameLayout(context) {
    /** Android puts it on the screen by itself, without a way through the app: less work, and all of its colours. */
    val picture = SurfaceView(context)
    val subtitles = SubtitleView(context)

    /** Of the film, width by height. 0 until it is known. */
    val ratio = MutableStateFlow(0f)

    private val frame = AspectRatioFrameLayout(context)

    /** Until the first picture, or the place would show what lies behind. */
    private val curtain = View(context)

    init {
        val all = { LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER) }
        frame.addView(picture, all())
        addView(frame, all())
        curtain.setBackgroundColor(Color.BLACK)
        addView(curtain, all())
        subtitles.setStyle(
            CaptionStyleCompat(Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, ResourcesCompat.getFont(context, R.font.arad_semibold)),
        )
        addView(subtitles, all())
    }

    fun shape(size: VideoSize) {
        if (size.width == 0 || size.height == 0) return
        ratio.value = size.width * size.pixelWidthHeightRatio / size.height
        frame.setAspectRatio(ratio.value)
    }

    fun uncover() {
        curtain.visibility = GONE
    }

    /** contain, cover or fill */
    fun fit(fit: String) {
        frame.resizeMode = when (fit) {
            "cover" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            "fill" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
    }
}

/** The decoders of the device, and subtitles that can come later or earlier. */
@OptIn(UnstableApi::class)
class Renderers(context: Context) : DefaultRenderersFactory(context) {
    /** Read by the thread that plays. */
    @Volatile
    var subtitleDelayUs = 0L

    init {
        // When the best decoder of the device fails, the next one is asked.
        setEnableDecoderFallback(true)
    }

    override fun buildTextRenderers(context: Context, output: TextOutput, outputLooper: Looper, extensionRendererMode: Int, out: ArrayList<Renderer>) {
        val own = ArrayList<Renderer>()
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, own)
        own.mapTo(out) {
            object : ForwardingRenderer(it) {
                override fun render(positionUs: Long, elapsedRealtimeUs: Long) = super.render(positionUs - subtitleDelayUs, elapsedRealtimeUs)

                // Late subtitles must not hold up the end of the film.
                override fun isEnded() = subtitleDelayUs > 0 || super.isEnded()
            }
        }
    }
}
