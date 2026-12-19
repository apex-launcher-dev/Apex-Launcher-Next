package com.russoviller.cryogenic.assistant

import kotlin.random.Random

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.russoviller.cryogenic.assistant.providers.CloudProvider
import com.russoviller.cryogenic.assistant.providers.OllamaProvider
import com.russoviller.cryogenic.assistant.providers.OnDeviceProvider
import com.russoviller.cryogenic.assistant.voice.CloudVoiceConfig
import com.russoviller.cryogenic.assistant.voice.CloudVoiceProvider
import com.russoviller.cryogenic.assistant.voice.HyokaVoice
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

/**
 * Cérebro da personagem: guarda a conversa, escolhe o provedor (automático, local ou nuvem),
 * cuida dos downloads de modelo (sempre com autorização) e fala as respostas.
 * Todo o trabalho pesado fica fora da thread principal; a tela só lê os estados.
 */
@SuppressLint("StaticFieldLeak")
object AssistantBrain {
    private const val TAG = "AssistantBrain"
    private const val PREFS = "cryo_assistant"

    /** Nome da personagem. */
    var name by mutableStateOf("Hyoka")

    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // ------------------- estado que a tela lê -------------------
    val messages = mutableStateListOf<AiMessage>()
    var streaming by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var mode by mutableStateOf(AiMode.AUTO); private set
    var status by mutableStateOf("…"); private set
    var activeProvider by mutableStateOf<String?>(null); private set
    var hardware by mutableStateOf<DeviceHardware?>(null); private set
    var voiceOn by mutableStateOf(true); private set
    var speaking by mutableStateOf(false); private set
    /** Pedido de autorização para baixar um modelo (a tela mostra o diálogo). */
    var downloadOffer by mutableStateOf<DownloadOffer?>(null)
    var downloadProgress by mutableStateOf<Float?>(null); private set
    /** Aviso com o passo a passo da voz realista na nuvem (Fish Audio etc.). */
    var voiceTip by mutableStateOf(false)
    private var voiceTipAfterOffer = false
    private var setupTipsShown = false
    var lastError by mutableStateOf<String?>(null)

    sealed interface DownloadOffer {
        /** [intro] = recomendação que aparece depois da apresentação (em seguida vem a dica da voz). */
        data class OnDevice(val model: LocalModel, val intro: Boolean = false) : DownloadOffer
        data class Ollama(val model: String) : DownloadOffer
        /** Voz neural da Hyoka (Kokoro). */
        data object Voice : DownloadOffer
    }

    /** true quando a voz neural já está baixada. */
    var voiceInstalled by mutableStateOf(false); private set

    // ------------------- configurações -------------------
    var ollamaEndpoint: String
        get() = prefs.getString("ollama_endpoint", OllamaProvider.DEFAULT_ENDPOINT) ?: OllamaProvider.DEFAULT_ENDPOINT
        set(v) { prefs.edit().putString("ollama_endpoint", v.trim()).apply() }
    var cloudBaseUrl: String
        get() = prefs.getString("cloud_base", "") ?: ""
        set(v) { prefs.edit().putString("cloud_base", v.trim()).apply() }
    var cloudKey: String
        get() = prefs.getString("cloud_key", "") ?: ""
        set(v) { prefs.edit().putString("cloud_key", v.trim()).apply() }
    var cloudModel: String
        get() = prefs.getString("cloud_model", "") ?: ""
        set(v) { prefs.edit().putString("cloud_model", v.trim()).apply() }

    // ------------------- voz da nuvem (chave da própria pessoa) -------------------
    var cloudVoiceProvider: CloudVoiceProvider
        get() = runCatching { CloudVoiceProvider.valueOf(prefs.getString("cv_provider", CloudVoiceProvider.FISH.name)!!) }.getOrDefault(CloudVoiceProvider.FISH)
        set(v) { prefs.edit().putString("cv_provider", v.name).apply() }
    var cloudVoiceKey: String
        get() = prefs.getString("cv_key", "") ?: ""
        set(v) { prefs.edit().putString("cv_key", v.trim()).apply() }
    var cloudVoiceId: String
        get() = prefs.getString("cv_voice", "") ?: ""
        set(v) { prefs.edit().putString("cv_voice", v.trim()).apply() }
    var cloudVoiceModel: String
        get() = prefs.getString("cv_model", "") ?: ""
        set(v) { prefs.edit().putString("cv_model", v.trim()).apply() }

