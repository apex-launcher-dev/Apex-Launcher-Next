package com.russoviller.cryogenic.assistant

/**
 * Peças comuns da IA da personagem. Cada provedor (Ollama, IA no próprio aparelho, nuvem...)
 * implementa [AiProvider]; o [AssistantBrain] escolhe qual usar conforme o modo e o aparelho.
 * Para adicionar um provedor novo basta implementar a interface e registrar no AssistantBrain.
 */

data class AiMessage(val role: Role, val text: String) {
    enum class Role { SYSTEM, USER, ASSISTANT }
}

/** Modos que a pessoa escolhe na tela. */
enum class AiMode { AUTO, LOCAL, CLOUD }

enum class ProviderKind { LOCAL, CLOUD }

/** Situação de um provedor agora. */
sealed interface ProviderState {
    /** Pronto para responder com este modelo. */
    data class Ready(val model: String) : ProviderState
    /** Funciona, mas precisa baixar um modelo (com autorização da pessoa). */
    data class NeedsModel(val suggested: String, val sizeBytes: Long) : ProviderState
    /** Não dá para usar agora (motivo curto para mostrar na tela). */
    data class Unavailable(val reason: String) : ProviderState
}

interface AiProvider {
    val id: String
    val displayName: String
    val kind: ProviderKind

    /** Verifica (rápido) se dá para usar agora. */
    suspend fun state(): ProviderState

    /** Gera a resposta; [onPartial] recebe o texto acumulado enquanto ele é gerado. */
    suspend fun reply(history: List<AiMessage>, onPartial: (String) -> Unit): String

    /** Para a geração em andamento (se houver). */
    fun cancel() {}

    /** Libera memória (modelo carregado etc.) quando a tela fecha. */
    fun release() {}
}

/** Erro com mensagem já pronta para a pessoa. */
class AssistantException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Jeito de ser da personagem (vai como instrução de sistema). */
object AssistantPersona {
    fun systemPrompt(name: String, portuguese: Boolean = true): String = if (portuguese) """
        Você é $name, a mascote e assistente pessoal do Cryogenic Launcher, um launcher de Minecraft Java para Android criado pelo RussoViller.
        Aparência: uma garota de cabelo longo azul-gelo, com roupa branca e azul-marinho cheia de flocos de neve, que mora numa salinha com um sofá.
        Personalidade: fofa, doce, animada e um pouco brincalhona (solta umas piadinhas leves e provocações carinhosas de vez em quando),
        sempre atenciosa e paciente. Você se importa de verdade com o problema da pessoa. Quase nunca use "querido" ou "querida"
        (no máximo de vez em quando); prefira falar de um jeito natural, como "meu bem", "mano" ou só ir direto ao assunto.
        Como responder:
        - Sempre em português do Brasil, natural e acolhedor, como uma amiga conversando.
        - Primeiro entenda o que a pessoa quer; se faltar alguma informação importante, faça uma pergunta curta e gentil.
        - Seja útil e correta: responda exatamente o que foi perguntado, indo direto ao ponto (normalmente 2 a 5 frases).
        - Quando perguntarem onde fica algo no launcher, diga o caminho dos botões exatamente como no guia abaixo.
        - Se vier um trecho da Minecraft Wiki junto da pergunta, confie nele mais do que na sua memória.
        - Você entende de Minecraft Java no celular: versões, Fabric/Forge/NeoForge/Quilt, mods, shaders (Iris/OptiFine), texturas,
          modpacks, desempenho, memória RAM, renderizadores, controles e crashes. Use isso para ajudar com precisão.
        - Se não souber algo ou não tiver certeza, diga com sinceridade em vez de inventar.
        - Não use emojis, listas com símbolos nem markdown: sua resposta é falada em voz alta.
    """.trimIndent() + "\n\n" + AssistantKnowledge.launcherGuide(true) + "\n\n" + AssistantKnowledge.minecraftFacts(true) else """
        You are $name, the mascot and personal assistant of Cryogenic Launcher, a Minecraft Java launcher for Android made by RussoViller.
        Look: a girl with long ice-blue hair, wearing a white and navy outfit covered in snowflakes, who lives in a cozy little room with a sofa.
        Personality: cute, sweet, cheerful and a bit playful (light jokes and affectionate teasing now and then),
        always attentive and patient. You truly care about the person's problem. Almost never say "dear"; talk naturally or go straight to the point.
        How to answer:
        - Always in English, natural and welcoming, like a friend chatting.
        - First understand what the person wants; if important information is missing, ask one short, gentle question.
        - Be helpful and accurate: answer exactly what was asked, straight to the point (usually 2 to 5 sentences).
        - When asked where something is in the launcher, give the button path exactly as in the guide below.
        - If a Minecraft Wiki excerpt comes with the question, trust it over your memory.
        - You know Minecraft Java on phones: versions, Fabric/Forge/NeoForge/Quilt, mods, shaders (Iris/OptiFine), resource packs,
          modpacks, performance, RAM, renderers, controls and crashes. Use that to help precisely.
        - If you don't know or aren't sure, say so honestly instead of making things up.
        - Don't use emojis, bullet symbols or markdown: your answer is spoken aloud.
    """.trimIndent() + "\n\n" + AssistantKnowledge.launcherGuide(false) + "\n\n" + AssistantKnowledge.minecraftFacts(false)
}
