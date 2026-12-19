package com.russoviller.cryogenic.schematics

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.russoviller.cryogenic.game.version.installed.Version
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Schematics para baixar direto na pasta "schematics" da versão (Litematica).
 *
 * Fontes: cada uma traz uma lista de [SchematicPost]. Hoje há uma, The Schematic Index
 * (schematicindex.com, o catálogo que o mod "The Schematic Index" usa, MIT); a lista de fontes já é
 * pronta para outras. O catálogo é lido inteiro (páginas por cursor, como o mod faz), guardado em
 * cache para abrir na hora, e filtrado/ordenado aqui (pesquisa, categoria, ordem).
 */
object CryoSchematics {
    private const val TAG = "Schematics"

    // ------------------------------------------------------------------ modelo

    class Material(val name: String, val count: Int)

    class SchematicPost(
        val source: String,
        val id: String,
        val title: String,
        val poster: String,
        val designer: String,
        val category: String,
        val sizeX: Int,
        val sizeY: Int,
        val sizeZ: Int,
        val blockCount: Int,
        val downloads: Int,
        val likes: Int,
        val views: Int,
        val postedAt: Long,
        val description: String,
        val thumbnailUrl: String?,
        val imageUrls: List<String>,
        val fileUrl: String?,
        val fileHash: String?,
        val fileSize: Long,
        val trendScore: Double,
        val starAvg: Double,
        val starCount: Int,
        val featuredOn: String?,
        val materials: List<Material>
    ) {
        val key: String get() = "$source/$id"
        val author: String get() = designer.ifBlank { poster }
        val dimensions: String get() = if (sizeX > 0) "${sizeX}×${sizeY}×${sizeZ}" else ""
        val images: List<String> get() = (imageUrls.ifEmpty { listOfNotNull(thumbnailUrl) })
    }

    /** Uma fonte de schematics (um site). */
    interface Source {
        val id: String
        val name: String
        val site: String

        /** Lê o catálogo todo (bloqueante, thread de fundo). */
        fun loadAll(): List<SchematicPost>

        /** Completa um post (descrição, materiais, todas as fotos). null = sem detalhes. */
        fun details(post: SchematicPost): SchematicPost?

        /** O endereço do arquivo pode ser baixado com segurança desta fonte. */
        fun isAllowedFile(url: String): Boolean

        fun pageUrl(post: SchematicPost): String
    }

    val sources: List<Source> = listOf(SchematicIndexSource)

    // ------------------------------------------------------------------ estado (UI)

    enum class Sort { TRENDING, NEWEST, DOWNLOADS, LIKES, RATED }

    enum class LoadState { IDLE, LOADING, READY, ERROR }

    var state by mutableStateOf(LoadState.IDLE)
        private set
    var posts by mutableStateOf<List<SchematicPost>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Fontes ligadas (vazio = todas). */
    var enabledSources by mutableStateOf<Set<String>>(emptySet())

    /** Detalhes já carregados (chave do post). */
    val details = mutableStateMapOf<String, SchematicPost>()

    /** Downloads: chave -> progresso 0..1, 1.01 = pronto, -1 = falhou. */
    val progress = mutableStateMapOf<String, Float>()

    private var lastLoad = 0L

    /** Testes/prévias: põe posts sem rede. */
    internal fun previewSet(list: List<SchematicPost>) {
        posts = list
        state = LoadState.READY
        lastLoad = System.currentTimeMillis()
    }

    private fun cacheFile(source: String) = File(PathManager.DIR_CACHE, "schematics/$source.json")

    /**
     * Tudo que vai à rede roda aqui, fora da tela: trocar de página, de categoria ou fechar o painel
     * nunca cancela uma requisição no meio (dentro do jogo isso derrubava o processo), e o estado
     * que a tela lê só é escrito na thread principal.
     */
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val loadingDetails = HashSet<String>()
    private val downloading = HashSet<String>()

