package com.russoviller.cryogenic.assistant.providers

import com.russoviller.cryogenic.assistant.AiMessage
import com.russoviller.cryogenic.assistant.AiProvider
import com.russoviller.cryogenic.assistant.AssistantException
import com.russoviller.cryogenic.assistant.DeviceHardware
import com.russoviller.cryogenic.assistant.ProviderKind
import com.russoviller.cryogenic.assistant.ProviderState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

private fun AiMessage.Role.api() = when (this) {
    AiMessage.Role.SYSTEM -> "system"; AiMessage.Role.USER -> "user"; AiMessage.Role.ASSISTANT -> "assistant"
}

private fun messagesJson(history: List<AiMessage>) = JSONArray().apply {
    history.forEach { put(JSONObject().put("role", it.role.api()).put("content", it.text)) }
}

private fun open(url: String, method: String, connectMs: Int, readMs: Int, headers: Map<String, String> = emptyMap()) =
    (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = connectMs
        readTimeout = readMs
        setRequestProperty("Content-Type", "application/json")
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }

/**
 * Ollama: no PC (Windows) roda nativo; no Android funciona se a pessoa tiver o Ollama rodando
 * (Termux) ou apontar para um PC da mesma rede. O endereço é configurável.
 */
class OllamaProvider(
    private val endpoint: () -> String,
    private val hardware: () -> DeviceHardware
) : AiProvider {
    override val id = "ollama"
    override val displayName = "Ollama"
    override val kind = ProviderKind.LOCAL

    /** Modelo escolhido à mão (vazio = automático). */
    var preferredModel: String = ""
    @Volatile private var active: HttpURLConnection? = null

    private fun base() = endpoint().trim().trimEnd('/').ifBlank { DEFAULT_ENDPOINT }

    /** Modelos instalados no Ollama (vazio se ele não estiver rodando). */
    suspend fun installedModels(): List<Pair<String, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            val c = open("${base()}/api/tags", "GET", 1500, 3000)
            try {
                if (c.responseCode != 200) return@runCatching emptyList()
                val arr = JSONObject(c.inputStream.bufferedReader().use(BufferedReader::readText)).optJSONArray("models") ?: JSONArray()
                (0 until arr.length()).map { arr.getJSONObject(it).let { m -> m.optString("name") to m.optLong("size") } }
            } finally { c.disconnect() }
        }.getOrDefault(emptyList())
    }

    /** Sugestão de modelo do Ollama para o tamanho do aparelho/PC. */
    fun suggested(): String = when (hardware().tier) {
        DeviceHardware.Tier.HIGH -> "qwen2.5:3b"
        DeviceHardware.Tier.MID -> "qwen2.5:1.5b"
        DeviceHardware.Tier.LOW -> "qwen2.5:0.5b"
    }

    private suspend fun pick(): String? {
        val models = installedModels().map { it.first }
        if (models.isEmpty()) return null
        if (preferredModel.isNotBlank() && preferredModel in models) return preferredModel
        //o sugerido, se estiver instalado; senão o menor (mais rápido) que existir
        return models.firstOrNull { it == suggested() } ?: installedModels().minByOrNull { it.second }?.first
    }

    override suspend fun state(): ProviderState {
        val running = withContext(Dispatchers.IO) {
            runCatching { open("${base()}/api/version", "GET", 1200, 2000).let { c -> try { c.responseCode == 200 } finally { c.disconnect() } } }.getOrDefault(false)
        }
        if (!running) return ProviderState.Unavailable("Ollama não encontrado em ${base()}")
        val m = pick() ?: return ProviderState.NeedsModel(suggested(), 0)
        return ProviderState.Ready(m)
    }

    /** Baixa um modelo no Ollama (/api/pull), com progresso. Só com autorização da pessoa. */
    suspend fun pull(model: String, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val c = open("${base()}/api/pull", "POST", 5000, 0)
        active = c
        try {
            c.doOutput = true
            c.outputStream.use { it.write(JSONObject().put("model", model).put("stream", true).toString().toByteArray()) }
            if (c.responseCode != 200) throw AssistantException("O Ollama recusou o download (HTTP ${c.responseCode}).")
            c.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    coroutineContext.ensureActive()
                    val o = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    o.optString("error").takeIf { it.isNotBlank() }?.let { throw AssistantException("Ollama: $it") }
                    val total = o.optLong("total"); val done = o.optLong("completed")
                    if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                }
            }
            onProgress(1f)
        } finally { active = null; c.disconnect() }
    }

    override suspend fun reply(history: List<AiMessage>, onPartial: (String) -> Unit): String = withContext(Dispatchers.IO) {
        val model = pick() ?: throw AssistantException("Nenhum modelo instalado no Ollama.")
        val c = open("${base()}/api/chat", "POST", 3000, 120_000)
        active = c
        try {
            c.doOutput = true
            val body = JSONObject().put("model", model).put("stream", true).put("messages", messagesJson(history))
                .put("options", JSONObject().put("temperature", 0.7).put("num_predict", 220))
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) throw AssistantException("O Ollama respondeu HTTP ${c.responseCode}.")
            val sb = StringBuilder()
            c.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    coroutineContext.ensureActive()
                    val o = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    o.optJSONObject("message")?.optString("content")?.let { if (it.isNotEmpty()) { sb.append(it); onPartial(sb.toString()) } }
                    if (o.optBoolean("done")) break
                }
            }
            sb.toString().trim()
        } catch (e: AssistantException) { throw e } catch (e: Exception) {
            throw AssistantException("Falha ao falar com o Ollama (${e.message ?: e.javaClass.simpleName}).", e)
        } finally { active = null; c.disconnect() }
    }

    override fun cancel() { runCatching { active?.disconnect() } }

    companion object { const val DEFAULT_ENDPOINT = "http://127.0.0.1:11434" }
}

