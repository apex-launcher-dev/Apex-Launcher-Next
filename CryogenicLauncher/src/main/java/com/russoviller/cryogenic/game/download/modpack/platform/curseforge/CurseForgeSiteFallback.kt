package com.russoviller.cryogenic.game.download.modpack.platform.curseforge

import com.russoviller.cryogenic.game.version.installed.VersionFolders
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/**
 * Plano B do CurseForge para instalar modpacks sem chave da API:
 * - quando o espelho (MCIM) não responde, os dados do arquivo vêm da API pública do site
 *   (www.curseforge.com/api/v1/mods/{projeto}/files/{arquivo}), que não precisa de chave;
 * - todo link do CDN ganha alternativas (mediafilez e o link de download do site),
 *   então um 403 de um servidor do CDN não derruba a instalação inteira.
 */
object CurseForgeSiteFallback {
    private const val TAG = "CurseForgeSite"
    private const val SITE_API = "https://www.curseforge.com/api/v1/mods"

    class SiteFile(val fileName: String, val gameVersions: List<String>, val sha1: String?)

    /** Dados do arquivo pela API pública do site. FileNotFoundException = arquivo removido. */
    suspend fun fileInfo(projectId: Int, fileId: Int): SiteFile = withContext(Dispatchers.IO) {
        val conn = (URL("$SITE_API/$projectId/files/$fileId").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "gzip")
            setRequestProperty("User-Agent", "CryogenicLauncher (Android)")
        }
        try {
            val code = conn.responseCode
            if (code == 404) throw FileNotFoundException("CurseForge file $projectId/$fileId not found")
            if (code !in 200..299) throw IOException("HTTP $code from curseforge.com for $projectId/$fileId")
            val raw = if ("gzip".equals(conn.contentEncoding, true)) GZIPInputStream(conn.inputStream) else conn.inputStream
            val body = raw.bufferedReader().use { it.readText() }
            val data = JSONObject(body).optJSONObject("data")
                ?: throw FileNotFoundException("CurseForge file $projectId/$fileId was removed")
            val name = data.optString("fileName").takeIf { it.isNotBlank() }
                ?: throw IOException("No file name for $projectId/$fileId")
            val versions = data.optJSONArray("gameVersions")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }.orEmpty()
            val sha1 = data.optJSONArray("hashes")?.let { arr ->
                (0 until arr.length()).map { arr.optJSONObject(it) }.firstOrNull { it?.optInt("algo") == 1 }?.optString("value")
            }?.takeIf { it.isNotBlank() }
            Logger.info(TAG, "Resolved $projectId/$fileId from curseforge.com: $name")
            SiteFile(name, versions, sha1)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Pasta de destino sem saber a categoria do projeto: .jar ou arquivo com loader = mods;
     * shader (Iris/OptiFine) = shaderpacks; .zip sem loader = resourcepacks.
     */
    fun guessFolder(info: SiteFile): VersionFolders {
        val name = info.fileName.lowercase()
        val v = info.gameVersions.map { it.lowercase() }
        val loaders = listOf("fabric", "forge", "neoforge", "quilt")
        return when {
            name.endsWith(".jar") -> VersionFolders.MOD
            v.any { it == "iris" || it == "optifine" || it == "canvas" } -> VersionFolders.SHADERS
            name.endsWith(".zip") && v.none { it in loaders } -> VersionFolders.RESOURCE_PACK
            else -> VersionFolders.MOD
        }
    }

    /** Link de download do site (redireciona para o CDN certo, mesmo sem saber o nome do arquivo). */
    fun siteDownloadUrl(projectId: Int, fileId: Int) = "$SITE_API/$projectId/files/$fileId/download"

    /** Alternativas do CDN para o mesmo arquivo. */
    fun cdnUrls(fileId: Int, fileName: String): List<String> {
        val encoded = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
        val path = "files/${fileId / 1000}/${fileId % 1000}/$encoded"
        return listOf("https://edge.forgecdn.net/$path", "https://mediafilez.forgecdn.net/$path")
    }

    /** Junta os links que já existem com as alternativas, sem repetir. */
    fun withFallbacks(urls: List<String>, projectId: Int, fileId: Int, fileName: String?): List<String> {
        val extra = buildList {
            if (fileName != null) addAll(cdnUrls(fileId, fileName))
            add(siteDownloadUrl(projectId, fileId))
        }
        return (urls + extra).distinct()
    }
}