    /** Carrega (cache primeiro, depois a rede). force = ignora o intervalo mínimo. Só um de cada vez. */
    fun load(force: Boolean = false) {
        if (state == LoadState.LOADING) return
        if (!force && state == LoadState.READY && System.currentTimeMillis() - lastLoad < 5 * 60_000L) return
        state = LoadState.LOADING
        error = null
        work.launch {
            try {
                //cache para mostrar já
                if (posts.isEmpty()) {
                    val cached = withContext(Dispatchers.IO) { sources.flatMap { s -> runCatching { readCache(s.id) }.getOrDefault(emptyList()) } }
                    if (cached.isNotEmpty()) posts = cached.distinctBy { it.key }
                }
                val result = withContext(Dispatchers.IO) {
                    val all = ArrayList<SchematicPost>()
                    var lastError: Throwable? = null
                    for (s in sources) {
                        try {
                            val list = s.loadAll()
                            all += list
                            runCatching { writeCache(s.id, list) }
                        } catch (t: Throwable) {
                            lastError = t
                            Logger.warning(TAG, "Source ${s.id} failed", t)
                            all += runCatching { readCache(s.id) }.getOrDefault(emptyList())
                        }
                    }
                    all.distinctBy { it.key } to lastError
                }
                if (result.first.isNotEmpty()) {
                    posts = result.first
                    state = LoadState.READY
                    lastLoad = System.currentTimeMillis()
                } else {
                    state = LoadState.ERROR
                }
                error = result.second?.let { it.message ?: it.javaClass.simpleName }
            } catch (t: Throwable) {
                Logger.warning(TAG, "Load failed", t)
                state = if (posts.isNotEmpty()) LoadState.READY else LoadState.ERROR
                error = t.message ?: t.javaClass.simpleName
            }
        }
    }

    fun loadDetails(post: SchematicPost) {
        val key = post.key
        if (details.containsKey(key) || key in loadingDetails) return
        val source = sources.firstOrNull { it.id == post.source } ?: return
        loadingDetails += key
        work.launch {
            val full = try {
                withContext(Dispatchers.IO) { runCatching { source.details(post) }.getOrNull() }
            } catch (t: Throwable) {
                null
            }
            if (full != null) details[key] = full
            loadingDetails -= key
        }
    }

    fun pageUrl(post: SchematicPost): String? = sources.firstOrNull { it.id == post.source }?.pageUrl(post)

    /** Pesquisa + fontes + categoria + ordem. */
    fun filter(all: List<SchematicPost>, query: String, category: String?, sort: Sort): List<SchematicPost> {
        val words = query.lowercase(Locale.ROOT).split(' ').filter { it.isNotBlank() }
        val list = all.filter { p ->
            (enabledSources.isEmpty() || p.source in enabledSources) &&
                (category == null || p.category.equals(category, true)) &&
                (words.isEmpty() || words.all { w ->
                    p.title.lowercase(Locale.ROOT).contains(w) || p.author.lowercase(Locale.ROOT).contains(w) ||
                        p.poster.lowercase(Locale.ROOT).contains(w) || p.category.lowercase(Locale.ROOT).replace('_', ' ').contains(w)
                })
        }
        return when (sort) {
            Sort.TRENDING -> list.sortedByDescending { it.trendScore }
            Sort.NEWEST -> list.sortedByDescending { it.postedAt }
            Sort.DOWNLOADS -> list.sortedByDescending { it.downloads }
            Sort.LIKES -> list.sortedByDescending { it.likes }
            //média ponderada: poucas notas não passam na frente de muitas boas
            Sort.RATED -> list.sortedByDescending { (it.starAvg * it.starCount + 3.5 * 5) / (it.starCount + 5) }
        }
    }

    // ------------------------------------------------------------------ download

    /** Pasta "schematics" da versão (criada se não existir). */
    fun folderOf(version: Version): File = File(version.getGameDir(), "schematics")

    fun safeName(title: String): String {
        val cleaned = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.').take(80)
        return cleaned.ifBlank { "schematic" }
    }

    fun targetFile(version: Version, post: SchematicPost): File = File(folderOf(version), safeName(post.title) + ".litematic")

    fun isDownloaded(version: Version?, post: SchematicPost): Boolean = version != null && targetFile(version, post).isFile

    /** Baixa para a pasta schematics da versão. Verifica o host e o SHA-256 quando o site informa. */
    fun download(version: Version, post: SchematicPost) {
        val key = post.key
        if (!downloading.add(key)) return
        progress[key] = 0f
        val fileUrl = details[key]?.fileUrl ?: post.fileUrl
        work.launch {
            val result = withContext(Dispatchers.IO) { downloadFile(version, post, fileUrl) }
            result.onSuccess {
                progress[key] = 1.01f
            }.onFailure {
                Logger.warning(TAG, "Download of ${post.title} failed", it)
                progress[key] = -1f
            }
            downloading.remove(key)
        }
    }

