package com.russoviller.cryogenic.cmod

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.russoviller.cryogenic.game.path.getVersionsHome
import com.russoviller.cryogenic.game.version.installed.Version
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/**
 * API 4: texturas do jogo para os ícones de itens e efeitos (widgets de HUD das skins e
 * CryoCanvas#item). Lidas do jar da versão (e dos jars da pasta mods para itens de mods), sem
 * mexer em nada do jogo. Pixel art: o desenho usa sem suavizar.
 */
object CmodGameAssets {
    private val lock = Any()
    private var jars: List<File> = emptyList()
    private val open = HashMap<File, ZipFile?>()
    private val cache = object : LruCache<String, Bitmap>(320) {}
    private val missing = HashSet<String>()

    /** Antes da partida (thread de fundo): acha o jar com as texturas e os mods. */
    fun prepare(version: Version, gameHome: String) {
        close()
        val out = ArrayList<File>()
        val versions = File(getVersionsHome(gameHome))
        var name: String? = version.getVersionName()
        var guard = 0
        while (name != null && guard++ < 8) {
            val jar = File(versions, "$name/$name.jar")
            if (jar.isFile && jar.length() > 1024 * 1024) out += jar
            val json = File(versions, "$name/$name.json")
            name = if (json.isFile) runCatching { JSONObject(json.readText()).optString("inheritsFrom") }.getOrNull()?.takeIf { it.isNotEmpty() && it != name } else null
        }
        val mods = File(version.getGameDir(), "mods").listFiles { f -> f.isFile && f.name.endsWith(".jar") }?.sortedBy { it.name }.orEmpty()
        synchronized(lock) { jars = out + mods.take(400) }
    }

    /** Testes/prévias: jars com texturas. */
    internal fun testJars(list: List<File>) = synchronized(lock) { jars = list }

    fun close() = synchronized(lock) {
        open.values.forEach { runCatching { it?.close() } }
        open.clear()
        cache.evictAll()
        missing.clear()
        jars = emptyList()
    }

    private fun read(path: String, vanillaOnly: Boolean): Bitmap? {
        val list = synchronized(lock) { jars }
        for (jar in list) {
            if (vanillaOnly && jar.parentFile?.name == "mods") continue
            val zip = synchronized(lock) { open.getOrPut(jar) { runCatching { ZipFile(jar) }.getOrNull() } } ?: continue
            val entry = zip.getEntry(path) ?: continue
            if (entry.size > 2L * 1024 * 1024) continue
            val bmp = runCatching { zip.getInputStream(entry).use { BitmapFactory.decodeStream(it) } }.getOrNull() ?: continue
            //textura animada (tira vertical): só o primeiro quadro
            return if (bmp.height > bmp.width && bmp.height % bmp.width == 0) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.width) else bmp
        }
        return null
    }

    private fun lookup(key: String, paths: List<String>, vanillaOnly: Boolean): Bitmap? {
        cache.get(key)?.let { return it }
        synchronized(lock) { if (key in missing) return null }
        for (p in paths) {
            val b = read(p, vanillaOnly)
            if (b != null) {
                cache.put(key, b)
                return b
            }
        }
        synchronized(lock) { missing += key }
        return null
    }

    /** Ícone de um item ("minecraft:diamond_sword" ou "diamond_sword"). */
    fun item(id: String): Bitmap? {
        val ns = id.substringBefore(':', "minecraft").ifEmpty { "minecraft" }
        val path = id.substringAfter(':')
        if (path.isEmpty() || path.contains("..")) return null
        val base = "assets/$ns/textures"
        val names = listOf(path, "${path}_standby", "${path}_00", "${path}_side", "${path}_front", "${path}_top")
        val paths = names.map { "$base/item/$it.png" } + names.map { "$base/block/$it.png" } +
            //texturas antigas (1.12-)
            listOf("$base/items/$path.png", "$base/blocks/$path.png")
        return lookup("i:$ns:$path", paths, vanillaOnly = ns == "minecraft")
    }

    /** Ícone de um efeito ("minecraft:speed"). */
    fun effect(id: String): Bitmap? {
        val ns = id.substringBefore(':', "minecraft").ifEmpty { "minecraft" }
        val path = id.substringAfter(':')
        if (path.isEmpty() || path.contains("..")) return null
        return lookup("e:$ns:$path", listOf("assets/$ns/textures/mob_effect/$path.png"), vanillaOnly = ns == "minecraft")
    }

    /** PNG de um mod ("menu/<nome>" ou "assets/<nome>"). */
    fun modImage(modId: String, name: String): Bitmap? {
        val key = "m:$modId:$name"
        cache.get(key)?.let { return it }
        synchronized(lock) { if (key in missing) return null }
        val f = CmodSkins.modFile(CmodPaths.modDir(modId), name)
        val bmp = f?.takeIf { it.length() < 8L * 1024 * 1024 }?.let { file ->
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 512 || bounds.outHeight / (sample * 2) >= 512) sample *= 2
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
        if (bmp == null) synchronized(lock) { missing += key } else cache.put(key, bmp)
        return bmp
    }
}
