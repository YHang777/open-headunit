package com.andrerinas.openheadunit.decoder.video

import com.andrerinas.openheadunit.utils.Settings

/** Shared by decoder startup and transport credits; availability always belongs to the stream codec. */
object VideoDecoderBackendPolicy {
    fun useBundled(
        codec: VideoDecoder.CodecType,
        forceSoftware: Boolean,
        softwareDecoder: Settings.SoftwareVideoDecoder,
        available: (VideoDecoder.CodecType) -> Boolean = { FfmpegVideoDecoder.isAvailable(it) },
    ): Boolean = forceSoftware &&
        softwareDecoder == Settings.SoftwareVideoDecoder.BUNDLED_FFMPEG && available(codec)

    /** [short] keeps less video on its way, which is delay on a unit that cannot keep up. */
    fun videoAckWindow(wireless: Boolean, bundled: Boolean, short: Boolean = false): Int = when {
        short -> 6
        bundled -> if (wireless) 6 else 8
        else -> if (wireless) 12 else 16
    }
}
