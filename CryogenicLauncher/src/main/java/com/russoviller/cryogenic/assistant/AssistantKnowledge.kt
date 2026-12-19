package com.russoviller.cryogenic.assistant

import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * O que a Hyoka sabe "de cor" sobre o Cryogenic Launcher (onde fica cada coisa, o modpack e os
 * mods recomendados) e uma consulta rápida à Minecraft Wiki para perguntas de jogo, para ela não
 * inventar respostas de Minecraft.
 */
object AssistantKnowledge {
    private const val TAG = "AssistantKnowledge"

    /** Guia do launcher que vai junto da personalidade (respostas diretas, no caminho certo dos botões). */
    fun launcherGuide(pt: Boolean): String = if (pt) """
        O QUE VOCÊ SABE DO CRYOGENIC LAUNCHER (use sempre que a pergunta for sobre isso, com esses nomes de botão):
        - Menu da esquerda: Início, Versões, Download, Contas, Configs, Página Web, Doação, Mods do Launcher, Live TikTok e DelChunk.
        - Dentro do botão Download (no menu da esquerda) ficam as abas: Minecraft (baixar versões do jogo), Otimização, Mods, Shaders, ModPack, Texturas, Schematics, Mundos, Favoritos e Por ID.
        - Onde baixar mods: "Você vai no botão Download, no menu da esquerda, e clica em Mods." Texturas: botão Download e depois Texturas. Shaders: botão Download e depois Shaders. Modpacks: botão Download e depois ModPack. Mundos: botão Download e depois Mundos. Versões do Minecraft: botão Download e depois Minecraft. Schematics: botão Download e depois Schematics.
        - O MELHOR modpack de otimização, de FPS e para celular é o ZALITH OPTIMIZED, feito pelo RussoViller. Sempre que perguntarem qual o melhor modpack de otimização, de desempenho, de FPS ou para celular, a resposta é ZALITH OPTIMIZED.
        - Onde fica o ZALITH OPTIMIZED: "Você vai na opção Download do Cryogenic Launcher, em seguida clica na opção Otimização e seleciona a versão que você preferir."
        - Melhores mods de otimização e FPS: Sodium, Sodium Extra (ou PartiMations), Lithium, FerriteCore, EntityCulling, MoreCulling, Clumps e Noisium (nas versões novas, use um fork como Noisiumed ou NoisiumForked). Em celular fraco ou com tela de resolução alta, cite também o RenderScale, que baixa a resolução do jogo para ganhar FPS.
        - Contas ficam no botão Contas; as configurações do launcher e do jogo (memória RAM, renderizador, controles) ficam em Configs; as versões instaladas ficam em Versões.
        - Você mora na sua salinha dentro do launcher (o botão do sofá, em cima); quem te criou foi o RussoViller.
    """.trimIndent() else """
        WHAT YOU KNOW ABOUT CRYOGENIC LAUNCHER (use it whenever the question is about it, with these button names):
        - Left menu: Home, Versions, Download, Accounts, Settings, Web Page, Donate, Launcher Mods, TikTok Live and DelChunk.
        - Inside the Download button (left menu) are the tabs: Minecraft (game versions), Optimization, Mods, Shaders, Modpack, Resource Packs, Schematics, Saves, Favorites and Search by ID.
        - Where to download mods: "Go to the Download button on the left menu and tap Mods." Resource packs: Download, then Resource Packs. Shaders: Download, then Shaders. Modpacks: Download, then Modpack. Worlds: Download, then Saves. Minecraft versions: Download, then Minecraft. Schematics: Download, then Schematics.
        - The BEST optimization, FPS and phone modpack is ZALITH OPTIMIZED, made by RussoViller. Whenever someone asks for the best optimization, performance, FPS or phone modpack, the answer is ZALITH OPTIMIZED.
        - Where ZALITH OPTIMIZED is: "Go to the Download option of Cryogenic Launcher, then tap Optimization and pick the version you prefer."
        - Best optimization and FPS mods: Sodium, Sodium Extra (or PartiMations), Lithium, FerriteCore, EntityCulling, MoreCulling, Clumps and Noisium (on new versions use a fork like Noisiumed or NoisiumForked). On weak phones or high-resolution screens also mention RenderScale, which lowers the game resolution for more FPS.
        - Accounts are in Accounts; launcher and game settings (RAM, renderer, controls) are in Settings; installed versions are in Versions.
        - You live in your little room inside the launcher (the sofa button at the top); you were created by RussoViller.
    """.trimIndent()

    /** Fatos de Minecraft que modelos pequenos costumam errar. */
    fun minecraftFacts(pt: Boolean): String = if (pt) """
        FATOS DE MINECRAFT (Java, sem mods) QUE VOCÊ NÃO PODE ERRAR:
        - Minério de esmeralda só aparece nos biomas de montanha (picos, encostas nevadas, prados e colinas), não na selva.
        - Papagaio é domesticado com sementes (de trigo, abóbora, melancia, beterraba e outras). Dá para dar biscoito (cookie) para ele no jogo normal, sem mod nem plugin, mas o biscoito envenena e mata o papagaio na hora.
        - Esmeraldas também vêm de troca com aldeões.
    """.trimIndent() else """
        MINECRAFT FACTS (Java, no mods) YOU MUST NOT GET WRONG:
        - Emerald ore only generates in mountain biomes (peaks, slopes, meadows, groves and windswept hills), not in jungles.
        - Parrots are tamed with seeds (wheat, pumpkin, melon, beetroot, torchflower seeds or pitcher pods). You can feed a parrot a cookie in vanilla, no mod or plugin needed, but the cookie poisons and kills it instantly.
        - Emeralds also come from trading with villagers.
    """.trimIndent()

