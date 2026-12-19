package com.russoviller.cryogenic.assistant.providers

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.russoviller.cryogenic.assistant.AiMessage
import com.russoviller.cryogenic.assistant.AiProvider
import com.russoviller.cryogenic.assistant.AssistantException
import com.russoviller.cryogenic.assistant.DeviceHardware
import com.russoviller.cryogenic.assistant.LocalModel
import com.russoviller.cryogenic.assistant.LocalModels
import com.russoviller.cryogenic.assistant.ProviderKind
import com.russoviller.cryogenic.assistant.ProviderState
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * IA no próprio Android com o LiteRT-LM do Google (Gemma 4 / Qwen 3, formato .litertlm).
 * Roda na CPU (não disputa a GPU com o 3D da personagem) numa única thread de fundo.
 * O motor fica carregado enquanto a sala está aberta; cada resposta usa uma conversa nova com o histórico.
 */
class OnDeviceProvider(private val context: Context) : AiProvider {
    override val id = "on_device"
    override val displayName = "IA no aparelho"
    override val kind = ProviderKind.LOCAL

    private val lock = Mutex()
    private var engine: Engine? = null
    private var loadedModel: LocalModel? = null
    @Volatile private var conversation: Conversation? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.IO.limitedParallelism(1)

    private val hw by lazy { DeviceHardware.detect(context) }

    /** Modelo escolhido à mão (null = automático). */
    var preferred: LocalModel? = null

    fun modelToUse(): LocalModel? = preferred?.takeIf { it.isInstalled(context) } ?: LocalModels.bestInstalled(context, hw)

    private val supported: Boolean by lazy {
        //o LiteRT-LM só tem biblioteca nativa para arm64
        hw.is64Bit && android.os.Build.SUPPORTED_64_BIT_ABIS.any { it == "arm64-v8a" }
    }

    override suspend fun state(): ProviderState = withContext(Dispatchers.IO) {
        if (!supported) return@withContext ProviderState.Unavailable("A IA no aparelho precisa de um celular arm64 (64 bits).")
        val model = modelToUse()
        if (model != null) ProviderState.Ready(model.label)
        else LocalModels.recommended(hw).let { ProviderState.NeedsModel(it.label, it.sizeBytes) }
    }

    private fun ensureEngine(model: LocalModel): Engine {
        engine?.let { if (loadedModel == model) return it }
        release()
        Logger.info("OnDeviceAI", "Loading ${model.fileName} (${hw.summary()})")
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        val e = Engine(
            EngineConfig(
                modelPath = model.file(context).absolutePath,
                backend = Backend.CPU(threads),
                cacheDir = context.cacheDir.absolutePath
            )
        )
        e.initialize()
        engine = e; loadedModel = model
        return e
    }

    override suspend fun reply(history: List<AiMessage>, onPartial: (String) -> Unit): String = lock.withLock {
        withContext(worker) {
            val model = modelToUse() ?: throw AssistantException("Nenhum modelo local baixado ainda.")
            val llm = try { ensureEngine(model) } catch (t: Throwable) {
                release()
                throw AssistantException("Não foi possível carregar o modelo local (${t.message ?: t.javaClass.simpleName}).", t)
            }
            val system = history.firstOrNull { it.role == AiMessage.Role.SYSTEM }?.text.orEmpty()
            val turns = history.filter { it.role != AiMessage.Role.SYSTEM }.takeLast(12)
            val last = turns.lastOrNull { it.role == AiMessage.Role.USER } ?: throw AssistantException("Mensagem vazia.")
            val before = turns.dropLast(if (turns.lastOrNull() === last) 1 else 0).map {
                if (it.role == AiMessage.Role.USER) Message.user(it.text) else Message.model(it.text)
            }
            val conv = llm.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(system),
                    initialMessages = before,
                    samplerConfig = SamplerConfig(40, 0.95, 0.8, 0),
                    thinkingConfig = ThinkingConfig(false)
                )
            )
            conversation = conv
            try {
                val sb = StringBuilder()
                conv.sendMessageAsync(last.text).collect { msg ->
                    val chunk = msg.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                    if (chunk.isEmpty()) return@collect
                    //alguns modelos mandam o texto inteiro a cada pedaço, outros só o pedaço novo
                    if (sb.isNotEmpty() && chunk.startsWith(sb)) { sb.setLength(0); sb.append(chunk) } else sb.append(chunk)
                    onPartial(clean(sb.toString()))
                }
                clean(sb.toString())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                throw AssistantException("A IA local falhou: ${t.message ?: t.javaClass.simpleName}", t)
            } finally {
                conversation = null
                runCatching { conv.close() }
            }
        }
    }

    /** Tira raciocínio escondido e marcas de fim de turno que alguns modelos deixam no texto. */
    private fun clean(t: String) = t
        .replace(Regex("(?s)<think>.*?(</think>|$)"), "")
        .replace("<end_of_turn>", "").replace("<|im_end|>", "").replace("<|endoftext|>", "")
        .trim()

    override fun cancel() { runCatching { conversation?.cancelProcess() } }

    override fun release() {
        runCatching { engine?.close() }
        engine = null; loadedModel = null
    }

    /** Libera o modelo só depois que a geração em andamento terminar (fechar no meio derruba o app). */
    suspend fun releaseSafely() {
        cancel()
        lock.withLock { withContext(worker) { release() } }
    }
}