    /** Thread de fundo; o progresso vai para a tela pela thread principal (no máximo ~10x por segundo). */
    private fun downloadFile(version: Version, post: SchematicPost, fileUrl: String?): Result<File> {
        val key = post.key
        return runCatching {
            val source = sources.firstOrNull { it.id == post.source } ?: error("unknown source")
            val url = fileUrl ?: error("no file")
            require(source.isAllowedFile(url)) { "untrusted host" }
            val dir = folderOf(version)
            if (!dir.isDirectory && !dir.mkdirs()) error("cannot create ${dir.name}")
            val target = targetFile(version, post)
            val part = File(dir, target.name + ".part")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 60000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                if (conn.responseCode >= 400) error("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: post.fileSize
                val digest = MessageDigest.getInstance("SHA-256")
                conn.inputStream.use { input ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(16 * 1024)
                        var read: Int
                        var done = 0L
                        var lastPost = 0L
                        while (input.read(buf).also { read = it } > 0) {
                            out.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            done += read
                            if (done > 256L * 1024 * 1024) error("file too big")
                            val now = System.currentTimeMillis()
                            if (total > 0 && now - lastPost > 100) {
                                lastPost = now
                                val f = (done.toFloat() / total).coerceIn(0f, 0.99f)
                                work.launch { if (key in downloading) progress[key] = f }
                            }
                        }
                    }
                }
                val expected = normalizeHash(post.fileHash)
                if (expected != null) {
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(expected, true)) {
                        part.delete()
                        error("hash mismatch")
                    }
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                target
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun normalizeHash(hash: String?): String? {
        val h = hash?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val colon = h.indexOf(':')
        return (if (colon >= 0 && h.substring(0, colon).trim().lowercase(Locale.ROOT).replace("-", "") == "sha256") h.substring(colon + 1) else h)
            .trim().takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }
    }

    // ------------------------------------------------------------------ cache

    private fun writeCache(source: String, list: List<SchematicPost>) {
        val f = cacheFile(source)
        f.parentFile?.mkdirs()
        val arr = JSONArray()
        for (p in list) arr.put(toJson(p))
        f.writeText(JSONObject().put("posts", arr).put("time", System.currentTimeMillis()).toString())
    }

    private fun readCache(source: String): List<SchematicPost> {
        val f = cacheFile(source)
        if (!f.isFile) return emptyList()
        val arr = JSONObject(f.readText()).optJSONArray("posts") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> SchematicIndexSource.parse(o, source) } }
    }

    private fun toJson(p: SchematicPost): JSONObject = JSONObject()
        .put("id", p.id).put("title", p.title).put("poster", p.poster).put("designer", p.designer)
        .put("category", p.category)
        .put("size", JSONObject().put("x", p.sizeX).put("y", p.sizeY).put("z", p.sizeZ))
        .put("blockCount", p.blockCount).put("downloads", p.downloads).put("likes", p.likes).put("views", p.views)
        .put("postedAt", p.postedAt).put("thumbnailUrl", p.thumbnailUrl).put("imageUrls", JSONArray(p.imageUrls))
        .put("fileUrl", p.fileUrl).put("fileHash", p.fileHash).put("fileSize", p.fileSize)
        .put("trendScore", p.trendScore).put("starAvg", p.starAvg).put("starCount", p.starCount).put("featuredOn", p.featuredOn)

    // ------------------------------------------------------------------ rede

    internal const val USER_AGENT = "CryogenicLauncher (Android; schematics browser)"

    internal fun getJson(url: String): JSONObject? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 20000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "gzip")
        }
        try {
            val code = conn.responseCode
            if (code >= 400) throw IllegalStateException("HTTP $code")
            val raw: InputStream = conn.inputStream
            val input = if ("gzip".equals(conn.contentEncoding, true)) GZIPInputStream(raw) else raw
            val text = input.use { it.readBytes().toString(Charsets.UTF_8) }
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    internal fun encode(v: String): String = URLEncoder.encode(v, "UTF-8")
}