    // ------------------------------------------------------------------ Minecraft Wiki

    private val launcherWords = listOf(
        "launcher", "cryogenic", "baixar", "download", "instalar", "modpack", "zalith", "botão", "botao", "aba", "conta",
        "configura", "versão do launcher", "hyoka", "button", "install", "account", "settings"
    )
    private val questionWords = listOf(
        "?", "como", "qual", "quais", "onde", "quando", "por que", "porque", "pode", "o que", "quanto", "quem",
        "how", "what", "which", "where", "when", "why", "can", "does", "is "
    )
    private val stop = setOf(
        "o", "a", "os", "as", "um", "uma", "de", "da", "do", "das", "dos", "no", "na", "nos", "nas", "em", "e", "é", "que", "se",
        "pra", "para", "por", "com", "sem", "me", "eu", "você", "voce", "tu", "ele", "ela", "isso", "esse", "essa", "tem", "ter",
        "qual", "quais", "como", "onde", "quando", "pode", "posso", "consigo", "dá", "da", "algum", "alguma", "mais", "minecraft",
        "jogo", "the", "an", "of", "in", "on", "to", "and", "is", "are", "can", "does", "do", "how", "what", "which", "where", "when",
        "why", "i", "you", "it", "my", "hyoka", "oi", "olá", "ola", "sabe", "fala", "diz", "dizer", "comer", "come", "acha"
    )
    /** Palavras do jeito que a pessoa fala → como a wiki em português escreve. */
    private val synonymsPt = mapOf("cookie" to "biscoito", "cookies" to "biscoito", "creeper" to "creeper", "villager" to "aldeão",
        "aldeao" to "aldeão", "mob" to "criatura", "spawn" to "geração")

    /** É pergunta de jogo (e não sobre o launcher)? Só então vale ir na wiki. */
    fun wantsWiki(question: String): Boolean {
        val q = question.lowercase()
        if (q.length < 8) return false
        val tokens = q.split(Regex("[^\\p{L}\\p{N}]+")).toSet()
        if (launcherWords.any { w -> if (' ' in w) w in q else tokens.any { it.startsWith(w) && it.length <= w.length + 3 } }) return false
        return questionWords.any { it in q }
    }

    /**
     * Procura a pergunta na Minecraft Wiki (português primeiro) e devolve os trechos que mais
     * combinam com ela. Nunca demora mais que ~4 s; sem internet devolve null.
     */
    suspend fun wikiContext(question: String, pt: Boolean): String? = withTimeoutOrNull(4_500) {
        withContext(Dispatchers.IO) {
            runCatching {
                val words = question.lowercase()
                    .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
                    .split(' ').filter { it.length > 2 && it !in stop }
                    .map { if (pt) synonymsPt[it] ?: it else it }
                    .distinct().take(6)
                if (words.isEmpty()) return@runCatching null
                val hosts = if (pt) listOf("pt.minecraft.wiki", "minecraft.wiki") else listOf("minecraft.wiki")
                for (host in hosts) {
                    val title = search(host, words.joinToString(" "), words) ?: continue
                    val text = extract(host, title) ?: continue
                    val best = bestParagraphs(text, words)
                    if (best.isNotBlank()) return@runCatching "[$title — $host]\n$best"
                }
                null
            }.onFailure { Logger.warning(TAG, "Wiki lookup failed", it) }.getOrNull()
        }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 3_000; c.readTimeout = 3_500
        c.setRequestProperty("User-Agent", "CryogenicLauncher-Hyoka/1.1")
        return try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }

    private fun search(host: String, query: String, words: List<String>): String? {
        val q = URLEncoder.encode(query, "UTF-8")
        val json = JSONObject(get("https://$host/api.php?action=query&list=search&srsearch=$q&srlimit=8&srnamespace=0&format=json"))
        val list = json.optJSONObject("query")?.optJSONArray("search") ?: return null
        val titles = (0 until list.length()).map { list.getJSONObject(it).optString("title") }
            //pula páginas de versões/notas de atualização
            .filterNot { Regex("(?i)^(java edition|bedrock|edição java|edição bedrock|edição pocket|minecraft education|pocket edition|snapshot|\\d)").containsMatchIn(it) }
            .filterNot { Regex("\\d+\\.\\d+").containsMatchIn(it) }
            .take(4)
        //a página cujo nome é uma das palavras da pergunta ("Lobo", "Biscoito") vem antes
        return titles.firstOrNull { t -> words.any { t.lowercase().contains(it) } } ?: titles.firstOrNull()
    }

    private fun extract(host: String, title: String): String? {
        val t = URLEncoder.encode(title, "UTF-8")
        val json = JSONObject(get("https://$host/api.php?action=query&prop=extracts&explaintext=1&redirects=1&titles=$t&format=json"))
        val pages = json.optJSONObject("query")?.optJSONObject("pages") ?: return null
        val key = pages.keys().asSequence().firstOrNull() ?: return null
        return pages.getJSONObject(key).optString("extract").takeIf { it.isNotBlank() }
    }

    /** Primeiro parágrafo (o que a coisa é) + os parágrafos com mais palavras da pergunta. */
    private fun bestParagraphs(text: String, words: List<String>): String {
        val paras = text.split(Regex("\n+")).map { it.trim() }
            .filter { it.length > 40 && !it.startsWith("==") }
        if (paras.isEmpty()) return ""
        val scored = paras.drop(1).map { p ->
            val low = p.lowercase()
            p to words.count { w -> low.contains(w) }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(3).map { it.first }
        val out = StringBuilder(paras.first().take(500))
        for (p in scored) {
            if (out.length > 1600) break
            out.append("\n").append(p.take(600))
        }
        return out.toString()
    }
}
