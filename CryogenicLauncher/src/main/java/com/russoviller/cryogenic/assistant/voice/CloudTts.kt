package com.russoviller.cryogenic.assistant.voice

import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteOrder

/**
 * Vozes realistas na nuvem (a chave é da própria pessoa e fica só no aparelho; nada vem embutido no app).
 * Cada frase vira um MP3 que é decodificado para PCM e toca no mesmo caminho da voz do aparelho
 * (assim a boca da Hyoka continua mexendo com o volume da voz).
 */
enum class CloudVoiceProvider(
    val label: String,
    /** Voz sugerida (vazio = a pessoa escolhe no site). */
    val defaultVoice: String,
    val defaultModel: String,
    val keyUrl: String
) {
    /** Fish Audio: milhares de vozes de personagem (anime, pt-BR...). Tem plano grátis de desenvolvedor. */
    FISH("Fish Audio", "", "s3-pro-free", "https://fish.audio/app/api-keys/"),
    /** ElevenLabs: vozes muito naturais; "Elli" é jovem e fofa. Tem plano grátis. */
    ELEVENLABS("ElevenLabs", "MF3mGyEYCl7XYWbV9V6O", "eleven_multilingual_v2", "https://elevenlabs.io/app/settings/api-keys"),
    /** OpenAI: o modelo segue instruções de jeito de falar (doce, fofa). */
    OPENAI("OpenAI", "shimmer", "gpt-4o-mini-tts", "https://platform.openai.com/api-keys"),
    /** Pollinations: vozes ElevenLabs por uma chave grátis do pollinations.ai. */
    POLLINATIONS("Pollinations", "elli", "elevenlabs", "https://enter.pollinations.ai");
}

data class CloudVoiceConfig(val provider: CloudVoiceProvider, val key: String, val voice: String, val model: String) {
    val usable get() = key.isNotBlank()
}

object CloudTts {
    /** Jeito de falar pedido à OpenAI. */
    private fun instructions(portuguese: Boolean) = if (portuguese)
        "Fale em português do Brasil com voz de garota jovem de anime: doce, fofa, carinhosa e animada, com sorriso na voz, calma e natural."
    else
        "Speak with the voice of a young anime girl: sweet, cute, caring and cheerful, smiling while you talk, calm and natural."

    /** Aceita o ID puro ou o link da voz no site (fish.audio/m/<id>). */
    fun voiceIdFrom(input: String): String {
        val t = input.trim()
        Regex("fish\\.audio/(?:[a-z-]+/)?m/([0-9a-fA-F]{32})").find(t)?.let { return it.groupValues[1] }
        Regex("/([0-9a-fA-F]{32})/?$").find(t)?.let { return it.groupValues[1] }
        return t
    }

    /** Baixa o áudio de uma frase. Lança IOException com uma mensagem curta se falhar. */
    fun synthesize(cfg: CloudVoiceConfig, text: String, portuguese: Boolean): Pair<FloatArray, Int> {
        val voice = voiceIdFrom(cfg.voice.ifBlank { cfg.provider.defaultVoice })
        val model = cfg.model.ifBlank { cfg.provider.defaultModel }
        val (url, headers, body) = when (cfg.provider) {
            CloudVoiceProvider.FISH -> Triple(
                "https://api.fish.audio/v1/tts",
                mapOf("Authorization" to "Bearer ${cfg.key.trim()}", "model" to model),
                JSONObject().put("text", text).put("format", "mp3").put("mp3_bitrate", 128).put("latency", "balanced")
                    .apply { if (voice.isNotBlank()) put("reference_id", voice) }
            )
            CloudVoiceProvider.ELEVENLABS -> Triple(
                "https://api.elevenlabs.io/v1/text-to-speech/$voice?output_format=mp3_44100_128",
                mapOf("xi-api-key" to cfg.key.trim()),
                JSONObject().put("text", text).put("model_id", model)
                    .put("voice_settings", JSONObject().put("stability", 0.45).put("similarity_boost", 0.8).put("style", 0.35).put("use_speaker_boost", true))
            )
            CloudVoiceProvider.OPENAI -> Triple(
                "https://api.openai.com/v1/audio/speech",
                mapOf("Authorization" to "Bearer ${cfg.key.trim()}"),
                JSONObject().put("model", model).put("input", text).put("voice", voice).put("response_format", "mp3")
                    .apply { if (model.contains("tts") && !model.startsWith("tts-1")) put("instructions", instructions(portuguese)) }
            )
            CloudVoiceProvider.POLLINATIONS -> Triple(
                "https://gen.pollinations.ai/v1/audio/speech",
                mapOf("Authorization" to "Bearer ${cfg.key.trim()}"),
                JSONObject().put("model", model).put("input", text).put("voice", voice)
            )
        }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15_000
            c.readTimeout = 45_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Accept", "audio/mpeg")
            c.setRequestProperty("User-Agent", "CryogenicLauncher (Android; Hyoka)")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) {
                throw IOException(when (code) {
                    401, 403 -> "chave da voz recusada"
                    402 -> "créditos da voz acabaram"
                    429 -> "limite da voz atingido"
                    else -> "a voz na nuvem respondeu HTTP $code"
                })
            }
            val bytes = c.inputStream.use { it.readBytes() }
            if (bytes.size < 256) throw IOException("a voz na nuvem não mandou áudio")
            return decode(bytes)
        } finally {
            c.disconnect()
        }
    }

    /** MP3 (ou outro formato que o Android abra) → PCM float mono. */
    fun decode(bytes: ByteArray): Pair<FloatArray, Int> {
        val ex = MediaExtractor()
        ex.setDataSource(object : MediaDataSource() {
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                if (position >= bytes.size) return -1
                val n = minOf(size.toLong(), bytes.size - position).toInt()
                System.arraycopy(bytes, position.toInt(), buffer, offset, n)
                return n
            }
            override fun getSize(): Long = bytes.size.toLong()
            override fun close() {}
        })
        var codec: MediaCodec? = null
        try {
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw IOException("áudio da nuvem sem faixa de som")
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec = dec
            dec.configure(fmt, null, null, 0)
            dec.start()
            val out = FloatList()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val i = dec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = dec.getInputBuffer(i)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { dec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = dec.outputFormat
                        rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    o >= 0 -> {
                        val buf = dec.getOutputBuffer(o)!!
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val sb = buf.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val frames = sb.remaining() / channels.coerceAtLeast(1)
                        for (f in 0 until frames) {
                            var acc = 0f
                            for (ch in 0 until channels) acc += sb.get() / 32768f
                            out.add(acc / channels)
                        }
                        dec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            return out.toArray() to rate
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }
            ex.release()
        }
    }

    private class FloatList {
        private var a = FloatArray(1 shl 16)
        private var n = 0
        fun add(v: Float) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
        fun toArray() = a.copyOf(n)
    }
}
