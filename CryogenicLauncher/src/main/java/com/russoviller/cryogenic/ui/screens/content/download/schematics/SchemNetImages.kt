package com.russoviller.cryogenic.ui.screens.content.download.schematics

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.russoviller.cryogenic.path.PathManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Fotos dos schematics DENTRO DO JOGO.
 *
 * No processo do jogo, uma conexão HTTP interrompida no meio fecha o jogo (mesmo problema já
 * resolvido no painel de Texturas/Shaders). Rolando rápido, o carregador de imagens comum cancelava
 * dezenas de downloads de fotos que saíam da tela, e o jogo voltava para a tela inicial do celular.
 *
 * Aqui nenhuma conexão é cancelada: no máximo 3 downloads por vez, num escopo que nunca é cancelado.
 * A foto que saiu da tela antes de começar simplesmente não é baixada (sai da fila); a que já
 * começou termina e fica no cache. Bitmaps em RGB_565 no tamanho do cartão, cache pequeno na memória
 * e cache em disco para não baixar de novo.
 */
object SchemNetImages {
    private const val WORKERS = 3
    private const val MAX_BYTES = 10 * 1024 * 1024
    private const val DISK_LIMIT = 120L * 1024 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val cache = object : LruCache<String, ImageBitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 2
    }
    /** Fila: fotos que estão na tela esperando vaga (a mais recente é baixada primeiro). */
    private val wanted = LinkedHashMap<String, Triple<String, Int, Int>>()
    private val inFlight = HashSet<String>()
    /** Falhou: tenta de novo só depois de um tempo (ms da falha). */
    private val failed = HashMap<String, Long>()
    private var active = 0
    private var pruned = false

    /** Muda quando uma foto fica pronta (para recompor o cartão). */
    val ready = mutableStateMapOf<String, Boolean>()

    fun key(url: String, w: Int, h: Int) = "${w}x$h|$url"

    fun get(key: String): ImageBitmap? = cache.get(key)

    /** O cartão apareceu na tela. */
    fun want(url: String, w: Int, h: Int) {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return
        val k = key(url, w, h)
        synchronized(lock) {
            val fail = failed[k]
            if (fail != null && System.currentTimeMillis() - fail < 20_000) return
            if (cache.get(k) != null || k in inFlight) return
            wanted.remove(k)
            wanted[k] = Triple(url, w, h)
        }
        pump()
    }

    /** O cartão saiu da tela: se ainda não começou, nem baixa. (O que já começou nunca é cancelado.) */
    fun unwant(key: String) {
        synchronized(lock) { wanted.remove(key) }
    }

    fun clearMemory() { cache.evictAll() }

    private fun pump() {
        while (true) {
            val next: Pair<String, Triple<String, Int, Int>> = synchronized(lock) {
                if (active >= WORKERS || wanted.isEmpty()) return
                val last = wanted.entries.last()
                wanted.remove(last.key)
                inFlight += last.key
                active++
                last.key to last.value
            }
            val (k, req) = next
            scope.launch {
                val bmp = runCatching { fetch(req.first, req.second, req.third) }.getOrNull()
                synchronized(lock) {
                    inFlight -= k
                    active--
                    if (bmp != null) { cache.put(k, bmp); failed.remove(k) } else failed[k] = System.currentTimeMillis()
                }
                launch(Dispatchers.Main) { ready[k] = bmp != null }
                pump()
            }
        }
    }

    private fun dir(): File = File(PathManager.DIR_IMAGE_CACHE, "schematics_game").apply { mkdirs() }

    private fun fetch(url: String, w: Int, h: Int): ImageBitmap? {
        val d = dir()
        if (!pruned) { pruned = true; runCatching { prune(d) } }
        val file = File(d, sha1(url))
        val bytes = if (file.isFile && file.length() > 0) file.readBytes() else download(url).also { b ->
            runCatching {
                val tmp = File(d, file.name + ".tmp")
                tmp.writeBytes(b)
                if (!tmp.renameTo(file)) tmp.delete()
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    }

    /** Download completo (sem cancelamento), seguindo redirecionamentos. */
    private fun download(url: String): ByteArray {
        var current = url
        repeat(5) {
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "CryogenicLauncher")
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: throw IOException("Redirect without location")
                    current = URL(URL(current), location).toString()
                    if (!current.startsWith("https://") && !current.startsWith("http://")) throw IOException("Bad redirect")
                    return@repeat
                }
                if (code !in 200..299) throw IOException("HTTP $code")
                conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > MAX_BYTES) throw IOException("Image too large")
                    }
                    return out.toByteArray()
                }
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private fun prune(d: File) {
        val files = d.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= DISK_LIMIT) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= DISK_LIMIT * 3 / 4) break
            total -= f.length(); f.delete()
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
