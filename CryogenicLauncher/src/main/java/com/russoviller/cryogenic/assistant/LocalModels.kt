package com.russoviller.cryogenic.assistant

import android.content.Context
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * Modelos que rodam no próprio celular (formato .litertlm do LiteRT-LM do Google), do menor para o maior.
 * Gemma 4 (Google) e Qwen 3 (Alibaba): modelos novos, bem mais espertos que os antigos (Qwen 2.5/Phi-4),
 * de licença aberta e sem login para baixar.
 */
enum class LocalModel(
    val label: String,
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
    val minRamGb: Float,
    val tier: DeviceHardware.Tier,
    /** false = nunca escolhido sozinho (só se a pessoa baixar), por ser pesado demais */
    val autoPick: Boolean = true,
    /** RAM "de caixa" mostrada na tela (o Android informa menos que o anunciado: 12 GB aparecem como ~10,5-11) */
    val ramLabel: Int = minRamGb.toInt()
) {
    QWEN3_17B(
        "Qwen 3 1.7B (leve)",
        "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
        "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/main/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
        977_184_032L, 4f, DeviceHardware.Tier.LOW
    ),
    GEMMA4_E2B(
        "Gemma 4 E2B (esperta e rápida)",
        "gemma-4-E2B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
        2_481_831_936L, 6f, DeviceHardware.Tier.MID
    ),
    GEMMA4_E4B(
        "Gemma 4 E4B (a mais inteligente)",
        "gemma-4-E4B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
        3_486_040_064L, 10f, DeviceHardware.Tier.HIGH
    ),
    GEMMA4_12B(
        "Gemma 4 12B (Super Inteligente)",
        "gemma-4-12B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-12B-it-litert-lm/resolve/main/gemma-4-12B-it.litertlm",
        6_883_278_368L, 9.5f, DeviceHardware.Tier.HIGH, autoPick = false, ramLabel = 12
    );

    fun file(context: Context) = File(LocalModels.dir(context), fileName)
    fun isInstalled(context: Context) = file(context).let { it.isFile && it.length() == sizeBytes }
}

object LocalModels {
    private const val TAG = "LocalModels"

    fun dir(context: Context) = File(context.filesDir, "assistant/models").apply { mkdirs() }

    fun installed(context: Context) = LocalModel.entries.filter { it.isInstalled(context) }

    /** Apaga os modelos antigos (.task do MediaPipe, que não são mais usados) para liberar espaço. */
    fun cleanupLegacy(context: Context) {
        dir(context).listFiles()?.filter { it.name.endsWith(".task") || it.name.endsWith(".task.part") }?.forEach {
            Logger.info(TAG, "Removing legacy model ${it.name}")
            it.delete()
        }
    }

    /**
     * Escolha automática: o maior modelo que o aparelho aguenta (RAM e nota).
     * Se já houver um instalado que caiba, ele vem primeiro (sem baixar nada).
     */
    fun recommended(hw: DeviceHardware): LocalModel =
        LocalModel.entries.filter { it.autoPick && it.minRamGb <= hw.totalRamGb && it.tier.ordinal <= hw.tier.ordinal }
            .maxByOrNull { it.sizeBytes } ?: LocalModel.QWEN3_17B

    fun bestInstalled(context: Context, hw: DeviceHardware): LocalModel? =
        installed(context).filter { it.minRamGb <= hw.totalRamGb }.maxByOrNull { it.sizeBytes }

    /** Espaço livre na pasta dos modelos. */
    fun freeBytes(context: Context) = dir(context).usableSpace

    /**
     * Baixa o modelo (só depois da pessoa autorizar). Continua de onde parou se cair a conexão;
     * o arquivo só ganha o nome final quando termina inteiro.
     */
    suspend fun download(context: Context, model: LocalModel, onProgress: (Float) -> Unit) =
        downloadFile(context, model.url, model.file(context), model.sizeBytes, onProgress)

    /** Download genérico com retomada (.part) e verificação de tamanho; usado pelos modelos e pela voz. */
    suspend fun downloadFile(context: Context, sourceUrl: String, target: File, sizeBytes: Long, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        if (target.parentFile!!.usableSpace < sizeBytes - part.length() + 200_000_000L) {
            throw AssistantException("Espaço insuficiente: o modelo precisa de ${sizeBytes / 1_000_000} MB livres.")
        }
        var url = sourceUrl
        var conn: HttpURLConnection
        var redirects = 0
        while (true) {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "CryogenicLauncher (Android; assistant)")
                if (part.length() > 0) setRequestProperty("Range", "bytes=${part.length()}-")
            }
            val code = conn.responseCode
            if (code in 300..399 && redirects++ < 6) {
                url = URL(URL(url), conn.getHeaderField("Location")).toString(); conn.disconnect(); continue
            }
            if (code !in 200..299) { conn.disconnect(); throw AssistantException("Falha ao baixar o modelo (HTTP $code).") }
            break
        }
        try {
            val resume = conn.responseCode == 206
            if (!resume) part.delete()
            val total = sizeBytes.coerceAtLeast(1)
            var done = if (resume) part.length() else 0L
            var last = 0L
            conn.inputStream.use { input ->
                java.io.FileOutputStream(part, resume).use { out ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val r = input.read(buf); if (r < 0) break
                        out.write(buf, 0, r); done += r
                        val now = System.currentTimeMillis()
                        if (now - last > 150) { last = now; onProgress((done.toFloat() / total).coerceIn(0f, 0.999f)) }
                    }
                }
            }
            if (part.length() < sizeBytes * 0.98) throw IOException("download incompleto")
            if (!part.renameTo(target)) throw IOException("não foi possível salvar o modelo")
            onProgress(1f)
            Logger.info(TAG, "Downloaded: ${target.name} (${target.length()} bytes)")
        } finally {
            conn.disconnect()
        }
    }

    fun delete(context: Context, model: LocalModel) {
        model.file(context).delete()
        File(model.file(context).path + ".part").delete()
    }
}