    fun cloudVoiceConfig(): CloudVoiceConfig? =
        if (!initialized || cloudVoiceKey.isBlank()) null
        else CloudVoiceConfig(cloudVoiceProvider, cloudVoiceKey, cloudVoiceId, cloudVoiceModel)

    /** Toca a apresentação para testar a voz escolhida. */
    fun testVoice() { if (initialized) { lastError = null; voice.speak(greeting()) } }

    // ------------------- provedores (adicione novos aqui) -------------------
    private lateinit var onDevice: OnDeviceProvider
    private lateinit var ollama: OllamaProvider
    private lateinit var cloud: CloudProvider
    private val providers: List<AiProvider> get() = listOf(ollama, onDevice, cloud)

    private lateinit var voice: HyokaVoice
    private var job: Job? = null
    private var initialized = false
    private const val SPEECH_START_MS = 1200L

    fun init(context: Context) {
        if (initialized) return
        app = context.applicationContext
        initialized = true
        mode = runCatching { AiMode.valueOf(prefs.getString("mode", AiMode.AUTO.name)!!) }.getOrDefault(AiMode.AUTO)
        voiceOn = prefs.getBoolean("voice", true)
        onDevice = OnDeviceProvider(app)
        ollama = OllamaProvider({ ollamaEndpoint }, { hardware ?: DeviceHardware.detect(app) })
        cloud = CloudProvider({ cloudBaseUrl }, { cloudKey }, { cloudModel })
        voice = HyokaVoice(
            app, scope,
            onSpeaking = { on -> scope.launch(Dispatchers.Main) { speaking = on } },
            cloud = { cloudVoiceConfig() },
            onCloudError = { msg ->
                lastError = if (HyokaVoice.isPortuguese(app)) "Voz da nuvem: $msg (usando a voz do aparelho)."
                    else "Cloud voice: $msg (using the device voice)."
            }
        )
        voiceInstalled = HyokaVoice.installed(app)
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { LocalModels.cleanupLegacy(app) } }
            hardware = withContext(Dispatchers.IO) { DeviceHardware.detect(app) }
            refresh()
        }
    }

    fun changeMode(m: AiMode) { mode = m; prefs.edit().putString("mode", m.name).apply(); scope.launch { refresh() } }

    fun changeVoice(on: Boolean) {
        voiceOn = on; prefs.edit().putBoolean("voice", on).apply()
        if (!on) { voice.stop(); speaking = false }
    }

    /** Escolhe o provedor conforme o modo; null = nenhum pronto (status explica o porquê). */
    private suspend fun choose(): AiProvider? {
        val hw = hardware ?: withContext(Dispatchers.IO) { DeviceHardware.detect(app) }.also { hardware = it }
        val order: List<AiProvider> = when (mode) {
            AiMode.LOCAL -> listOf(ollama, onDevice)
            AiMode.CLOUD -> listOf(cloud)
            //automático: local primeiro quando o aparelho tem desempenho; aparelho fraco vai para a nuvem antes
            AiMode.AUTO -> if (hw.localIsFast) listOf(ollama, onDevice, cloud) else listOf(ollama, cloud, onDevice)
        }
        var firstNeed: ProviderState.NeedsModel? = null
        var needFrom: AiProvider? = null
        var firstReason: String? = null
        for (p in order) {
            when (val st = p.state()) {
                is ProviderState.Ready -> {
                    activeProvider = p.id
                    status = "${p.displayName} · ${st.model}"
                    return p
                }
                is ProviderState.NeedsModel -> if (firstNeed == null) { firstNeed = st; needFrom = p }
                is ProviderState.Unavailable -> if (firstReason == null) firstReason = st.reason
            }
        }
        activeProvider = null
        status = when {
            firstNeed != null -> "${needFrom?.displayName}: baixe o modelo ${firstNeed.suggested}"
            else -> firstReason ?: "Nenhuma IA disponível"
        }
        return null
    }

    suspend fun refresh() { runCatching { choose() }.onFailure { status = it.message ?: "Erro" } }

    /** Modelo local recomendado para este aparelho (para o diálogo de modelos). */
    fun recommendedLocal(): LocalModel? = hardware?.let { LocalModels.recommended(it) }
    fun installedLocal(): List<LocalModel> = if (initialized) LocalModels.installed(app) else emptyList()
    fun selectLocal(model: LocalModel?) { onDevice.preferred = model; scope.launch { refresh() } }
    fun deleteLocal(model: LocalModel) { scope.launch { onDevice.releaseSafely(); withContext(Dispatchers.IO) { LocalModels.delete(app, model) }; refresh() } }
    suspend fun ollamaModels() = ollama.installedModels()
    fun ollamaSuggested() = ollama.suggested()

    fun send(text: String) {
        val msg = text.trim()
        if (msg.isEmpty() || busy) return
        lastError = null
        touch()
        messages += AiMessage(AiMessage.Role.USER, msg)
        busy = true
        streaming = ""
        job = scope.launch {
            try {
                val provider = choose()
                if (provider == null) {
                    offerDownloadIfPossible()
                    val reply = if (HyokaVoice.isPortuguese(app)) "Ainda não tenho uma IA pronta para responder. ${status}."
                        else "I don't have an AI ready to answer yet. ${status}."
                    messages += AiMessage(AiMessage.Role.ASSISTANT, reply)
                    return@launch
                }
                val pt = HyokaVoice.isPortuguese(app)
                //pergunta de jogo: busca rapidinho na Minecraft Wiki para não inventar
                val wiki = if (AssistantKnowledge.wantsWiki(msg)) AssistantKnowledge.wikiContext(msg, pt) else null
                val system = AssistantPersona.systemPrompt(name, pt) + (wiki?.let {
                    if (pt) "\n\nTRECHO DA MINECRAFT WIKI SOBRE A PERGUNTA (fonte confiável, use se for relevante):\n$it"
                    else "\n\nMINECRAFT WIKI EXCERPT ABOUT THE QUESTION (reliable, use it if relevant):\n$it"
                } ?: "")
                val history = listOf(AiMessage(AiMessage.Role.SYSTEM, system)) + messages.takeLast(12)
                //voz acompanhando o texto: começa a falar assim que a 1ª frase (ou ~2 s de texto) fica pronta
                val talk = if (voiceOn) VoiceFeeder().also { voice.startStream() } else null
                val answer = provider.reply(history) { partial -> scope.launch { streaming = partial; talk?.feed(partial, false) } }
                    .ifBlank { if (HyokaVoice.isPortuguese(app)) "Hmm, não consegui pensar em nada agora." else "Hmm, I couldn't think of anything right now." }
                messages += AiMessage(AiMessage.Role.ASSISTANT, answer)
                talk?.feed(answer, true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logger.warning(TAG, "Reply failed", e)
                lastError = (e as? AssistantException)?.message ?: "Erro na IA: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                streaming = null
                busy = false
                //resposta acabou (ou deu erro): a voz fala o que já recebeu e termina
                if (voiceOn) voice.finishStream()
            }
        }
    }

    fun stop() { providers.forEach { it.cancel() }; job?.cancel(); if (::voice.isInitialized) voice.finishStream(); if (::voice.isInitialized) voice.stop(); speaking = false; busy = false; streaming = null }

    fun clearChat() { stop(); messages.clear(); lastError = null }

    private suspend fun offerDownloadIfPossible() {
        val hw = hardware ?: return
        when {
            mode != AiMode.CLOUD && ollama.state() is ProviderState.NeedsModel -> downloadOffer = DownloadOffer.Ollama(ollama.suggested())
            mode != AiMode.CLOUD && hw.is64Bit -> downloadOffer = DownloadOffer.OnDevice(LocalModels.recommended(hw))
        }
    }

    /** Só roda depois de a pessoa aceitar no diálogo. */
    fun acceptDownload(offer: DownloadOffer) {
        downloadOffer = null
        afterOffer(offer)
        if (downloadProgress != null) return
        downloadProgress = 0f
        scope.launch {
            try {
                when (offer) {
                    is DownloadOffer.OnDevice -> LocalModels.download(app, offer.model) { p -> scope.launch { downloadProgress = p } }
                    is DownloadOffer.Ollama -> ollama.pull(offer.model) { p -> scope.launch { downloadProgress = p } }
                    is DownloadOffer.Voice -> {
                        HyokaVoice.download(app) { p -> scope.launch { downloadProgress = p } }
                        voiceInstalled = HyokaVoice.installed(app)
                        voice.warmUp()
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logger.warning(TAG, "Model download failed", e)
                lastError = (e as? AssistantException)?.message ?: "Falha no download: ${e.message}"
            } finally {
                downloadProgress = null
                refresh()
            }
        }
    }

    // ------------------- voz -------------------
    /** Apresentações: uma diferente a cada visita (nunca repete a da visita anterior). */
    private fun greetings(pt: Boolean) = if (pt) listOf(
        "Olá querido, bem vindo ao Cryogenic, meu nome é $name e eu serei sua assistente pessoal.",
        "Olá meu bem, eu me chamo $name, no que posso te ajudar?",
        "Eai manooo!! Eu me chamo $name, e tô aqui pra te ajudar no que você precisar.",
        "Olá querido, eu sou a $name, prazer em te conhecer.",
        "Ohh, bem vindo a minha sala meu bem, eu sou a $name, tô aqui pra te ajudar!"
    ) else listOf(
        "Hello dear, welcome to Cryogenic, my name is $name and I will be your personal assistant.",
        "Hi sweetie, my name is $name, how can I help you?",
        "Heyyy buddy!! I'm $name, and I'm here to help you with whatever you need.",
        "Hello dear, I'm $name, nice to meet you.",
        "Ohh, welcome to my room sweetie, I'm $name, I'm here to help!"
    )
    private var greetingText: String? = null
    private fun greeting(): String {
        greetingText?.let { return it }
        val list = greetings(HyokaVoice.isPortuguese(app))
        val last = prefs.getInt("greet_last", -1)
        val idx = (list.indices.filter { it != last }).random()
        prefs.edit().putInt("greet_last", idx).apply()
        return list[idx].also { greetingText = it }
    }

    /** Falas soltas quando ela fica parada esperando (só voz). A última é bem rara. */
    fun idleRemark() {
        if (!initialized || !voiceOn || busy || speaking) return
        val pt = HyokaVoice.isPortuguese(app)
        val lines = if (pt) listOf(
            "Seu plano de fundo é bonito." to 3,
            "Você vai perguntar algo ou vai ficar no mundo da lua?" to 3,
            "Vai perguntar ou vai ficar me admirando?" to 3,
            "Pergunta algo logo seu besta!" to 1
        ) else listOf(
            "Your wallpaper is pretty." to 3,
            "Are you going to ask something or keep daydreaming?" to 3,
            "Gonna ask or just keep admiring me?" to 3,
            "Just ask something already, silly!" to 1
        )
        val pool = lines.filter { it.first != lastRemark }
        var r = Random.nextInt(pool.sumOf { it.second })
        val pick = pool.first { r -= it.second; r < 0 }.first
        lastRemark = pick
        speak(pick)
    }
    private var lastRemark: String? = null
    /**
     * Corta a resposta que está chegando em pedaços falados. A voz começa ~1,2 s depois de a
     * mensagem começar a ser escrita: o 1º pedaço sai cedo, descontando o tempo que a voz leva
     * para gerar o áudio; depois segue por frases (ou vírgulas, se o texto demorar).
     */
    private class VoiceFeeder {
        private var sent = 0
        private var done = false
        private var firstText = 0L
        private var lastSend = 0L

        fun feed(text: String, final: Boolean) {
            if (done || text.length <= sent) { if (final && !done) { done = true; voice.finishStream() }; return }
            val now = System.currentTimeMillis()
            if (firstText == 0L) { firstText = now; lastSend = now }
            val pending = text.substring(sent)
            var cut = -1
            //fim de frase
            Regex("[.!?…:;\\n](\\s|$)").findAll(pending).lastOrNull()?.let { cut = it.range.first + 1 }
            if (cut < 0) {
                cut = if (sent == 0) {
                    //1º pedaço: sai a tempo de a voz começar em ~1,2 s
                    val deadline = (SPEECH_START_MS - voice.audioLatencyMs()).coerceIn(250L, SPEECH_START_MS)
                    if (now - firstText >= deadline) pending.lastIndexOf(' ').takeIf { it >= 6 }?.plus(1) ?: -1 else -1
                } else if (now - lastSend > SPEECH_START_MS && pending.length > 40) {
                    //texto demorando: corta numa vírgula ou espaço
                    (pending.lastIndexOf(',').takeIf { it > 15 } ?: pending.lastIndexOf(' ').takeIf { it > 25 } ?: -1).let { if (it >= 0) it + 1 else -1 }
                } else -1
            }
            if (final) cut = pending.length
            if (cut > 0) {
                voice.enqueue(pending.substring(0, cut))
                sent += cut
                lastSend = now
            }
            if (final) { done = true; voice.finishStream() }
        }
    }

    /** Gera o áudio da apresentação enquanto ela ainda está sentada: na hora do aceno a voz sai na hora. */
    fun prepareGreeting() {
        if (initialized && voiceOn) voice.prepare(greeting())
    }

    /** Ela se apresenta (só com a voz) quando levanta a mão, uma vez por visita à sala; a fala não entra no chat. */
    /** Última vez que a pessoa fez algo na sala (ms); 0 = ela ainda não se apresentou. */
    @Volatile var lastActivity = 0L
    fun touch() { if (lastActivity != 0L) lastActivity = System.currentTimeMillis() }

    fun greet() {
        lastActivity = System.currentTimeMillis()
        val hello = greeting()
        if (voiceOn) voice.speakPrepared(hello)
        //depois da apresentação: 1º a IA ideal para o aparelho; depois a dica da voz da nuvem
        if (!setupTipsShown) {
            setupTipsShown = true
            scope.launch {
                delay(1500)
                var waited = 0
                while (speaking && waited < 200) { delay(100); waited++ }
                delay(700)
                showSetupTips()
            }
        }
    }

    private suspend fun showSetupTips() {
        if (downloadOffer != null || downloadProgress != null) return
        val hw = hardware ?: withContext(Dispatchers.IO) { DeviceHardware.detect(app) }.also { hardware = it }
        val cloudAi = mode == AiMode.CLOUD && cloudKey.isNotBlank()
        val needsModel = hw.is64Bit && !cloudAi && LocalModels.installed(app).isEmpty()
        val needsVoice = cloudVoiceConfig() == null
        when {
            needsModel -> { voiceTipAfterOffer = needsVoice; downloadOffer = DownloadOffer.OnDevice(LocalModels.recommended(hw), intro = true) }
            needsVoice -> voiceTip = true
        }
    }

    /** A pessoa fechou o aviso de download (cancelou). */
    fun dismissOffer() {
        val offer = downloadOffer ?: return
        downloadOffer = null
        afterOffer(offer)
    }

    private fun afterOffer(offer: DownloadOffer) {
        if (offer is DownloadOffer.OnDevice && offer.intro && voiceTipAfterOffer) {
            voiceTipAfterOffer = false
            voiceTip = true
        }
    }

    fun warmUpVoice() { if (initialized && voiceOn) voice.warmUp() }

    /** Abertura da boca da voz que está tocando (0..1); -1 = desconhecida (voz do Android). */
    fun voiceLevel(): Float = if (initialized) voice.level() else 0f

    fun deleteVoice() { voice.release(); HyokaVoice.delete(app); voiceInstalled = false }

    private fun speak(text: String) {
        if (!voiceOn) return
        voice.speak(text)
    }

    /** Ao sair da tela: para tudo e libera o modelo carregado (a conversa continua guardada). */
    fun onScreenClosed() {
        stop()
        //próxima visita: outra apresentação
        greetingText = null
        lastActivity = 0L
        //sair da sala zera a conversa: na próxima visita o chat começa limpo
        messages.clear()
        scope.launch { runCatching { onDevice.releaseSafely() } }
        voice.release()
    }
}
