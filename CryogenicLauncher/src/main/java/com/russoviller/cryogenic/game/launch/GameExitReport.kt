package com.russoviller.cryogenic.game.launch

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import com.russoviller.cryogenic.path.PathManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Quando o Android encerra o processo do jogo (falta de RAM, crash nativo no driver/renderizador,
 * sinal do sistema), nada chega ao latest_game.log: o jogo só some e volta para a tela inicial.
 *
 * O processo do jogo marca o começo da partida ([markSessionStart]). Quando o Launcher volta à tela,
 * [check] pergunta ao Android (API 30+) como o processo ":game" terminou. Se foi encerrado à força,
 * o motivo é escrito no fim do latest_game.log daquela partida e em logs/last_game_exit.log,
 * e [Result] é devolvido para o Launcher mostrar a tela de erro.
 */
object GameExitReport {
    private const val TAG = "GameExitReport"
    private const val SESSION_FILE = "cryo_game_session.txt"
    private const val GAME_PROCESS = ":game"

    enum class Kind { LOW_MEMORY, NATIVE_CRASH, OTHER }

    data class Result(val kind: Kind, val reason: String, val logPath: String)

    private fun sessionFile(context: Context) = File(context.filesDir, SESSION_FILE)

    /** Chamado no processo do jogo, logo depois do LoggerBridge.start. */
    fun markSessionStart(context: Context, logFile: File) {
        runCatching {
            sessionFile(context).writeText("${System.currentTimeMillis()}\n${logFile.absolutePath}\n")
        }.onFailure { Log.w(TAG, "markSessionStart", it) }
    }

    /** Chamado no processo principal (Launcher em primeiro plano). Devolve o motivo só uma vez por partida. */
    fun check(context: Context): Result? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val marker = sessionFile(context)
        if (!marker.exists()) return null
        return runCatching {
            val lines = marker.readLines()
            val start = lines.getOrNull(0)?.trim()?.toLongOrNull()
            val logPath = lines.getOrNull(1)?.trim().orEmpty()
            if (start == null || logPath.isEmpty()) {
                marker.delete(); return null
            }
            val am = context.getSystemService(ActivityManager::class.java) ?: return null
            //o jogo ainda está aberto (a pessoa só voltou ao Launcher): nada a fazer por enquanto
            val alive = am.runningAppProcesses.orEmpty().any { it.processName.endsWith(GAME_PROCESS) }
            if (alive) return null

            val info = am.getHistoricalProcessExitReasons(context.packageName, 0, 16)
                .filter { it.processName.endsWith(GAME_PROCESS) && it.timestamp >= start }
                .maxByOrNull { it.timestamp }
            marker.delete()
            info ?: return null

            val kind = when (info.reason) {
                ApplicationExitInfo.REASON_LOW_MEMORY -> Kind.LOW_MEMORY
                ApplicationExitInfo.REASON_CRASH_NATIVE -> Kind.NATIVE_CRASH
                ApplicationExitInfo.REASON_CRASH,
                ApplicationExitInfo.REASON_SIGNALED,
                ApplicationExitInfo.REASON_ANR,
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
                ApplicationExitInfo.REASON_DEPENDENCY_DIED,
                ApplicationExitInfo.REASON_OTHER,
                ApplicationExitInfo.REASON_UNKNOWN -> Kind.OTHER
                //EXIT_SELF (saída normal ou já tratada pela tela de erro), USER_REQUESTED, USER_STOPPED,
                //PERMISSION_CHANGE, PACKAGE_UPDATED...: não é um fechamento inesperado
                else -> return null
            }
            val reason = reasonName(info.reason)
            writeReport(context, info, kind, reason, start, File(logPath))
            Result(kind, reason, logPath)
        }.onFailure {
            Log.w(TAG, "check", it)
            marker.delete()
        }.getOrNull()
    }

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        else -> "UNKNOWN ($reason)"
    }

    private fun writeReport(
        context: Context,
        info: ApplicationExitInfo,
        kind: Kind,
        reason: String,
        start: Long,
        logFile: File
    ) {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val mem = runCatching {
            val mi = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(mi)
            "${mi.totalMem / 1048576} MB total, ${mi.availMem / 1048576} MB free now"
        }.getOrDefault("?")
        val text = buildString {
            appendLine()
            appendLine("==================== Apex Launcher ====================")
            appendLine("The game process was closed by Android (no Java crash report).")
            appendLine("Reason: $reason")
            when (kind) {
                Kind.LOW_MEMORY -> appendLine("Meaning: the system ran out of RAM and killed the game.")
                Kind.NATIVE_CRASH -> appendLine("Meaning: native crash (graphics driver, renderer or a native library).")
                Kind.OTHER -> Unit
            }
            appendLine("Status/signal: ${info.status}")
            info.description?.takeIf { it.isNotBlank() }?.let { appendLine("Description: $it") }
            appendLine("Started: ${fmt.format(Date(start))}")
            appendLine("Ended: ${fmt.format(Date(info.timestamp))}")
            appendLine("Game memory at exit: PSS ${info.pss / 1024} MB, RSS ${info.rss / 1024} MB")
            appendLine("Device RAM: $mem")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("SoC: ${if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else Build.HARDWARE}")
            if (kind == Kind.NATIVE_CRASH) {
                val details = tombstoneLines(info)
                if (details.isNotEmpty()) {
                    appendLine("Native crash details:")
                    details.forEach { appendLine("  $it") }
                }
            }
            appendLine("=============================================================")
        }
        runCatching { if (logFile.isFile) logFile.appendText(text) }
            .onFailure { Log.w(TAG, "append to game log", it) }
        runCatching {
            File(PathManager.DIR_LAUNCHER_LOGS, "last_game_exit.log").apply {
                parentFile?.mkdirs()
                writeText("Game log: ${logFile.absolutePath}\n$text")
            }
        }.onFailure { Log.w(TAG, "write last_game_exit.log", it) }
    }

    /**
     * O tombstone (Android 12+) vem em protobuf; em vez de decodificá-lo, guardamos os trechos de texto
     * que importam: sinal, mensagem de abort e as bibliotecas/funções da pilha.
     */
    private fun tombstoneLines(info: ApplicationExitInfo): List<String> = runCatching {
        val bytes = info.traceInputStream?.use { it.readBytes() } ?: return emptyList()
        val keep = Regex("""\.so\b|SIG[A-Z]{3,}|[Aa]bort|fault|Fatal|JNI|null pointer|Cause""")
        val out = LinkedHashSet<String>()
        val sb = StringBuilder()
        fun flush() {
            if (sb.length >= 6) {
                val s = sb.toString().trim()
                if (keep.containsMatchIn(s)) out.add(s.take(300))
            }
            sb.setLength(0)
        }
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 0x20..0x7E) sb.append(c.toChar()) else flush()
            if (out.size >= 80) break
        }
        flush()
        out.toList()
    }.getOrDefault(emptyList())
}
