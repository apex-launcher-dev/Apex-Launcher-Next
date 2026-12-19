package com.russoviller.cryogenic.game.version.installed

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import com.russoviller.cryogenic.path.PathManager
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Miniaturas das imagens das versões.
 *
 * O ícone da versão (VersionIcon.png) pode ser uma imagem enorme (papel de parede, print). Decodificar
 * o arquivo inteiro em cada cartão deixava a lista/grade de versões lenta para mostrar as imagens.
 * Aqui cada imagem vira, uma única vez, uma miniatura pequena (até [MAX_SIDE] px) guardada no cache,
 * que é o que os cartões carregam. A chave leva caminho, data e tamanho do arquivo: trocou a imagem,
 * gera outra miniatura. GIF e WebP animado ficam com o arquivo original (para continuar animando).
 */
internal object VersionThumbs {
    private const val MAX_SIDE = 480
    private val memory = ConcurrentHashMap<String, File>()
    private val stills = ConcurrentHashMap<String, File>()
    private val locks = ConcurrentHashMap<String, Any>()

    private fun dir(): File = File(PathManager.DIR_CACHE, "version_thumbs").apply { mkdirs() }

    private fun hash(stamp: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(stamp.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Miniatura já pronta (sem tocar no disco), ou null. */
    fun cached(stamp: String): File? = memory[stamp]

    /** Quadro parado já pronto (sem tocar no disco), ou null. */
    fun cachedStill(stamp: String): File? = stills[stamp]

    /**
     * Imagem parada e pequena: para GIF/WebP animado é o primeiro quadro (aparece na hora enquanto
     * a animação, que é pesada, carrega por cima); para as outras é a própria miniatura.
     * Chamar fora da thread principal.
     */
    fun still(source: File, stamp: String): File {
        stills[stamp]?.let { return it }
        val shown = resolve(source, stamp)
        if (shown != source || !isAnimated(source)) {
            stills[stamp] = shown
            return shown
        }
        val lock = locks.getOrPut(stamp) { Any() }
        synchronized(lock) {
            stills[stamp]?.let { return it }
            val result = runCatching { buildStill(source, stamp) }.getOrNull() ?: source
            stills[stamp] = result
            return result
        }
    }

    private fun buildStill(source: File, stamp: String): File? {
        val out = File(dir(), hash(stamp) + ".still.webp")
        if (out.isFile && out.length() > 0) return out
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (maxOf(w, h) / (sample * 2) >= MAX_SIDE) sample *= 2
        //BitmapFactory lê só o primeiro quadro do GIF/WebP animado
        val bmp = BitmapFactory.decodeFile(source.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return writeWebp(bmp, out)
    }

    private fun writeWebp(bmp: Bitmap, out: File): File? {
        val tmp = File(out.parentFile, out.name + ".tmp")
        val ok = tmp.outputStream().buffered().use { stream ->
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            bmp.compress(format, 88, stream)
        }
        bmp.recycle()
        if (!ok || !tmp.renameTo(out)) {
            tmp.delete()
            return null
        }
        cleanup(keep = out)
        return out
    }

    /**
     * Arquivo para mostrar: a miniatura (gerando se preciso) ou o próprio arquivo quando ele é
     * animado/pequeno ou quando não deu para gerar. Chamar fora da thread principal.
     */
    fun resolve(source: File, stamp: String): File {
        memory[stamp]?.let { return it }
        val lock = locks.getOrPut(stamp) { Any() }
        synchronized(lock) {
            memory[stamp]?.let { return it }
            val result = runCatching { build(source, stamp) }.getOrNull() ?: source
            memory[stamp] = result
            return result
        }
    }

    private fun isAnimated(file: File): Boolean = runCatching {
        val head = ByteArray(40)
        val n = file.inputStream().use { it.read(head) }
        if (n >= 4 && head[0] == 'G'.code.toByte() && head[1] == 'I'.code.toByte() && head[2] == 'F'.code.toByte()) return true
        //WebP animado: RIFF....WEBPVP8X com a flag de animação
        n >= 21 && String(head, 0, 4, Charsets.US_ASCII) == "RIFF" && String(head, 8, 4, Charsets.US_ASCII) == "WEBP" &&
            String(head, 12, 4, Charsets.US_ASCII) == "VP8X" && (head[20].toInt() and 0x02) != 0
    }.getOrDefault(false)

    private fun build(source: File, stamp: String): File? {
        if (!source.isFile) return null
        if (isAnimated(source)) return source
        val out = File(dir(), hash(stamp) + ".webp")
        if (out.isFile && out.length() > 0) return out

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        //Já é pequena: usa o original
        if (maxOf(w, h) <= MAX_SIDE && source.length() <= 256 * 1024) return source

        var sample = 1
        while (maxOf(w, h) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeFile(source.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
        val bmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
                .also { if (it !== decoded) decoded.recycle() }
        } else decoded

        return writeWebp(bmp, out)
    }

    /** Apaga miniaturas antigas (o cache não cresce sem limite). */
    private fun cleanup(keep: File) {
        val files = dir().listFiles { f -> f.name.endsWith(".webp") } ?: return
        if (files.size <= 200) return
        files.sortedBy { it.lastModified() }.take(files.size - 150).forEach { if (it != keep) it.delete() }
    }
}