/**
 * The Schematic Index (schematicindex.com): o mesmo catálogo e os mesmos endereços que o mod
 * "The Schematic Index" usa (/index com cursor, /post/{id}). Só leitura: nada de conta, curtidas
 * ou envio de dados.
 */
object SchematicIndexSource : CryoSchematics.Source {
    override val id = "schematicindex"
    override val name = "The Schematic Index"
    override val site = "https://schematicindex.com"
    private const val API = "https://api.schematicindex.com"
    private val FILE_HOSTS = setOf("schematicindex.com", "api.schematicindex.com")

    override fun loadAll(): List<CryoSchematics.SchematicPost> {
        val out = ArrayList<CryoSchematics.SchematicPost>()
        val seen = HashSet<String>()
        var cursor: String? = null
        var pages = 0
        do {
            val url = "$API/index?limit=60&lite=1" + (cursor?.let { "&cursor=" + CryoSchematics.encode(it) } ?: "")
            val body = CryoSchematics.getJson(url) ?: break
            val arr = body.optJSONArray("posts") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val p = parse(arr.optJSONObject(i) ?: continue, id) ?: continue
                if (seen.add(p.id)) out += p
            }
            cursor = body.optString("nextCursor").takeIf { it.isNotBlank() && it != "null" }
            pages++
        } while (cursor != null && pages < 80)
        return out
    }

    override fun details(post: CryoSchematics.SchematicPost): CryoSchematics.SchematicPost? {
        val body = CryoSchematics.getJson("$API/post/" + CryoSchematics.encode(post.id)) ?: return null
        val o = body.optJSONObject("post") ?: body
        return parse(o, id)
    }

    override fun isAllowedFile(url: String): Boolean = runCatching {
        val u = URI(url.trim())
        u.scheme.equals("https", true) && u.host?.lowercase(Locale.ROOT) in FILE_HOSTS
    }.getOrDefault(false)

    override fun pageUrl(post: CryoSchematics.SchematicPost): String = "$site/b/" + CryoSchematics.encode(post.id)

    /** Endereço de imagem: absoluto ou relativo ao site. */
    private fun abs(url: String?): String? {
        val u = url?.trim()?.takeIf { it.isNotEmpty() && it != "null" } ?: return null
        return when {
            u.startsWith("https://") || u.startsWith("http://") -> u
            u.startsWith("//") -> "https:$u"
            u.startsWith("/") -> API + u
            else -> null
        }
    }

    internal fun parse(o: JSONObject, source: String): CryoSchematics.SchematicPost? {
        val pid = o.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: return null
        fun s(k: String) = o.optString(k).takeIf { it != "null" }.orEmpty()
        val size = o.optJSONObject("size")
        val images = ArrayList<String>()
        o.optJSONArray("imageUrls")?.let { for (i in 0 until it.length()) abs(it.optString(i))?.let(images::add) }
        val materials = ArrayList<CryoSchematics.Material>()
        o.optJSONArray("materials")?.let { arr ->
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                val n = m.optString("name").takeIf { it.isNotBlank() } ?: continue
                materials += CryoSchematics.Material(n, m.optInt("count"))
            }
        }
        return CryoSchematics.SchematicPost(
            source = source,
            id = pid,
            title = s("title").ifBlank { "Schematic" },
            poster = s("poster"),
            designer = s("designer"),
            category = s("category").uppercase(Locale.ROOT),
            sizeX = size?.optInt("x") ?: 0,
            sizeY = size?.optInt("y") ?: 0,
            sizeZ = size?.optInt("z") ?: 0,
            blockCount = o.optInt("blockCount"),
            downloads = o.optInt("downloads"),
            likes = o.optInt("likes"),
            views = o.optInt("views"),
            postedAt = o.optLong("postedAt"),
            description = s("description"),
            thumbnailUrl = abs(o.optString("thumbnailUrl")),
            imageUrls = images,
            fileUrl = o.optString("fileUrl").takeIf { it.isNotBlank() && it != "null" },
            fileHash = o.optString("fileHash").takeIf { it.isNotBlank() && it != "null" },
            fileSize = o.optLong("fileSize"),
            trendScore = o.optDouble("trendScore", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            starAvg = o.optDouble("starAvg", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            starCount = o.optInt("starCount"),
            featuredOn = o.optString("featuredOn").takeIf { it.isNotBlank() && it != "null" },
            materials = materials
        )
    }
}