/**
 * IA na nuvem: qualquer serviço compatível com a API de chat da OpenAI (OpenAI, Groq, OpenRouter,
 * DeepSeek...). A chave é da própria pessoa e fica só no aparelho dela; nada vem embutido no app.
 */
class CloudProvider(
    private val baseUrl: () -> String,
    private val apiKey: () -> String,
    private val model: () -> String
) : AiProvider {
    override val id = "cloud"
    override val displayName = "Nuvem"
    override val kind = ProviderKind.CLOUD
    @Volatile private var active: HttpURLConnection? = null

    override suspend fun state(): ProviderState = when {
        apiKey().isBlank() || baseUrl().isBlank() -> ProviderState.Unavailable("Configure o serviço e a chave da IA na nuvem.")
        model().isBlank() -> ProviderState.Unavailable("Informe o modelo da IA na nuvem.")
        else -> ProviderState.Ready(model())
    }

    override suspend fun reply(history: List<AiMessage>, onPartial: (String) -> Unit): String = withContext(Dispatchers.IO) {
        try {
            request(history, onPartial, simple = false)
        } catch (e: RetrySimple) {
            //modelos de raciocínio (GPT-5, etc.) recusam temperature/max_tokens: tenta de novo sem eles
            request(history, onPartial, simple = true)
        }
    }

    private class RetrySimple : Exception()

    private suspend fun request(history: List<AiMessage>, onPartial: (String) -> Unit, simple: Boolean): String {
        val url = baseUrl().trim().trimEnd('/') + "/chat/completions"
        if (!url.startsWith("https://")) throw AssistantException("Use um endereço https:// para a IA na nuvem.")
        val c = open(url, "POST", 15_000, 120_000, mapOf("Authorization" to "Bearer ${apiKey().trim()}", "Accept" to "text/event-stream"))
        active = c
        try {
            c.doOutput = true
            val body = JSONObject().put("model", model().trim()).put("stream", true).put("messages", messagesJson(history))
            if (!simple) body.put("max_tokens", 700).put("temperature", 0.75)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) {
                val err = runCatching { c.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                val msg = runCatching { JSONObject(err).optJSONObject("error")?.optString("message") }.getOrNull()
                if (!simple && code == 400 && (err.contains("temperature") || err.contains("max_tokens") || err.contains("max_completion_tokens"))) throw RetrySimple()
                throw AssistantException(when (code) {
                    401, 403 -> "Chave da IA na nuvem recusada."
                    402 -> "Os créditos da IA na nuvem acabaram."
                    404 -> "Modelo da IA na nuvem não encontrado (${model().trim()})."
                    429 -> "Limite da IA na nuvem atingido; tente daqui a pouco."
                    else -> "A IA na nuvem respondeu HTTP $code${msg?.let { ": $it" } ?: ""}."
                })
            }
            val sb = StringBuilder()
            c.inputStream.bufferedReader().useLines { lines ->
                for (raw in lines) {
                    coroutineContext.ensureActive()
                    val line = raw.trim()
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val delta = runCatching {
                        JSONObject(data).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")?.optString("content")
                    }.getOrNull()
                    if (!delta.isNullOrEmpty() && delta != "null") { sb.append(delta); onPartial(sb.toString()) }
                }
            }
            return sb.toString().replace(Regex("(?s)<think>.*?(</think>|$)"), "").trim()
        } catch (e: AssistantException) { throw e } catch (e: RetrySimple) { throw e } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            throw AssistantException("Sem conexão com a IA na nuvem (${e.message ?: e.javaClass.simpleName}).", e)
        } finally { active = null; c.disconnect() }
    }

    override fun cancel() { runCatching { active?.disconnect() } }
}
