package com.russoviller.cryogenic.assistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.russoviller.cryogenic.assistant.LocalModels
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.sqrt

/**
 * Voz da Hyoka.
 *
 * - Principal: voz neural offline (Kokoro via sherpa-onnx), bem menos robótica.
 *   O modelo (~142 MB) só é baixado depois da pessoa autorizar.
 * - Reserva: a voz do Android (TextToSpeech), quando a neural não está baixada ou falha.
 *
 * Idioma: aparelho/launcher em português → fala português (voz feminina pt-BR);
 * qualquer outro idioma → inglês (voz feminina en-US).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HyokaVoice(
    private val app: Context,
    private val scope: CoroutineScope,
    private val onSpeaking: (Boolean) -> Unit,
    /** Voz da nuvem configurada (null = não usar). */
    private val cloud: () -> CloudVoiceConfig? = { null },
    /** Avisa a tela quando a voz da nuvem falha (a fala continua com a voz do aparelho). */
    private val onCloudError: (String) -> Unit = {}
) {

    companion object {
        private const val TAG = "HyokaVoice"
        private const val REPO = "https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/main/"
        private const val MODEL = "model.int8.onnx"
        private const val VOICES = "voices.bin"
        private const val MODEL_BYTES = 114_202_993L
        private const val VOICES_BYTES = 28_200_960L
        const val TOTAL_BYTES = MODEL_BYTES + VOICES_BYTES
        /** Arquivos pequenos (fonemas do espeak-ng, tokens, léxico inglês) vêm dentro do APK. */
        private const val ASSET_DIR = "companion/kokoro"
        private const val ASSET_VERSION = "1"
        /**
         * Voz fofa e doce: mistura dos estilos do Kokoro v1.0, gravada no lugar de vozes masculinas
         * que não são usadas (o arquivo original fica intacto).
         * - português: 60% pf_dora + 40% jf_tebukuro → vai no lugar de pm_santa (44)
         * - inglês:    60% af_heart + 40% jf_alpha   → vai no lugar de am_santa (19)
         * Testado: fala entendida por um reconhecedor de voz (Whisper) nas duas línguas.
         */
        private val MIXES = listOf(44 to listOf(42 to 0.6f, 40 to 0.4f), 19 to listOf(3 to 0.6f, 37 to 0.4f))
        private const val SID_PT = 44
        private const val SID_EN = 19
        private const val HYOKA_VOICES = "voices_hyoka_v1.bin"
        private const val STYLE_FLOATS = 510 * 256
        /**
         * Tom mais agudo e fofo (~300-320 Hz), sem chegar a voz de "esquilo":
         * gera mais devagar e toca mais rápido, então a velocidade da fala continua a mesma.
         */
        private const val PITCH = 1.32f
        /** Um "quadro" do envelope da boca: 1/30 s a 24 kHz. */

        fun isPortuguese(context: Context): Boolean =
            context.resources.configuration.locales[0].language.equals("pt", ignoreCase = true)

        fun dir(context: Context) = File(context.filesDir, "hyoka_voice")
        fun installed(context: Context): Boolean {
            val d = dir(context)
            return File(d, MODEL).length() == MODEL_BYTES && File(d, VOICES).length() == VOICES_BYTES
        }

        /** Baixa o modelo da voz (só depois da autorização). */
        suspend fun download(context: Context, onProgress: (Float) -> Unit) {
            val d = dir(context)
            val total = TOTAL_BYTES.toFloat()
            if (File(d, MODEL).length() != MODEL_BYTES) {
                LocalModels.downloadFile(context, REPO + MODEL, File(d, MODEL), MODEL_BYTES) { p -> onProgress(p * MODEL_BYTES / total) }
            }
            if (File(d, VOICES).length() != VOICES_BYTES) {
                LocalModels.downloadFile(context, REPO + VOICES, File(d, VOICES), VOICES_BYTES) { p -> onProgress((MODEL_BYTES + p * VOICES_BYTES) / total) }
            }
            onProgress(1f)
        }

        fun delete(context: Context) { dir(context).deleteRecursively() }

        /** Cria (uma vez) a tabela de vozes com as vozes da Hyoka misturadas. */
        private fun hyokaVoices(d: File): File {
            val out = File(d, HYOKA_VOICES)
            if (out.length() == VOICES_BYTES) return out
            val buf = java.nio.ByteBuffer.wrap(File(d, VOICES).readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val f = buf.asFloatBuffer()
            for ((slot, mix) in MIXES) {
                val v = FloatArray(STYLE_FLOATS)
                for ((src, w) in mix) for (i in 0 until STYLE_FLOATS) v[i] += w * f.get(src * STYLE_FLOATS + i)
                for (i in 0 until STYLE_FLOATS) f.put(slot * STYLE_FLOATS + i, v[i])
            }
            val tmp = File(d, "$HYOKA_VOICES.tmp")
            tmp.writeBytes(buf.array())
            if (!tmp.renameTo(out)) throw java.io.IOException("cannot save $HYOKA_VOICES")
            return out
        }
    }

    val portuguese get() = isPortuguese(app)

    // ------------------- voz neural -------------------
    private val synthDispatcher = Dispatchers.IO.limitedParallelism(1)
    private var kokoro: OfflineTts? = null
    private var kokoroLang: Boolean? = null
    private var kokoroFailed = false
    private var job: Job? = null
    private var textQueue: Channel<String>? = null
    private var androidStream = false
    @Volatile private var track: AudioTrack? = null
    /** Envelope (0..1) do áudio que está tocando, por quadro de 1/30 s. */
    @Volatile private var envelope = FloatArray(0)
    @Volatile private var envLen = 0
    @Volatile private var neuralPlaying = false

    // ------------------- reserva: voz do Android -------------------
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pending: String? = null
    @Volatile private var androidSpeaking = false
    private val pendingAndroid = java.util.concurrent.atomic.AtomicInteger(0)

    val neuralAvailable get() = !kokoroFailed && installed(app)
    @Volatile private var envHop = 800

    /**
     * Abertura da boca agora (0..1). -1 = não dá para saber (voz do Android): a boca é animada sozinha.
     */
    fun level(): Float {
        if (androidSpeaking) return -1f
        val t = track ?: return 0f
        if (!neuralPlaying) return 0f
        val head = runCatching { t.playbackHeadPosition }.getOrDefault(0)
        val i = head / envHop
        val env = envelope
        return if (i in 0 until envLen.coerceAtMost(env.size)) env[i] else 0f
    }

    /** Fala um texto inteiro de uma vez (ex.: a apresentação). */
    fun speak(text: String) {
        startStream()
        enqueue(text)
        finishStream()
    }

    /**
     * Fala enquanto a resposta ainda está sendo escrita: abra com [startStream], mande os
     * pedaços prontos com [enqueue] (cada um começa a ser gerado na hora) e feche com [finishStream].
     */
    fun startStream() {
        stop()
        val c = cloud()?.takeIf { it.usable }
        if (c != null || neuralAvailable) startPipeline(c) else androidStream = true
    }

    fun enqueue(text: String) {
        val clean = cleanup(text)
        if (clean.isBlank()) return
        val q = textQueue
        if (q != null) { if (firstEnqueue == 0L) firstEnqueue = System.currentTimeMillis(); q.trySend(spokenForm(clean)) } else speakAndroid(clean)
    }

    //pronúncia: em português o espeak lê "Minecraft" errado
    private fun spokenForm(clean: String) = if (portuguese) clean.replace(Regex("(?i)minecraft"), "Maincráft") else clean

    // ------------------- áudio preparado (apresentação) -------------------
    private class Prepared(val text: String, val chunks: Channel<Pair<FloatArray, Int>>, val pending: StringBuilder, val job: Job)
    private var prepared: Prepared? = null

    /** Começa a gerar o áudio de um texto agora, para tocar depois sem espera (ex.: a apresentação). */
    fun prepare(text: String) {
        if (prepared?.text == text) return
        prepared?.job?.cancel(); prepared = null
        val c = cloud()?.takeIf { it.usable }
        if (c == null && !neuralAvailable) { ensureAndroidTts(); return }
        val clean = cleanup(text)
        if (clean.isBlank()) return
        val texts = Channel<String>(1).apply { trySend(spokenForm(clean)); close() }
        //sem limite: a geração adianta tudo enquanto ela ainda está sentada
        val out = Channel<Pair<FloatArray, Int>>(Channel.UNLIMITED)
        val pending = StringBuilder()
        val j = scope.launch(synthDispatcher) { synthesizeInto(texts, out, c, portuguese, pending) }
        prepared = Prepared(text, out, pending, j)
    }

    /** Toca o que [prepare] gerou (ou fala normalmente se não houver nada preparado para esse texto). */
    fun speakPrepared(text: String) {
        val p = prepared?.takeIf { it.text == text && !it.job.isCancelled }
        prepared = null
        if (p == null) { speak(text); return }
        stop()
        job = scope.launch(Dispatchers.Default) {
            try { playQueue(p.chunks, p.pending) } finally { p.job.cancel() }
        }
    }

    /** Tempo médio entre mandar o 1º pedaço de texto e o som começar (para a voz entrar na hora certa). */
    fun audioLatencyMs(): Long = latencyEma.toLong()
    @Volatile private var latencyEma = 450.0
    @Volatile private var firstEnqueue = 0L

    fun finishStream() { textQueue?.close(); androidStream = false }

    fun stop() {
        textQueue?.close(); textQueue = null
        firstEnqueue = 0L
        job?.cancel(); job = null
        track?.let { t -> runCatching { t.pause(); t.flush(); t.stop() }; runCatching { t.release() } }
        track = null
        neuralPlaying = false
        envLen = 0
        tts?.stop()
        pendingAndroid.set(0)
        androidSpeaking = false
        onSpeaking(false)
    }

    fun warmUp() {
        if (neuralAvailable) scope.launch(synthDispatcher) { runCatching { ensureKokoro() } }
        else ensureAndroidTts()
    }

    fun release() {
        prepared?.job?.cancel(); prepared = null
        stop()
        val k = kokoro; kokoro = null; kokoroLang = null
        if (k != null) scope.launch(synthDispatcher) { runCatching { k.release() } }
        tts?.shutdown(); tts = null; ttsReady = false
    }

    // ---------------------------------------------------------------------------------------------

    private fun cleanup(text: String): String = text
        .replace(Regex("[*_#`>~|\\[\\]]"), "")
        .replace(Regex("[\\p{So}\\p{Cn}\\x{1F000}-\\x{1FFFF}]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    /** Frases curtas: a primeira começa a tocar enquanto a próxima é gerada. */
    private fun sentences(text: String): List<String> {
        val out = mutableListOf<String>()
        for (s in text.split(Regex("(?<=[.!?…])\\s+"))) {
            var rest = s.trim()
            while (rest.length > 220) {
                val cut = rest.lastIndexOf(',', 220).takeIf { it > 60 } ?: rest.lastIndexOf(' ', 220).takeIf { it > 60 } ?: 220
                out += rest.substring(0, cut + 1).trim(); rest = rest.substring(cut + 1).trim()
            }
            if (rest.isNotEmpty()) out += rest
        }
        return out
    }

    private fun copyAssets(target: File) {
        val marker = File(target, ".assets_v$ASSET_VERSION")
        if (marker.exists()) return
        File(target, "espeak-ng-data").deleteRecursively()
        fun copy(path: String, out: File) {
            val children = app.assets.list(path).orEmpty()
            if (children.isEmpty()) {
                out.parentFile?.mkdirs()
                app.assets.open(path).use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            } else {
                out.mkdirs()
                children.forEach { copy("$path/$it", File(out, it)) }
            }
        }
        copy(ASSET_DIR, target)
        marker.createNewFile()
    }

    /** Roda só no synthDispatcher. */
    private fun ensureKokoro(): OfflineTts? {
        val pt = portuguese
        kokoro?.let { if (kokoroLang == pt) return it; runCatching { it.release() }; kokoro = null }
        if (kokoroFailed || !installed(app)) return null
        return try {
            val d = dir(app)
            copyAssets(d)
            val cfg = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = File(d, MODEL).path,
                        voices = hyokaVoices(d).path,
                        tokens = File(d, "tokens.txt").path,
                        dataDir = File(d, "espeak-ng-data").path,
                        lexicon = if (pt) "" else File(d, "lexicon-us-en.txt").path,
                        lang = if (pt) "pt-br" else "en-us",
                        dictDir = "",
                        lengthScale = 1.0f
                    ),
                    numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
                    debug = false,
                    provider = "cpu"
                ),
                maxNumSentences = 1
            )
            val started = System.currentTimeMillis()
            OfflineTts(assetManager = null, config = cfg).also {
                kokoro = it; kokoroLang = pt
                Logger.info(TAG, "Kokoro ready (${if (pt) "pt-br" else "en-us"}) in ${System.currentTimeMillis() - started} ms")
            }
        } catch (t: Throwable) {
            Logger.warning(TAG, "Kokoro failed, using Android TTS", t)
            kokoroFailed = true
            null
        }
    }

    /** Gera e toca frase por frase: voz da nuvem (se configurada), senão a voz neural do aparelho. */
    private fun startPipeline(cloudCfg: CloudVoiceConfig?) {
        val pt = portuguese
        val texts = Channel<String>(Channel.UNLIMITED)
        textQueue = texts
        val queue = Channel<Pair<FloatArray, Int>>(capacity = 3)
        val pending = StringBuilder()
        job = scope.launch(Dispatchers.Default) {
            val producer = launch(synthDispatcher) { synthesizeInto(texts, queue, cloudCfg, pt, pending) }
            try { playQueue(queue, pending) } finally { producer.cancel() }
        }
    }

    /** Roda no synthDispatcher: transforma cada texto em áudio e fecha [out] no fim. */
    private suspend fun synthesizeInto(
        texts: ReceiveChannel<String>,
        out: SendChannel<Pair<FloatArray, Int>>,
        cloudCfg: CloudVoiceConfig?,
        pt: Boolean,
        pending: StringBuilder
    ) {
        val sid = if (pt) SID_PT else SID_EN
        var useCloud = cloudCfg != null
        try {
            for (piece in texts) {
                for (p in sentences(piece)) {
                    if (!kotlin.coroutines.coroutineContext.isActive) break
                    var chunk: Pair<FloatArray, Int>? = null
                    if (useCloud && cloudCfg != null) {
                        chunk = try {
                            //a nuvem recebe o texto original (as vozes de lá leem "Minecraft" certo)
                            CloudTts.synthesize(cloudCfg, p.replace("Maincráft", "Minecraft"), pt)
                        } catch (t: Throwable) {
                            if (t is kotlinx.coroutines.CancellationException) throw t
                            Logger.warning(TAG, "Cloud voice failed, using device voice", t)
                            useCloud = false
                            scope.launch(Dispatchers.Main) { onCloudError(t.message ?: t.javaClass.simpleName) }
                            null
                        }
                    }
                    if (chunk == null) {
                        val k = ensureKokoro()
                        if (k == null) {
                            //sem voz neural: o resto vai para a voz do Android
                            synchronized(pending) { pending.append(p).append(' ') }
                            continue
                        }
                        val audio = k.generate(text = p, sid = sid, speed = 1.0f / PITCH)
                        chunk = audio.samples to (audio.sampleRate * PITCH).toInt()
                    }
                    if (chunk.first.isNotEmpty()) out.send(chunk)
                }
            }
        } catch (t: Throwable) {
            if (t !is kotlinx.coroutines.CancellationException) Logger.warning(TAG, "Synthesis failed", t)
        } finally { out.close() }
    }

    /** Toca os pedaços de áudio na ordem; no fim fala com a voz do Android o que não deu para gerar. */
    private suspend fun playQueue(queue: ReceiveChannel<Pair<FloatArray, Int>>, pending: StringBuilder) = coroutineScope {
        var t: AudioTrack? = null
        var rate = 0
        var written = 0L
        try {
            for ((samples, r) in queue) {
                if (t == null) {
                    rate = r
                    t = newTrack(rate)
                    track = t
                    envHop = (rate / 30).coerceAtLeast(1)
                    envelope = FloatArray(0); envLen = 0
                    t.play()
                    neuralPlaying = true
                    onSpeaking(true)
                    val sent = firstEnqueue
                    if (sent > 0L) {
                        val lat = (System.currentTimeMillis() - sent).toDouble().coerceIn(50.0, 3000.0)
                        latencyEma = latencyEma * 0.6 + lat * 0.4
                        firstEnqueue = 0L
                    }
                }
                val chunk = if (r == rate) samples else resample(samples, r, rate)
                appendEnvelope(chunk)
                var off = 0
                while (off < chunk.size && isActive) {
                    val n = t.write(chunk, off, chunk.size - off, AudioTrack.WRITE_BLOCKING)
                    if (n <= 0) break
                    off += n
                }
                written += chunk.size
            }
            if (t != null) while (isActive && t.playbackHeadPosition < written) delay(40)
            val rest = synchronized(pending) { pending.toString().trim() }
            if (isActive && rest.isNotEmpty()) scope.launch(Dispatchers.Main) { speakAndroid(rest) }
        } finally {
            neuralPlaying = false
            if (track === t) track = null
            t?.let { runCatching { it.stop() }; runCatching { it.release() } }
            onSpeaking(false)
        }
    }

    private fun resample(x: FloatArray, from: Int, to: Int): FloatArray {
        if (x.isEmpty() || from == to) return x
        val n = (x.size.toLong() * to / from).toInt().coerceAtLeast(1)
        val out = FloatArray(n)
        val step = from.toDouble() / to
        for (i in 0 until n) {
            val p = i * step; val a = p.toInt().coerceAtMost(x.size - 1); val b = (a + 1).coerceAtMost(x.size - 1)
            val f = (p - a).toFloat(); out[i] = x[a] * (1 - f) + x[b] * f
        }
        return out
    }

    private fun newTrack(rate: Int): AudioTrack {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(min, rate / 5 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun appendEnvelope(samples: FloatArray) {
        val hop = envHop
        val frames = (samples.size + hop - 1) / hop
        var env = envelope
        if (env.size < envLen + frames) env = env.copyOf((envLen + frames) * 2)
        for (f in 0 until frames) {
            var sum = 0.0
            val a = f * hop; val b = minOf(samples.size, a + hop)
            for (i in a until b) sum += samples[i] * samples[i]
            val rms = sqrt(sum / maxOf(1, b - a)).toFloat()
            //boca mais sensível: abre bem nas sílabas e fecha nas pausas
            env[envLen + f] = ((rms - 0.010f) * 10f).coerceIn(0f, 1f)
        }
        envelope = env
        envLen += frames
    }

    // ------------------- voz do Android -------------------
    private fun ensureAndroidTts() {
        if (tts != null) return
        tts = TextToSpeech(app) { st ->
            ttsReady = st == TextToSpeech.SUCCESS
            tts?.let { t ->
                val pt = portuguese
                val loc = if (pt) Locale("pt", "BR") else Locale.US
                t.language = loc
                runCatching {
                    val voices = t.voices.orEmpty().filter {
                        it.locale.language == loc.language && (it.locale.country == loc.country || it.locale.country.isBlank())
                    }
                    fun female(v: android.speech.tts.Voice): Boolean {
                        val n = v.name.lowercase()
                        return "female" in n || "smtf" in n || "#f" in n || "-afs-" in n || "-pte-" in n || "-tpf-" in n || "-sfg-" in n || "-iob-" in n
                    }
                    (voices.firstOrNull { female(it) && !it.isNetworkConnectionRequired }
                        ?: voices.firstOrNull { female(it) }
                        ?: voices.firstOrNull { !it.isNetworkConnectionRequired })?.let { t.voice = it }
                }
                //tom natural: subir muito o tom deixa a voz robótica
                t.setPitch(1.06f)
                t.setSpeechRate(1.0f)
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { androidSpeaking = true; onSpeaking(true) }
                    override fun onDone(utteranceId: String?) { if (pendingAndroid.decrementAndGet() <= 0) { androidSpeaking = false; onSpeaking(false) } }
                    @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) { onDone(utteranceId) }
                })
                pending?.let { p -> pending = null; t.speak(p, TextToSpeech.QUEUE_FLUSH, null, "cryo-${System.nanoTime()}") }
            }
        }
    }

    private fun speakAndroid(text: String) {
        ensureAndroidTts()
        val t = tts ?: return
        //pedaços da mesma resposta entram na fila; uma resposta nova começa do zero
        val mode = if (androidStream && pendingAndroid.get() > 0) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        if (mode == TextToSpeech.QUEUE_FLUSH) pendingAndroid.set(0)
        pendingAndroid.incrementAndGet()
        if (ttsReady) t.speak(text, mode, null, "cryo-${System.nanoTime()}") else pending = (pending?.let { "$it " } ?: "") + text
    }
}
