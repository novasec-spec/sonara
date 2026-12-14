package com.novasec.sonara.auto

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Decodes a song into what the speech model wants: 16 kHz, mono, floats. On the way it cuts deep
 * bass (below about 120 Hz), which carries drums and bass lines but no words. That is a light
 * "voice focus", not real vocal separation.
 */
object AudioDecoder {
    const val RATE = 16_000

    class Failed(message: String) : Exception(message)

    fun decode(context: Context, uri: Uri, maxMs: Long, onProgress: (Float) -> Unit, cancelled: () -> Boolean): FloatArray {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(context, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw Failed("no audio track")
            val fmt = ex.getTrackFormat(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME)!!
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durUs > maxMs * 1000) throw Failed("too long")
            ex.selectTrack(track)
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()

            var rate = fmt.getIntOr(MediaFormat.KEY_SAMPLE_RATE, 44_100)
            var channels = fmt.getIntOr(MediaFormat.KEY_CHANNEL_COUNT, 2)
            var float = false
            val out = FloatSink((maxMs / 1000 * RATE).toInt().coerceAtMost(RATE * 60 * 25))
            var chain = Chain(rate)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var lastReport = 0L
            while (!outputDone) {
                if (cancelled()) throw InterruptedException()
                if (!inputDone) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = c.getInputBuffer(i)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = c.outputFormat
                        rate = f.getIntOr(MediaFormat.KEY_SAMPLE_RATE, rate)
                        channels = f.getIntOr(MediaFormat.KEY_CHANNEL_COUNT, channels).coerceAtLeast(1)
                        float = Build.VERSION.SDK_INT >= 24 && f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        chain = Chain(rate)
                    }
                    o >= 0 -> {
                        val buf = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        if (float) {
                            val fb = buf.asFloatBuffer()
                            val frames = fb.remaining() / channels
                            for (k in 0 until frames) {
                                var sum = 0f
                                for (ch in 0 until channels) sum += fb.get()
                                chain.push(sum / channels, out)
                            }
                        } else {
                            val sb = buf.asShortBuffer()
                            val frames = sb.remaining() / channels
                            for (k in 0 until frames) {
                                var sum = 0
                                for (ch in 0 until channels) sum += sb.get().toInt()
                                chain.push(sum / (channels * 32768f), out)
                            }
                        }
                        c.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        if (out.size.toLong() * 1000 / RATE > maxMs) throw Failed("too long")
                        if (durUs > 0 && info.presentationTimeUs - lastReport > 2_000_000) {
                            lastReport = info.presentationTimeUs
                            onProgress((info.presentationTimeUs.toFloat() / durUs).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            val pcm = out.toArray()
            if (pcm.isEmpty()) throw Failed("no audio")
            // Bring quiet songs up to a sensible level (the model copes either way, this just helps).
            var peak = 0f
            for (v in pcm) peak = maxOf(peak, abs(v))
            if (peak in 0.0001f..0.9f) { val g = 0.9f / peak; for (k in pcm.indices) pcm[k] *= g }
            return pcm
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { ex.release() }
        }
    }

    private fun MediaFormat.getIntOr(key: String, def: Int) = if (containsKey(key)) getInteger(key) else def

    /** Growable float array. */
    private class FloatSink(initial: Int) {
        private var a = FloatArray(initial.coerceAtLeast(RATE))
        var size = 0
            private set
        fun add(v: Float) {
            if (size == a.size) a = a.copyOf(a.size * 2)
            a[size++] = v
        }
        fun toArray(): FloatArray = a.copyOf(size)
    }

    /** Biquad filter (RBJ cookbook). */
    private class Biquad(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        fun run(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
        companion object {
            fun lowPass(rate: Int, hz: Double, q: Double = 0.707): Biquad {
                val w = 2 * PI * hz / rate; val alpha = sin(w) / (2 * q); val cw = cos(w); val a0 = 1 + alpha
                return Biquad((1 - cw) / 2 / a0, (1 - cw) / a0, (1 - cw) / 2 / a0, -2 * cw / a0, (1 - alpha) / a0)
            }
            fun highPass(rate: Int, hz: Double, q: Double = 0.707): Biquad {
                val w = 2 * PI * hz / rate; val alpha = sin(w) / (2 * q); val cw = cos(w); val a0 = 1 + alpha
                return Biquad((1 + cw) / 2 / a0, -(1 + cw) / a0, (1 + cw) / 2 / a0, -2 * cw / a0, (1 - alpha) / a0)
            }
        }
    }

    /** High-pass (voice focus), low-pass (so resampling doesn't alias), then resample to 16 kHz. */
    private class Chain(private val rate: Int) {
        private val hp = Biquad.highPass(rate, 120.0)
        private val lp1 = if (rate > RATE) Biquad.lowPass(rate, 7_200.0) else null
        private val lp2 = if (rate > RATE) Biquad.lowPass(rate, 7_200.0) else null
        private val step = rate.toDouble() / RATE // input samples per output sample
        private var nextOut = 0.0
        private var index = -1L
        private var prev = 0f

        fun push(x: Float, sink: FloatSink) {
            var v = hp.run(x.toDouble())
            if (lp1 != null) v = lp2!!.run(lp1.run(v))
            val cur = v.toFloat()
            index++
            if (index == 0L) { prev = cur; if (nextOut <= 0.0) { sink.add(cur); nextOut += step }; return }
            while (nextOut <= index) {
                val f = (nextOut - (index - 1)).toFloat()
                sink.add(prev + (cur - prev) * f)
                nextOut += step
            }
            prev = cur
        }
    }
}
