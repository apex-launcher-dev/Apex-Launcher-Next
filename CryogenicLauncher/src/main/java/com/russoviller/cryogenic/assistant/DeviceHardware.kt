package com.russoviller.cryogenic.assistant

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import java.io.File

/**
 * O que o aparelho aguenta: RAM, CPU, GPU e uma nota que decide o tamanho do modelo de IA local.
 */
data class DeviceHardware(
    val totalRamGb: Float,
    val availableRamGb: Float,
    val cores: Int,
    val maxCpuGhz: Float,
    val soc: String,
    val gpu: String,
    val is64Bit: Boolean
) {
    enum class Tier { LOW, MID, HIGH }

    /**
     * LOW: até ~4 GB ou CPU fraca (modelo bem pequeno ou nuvem).
     * MID: 6–8 GB (modelo pequeno/médio).
     * HIGH: 10 GB+ com CPU forte (modelo maior).
     */
    val tier: Tier
        get() = when {
            !is64Bit -> Tier.LOW
            totalRamGb >= 9.5f && maxCpuGhz >= 2.8f && cores >= 8 -> Tier.HIGH
            totalRamGb >= 5.5f && maxCpuGhz >= 2.0f -> Tier.MID
            else -> Tier.LOW
        }

    /** IA local roda bem o bastante para ser a primeira escolha no modo automático? */
    val localIsFast: Boolean get() = tier != Tier.LOW

    fun summary(): String = buildString {
        append(String.format("%.1f GB RAM", totalRamGb))
        append(" · ").append(cores).append(" núcleos")
        if (maxCpuGhz > 0) append(String.format(" até %.1f GHz", maxCpuGhz))
        if (soc.isNotBlank()) append(" · ").append(soc)
        if (gpu.isNotBlank()) append(" · ").append(gpu)
    }

    companion object {
        @Volatile private var cached: DeviceHardware? = null

        /** Detecta uma vez (a GPU pede um contexto EGL rápido); chame fora da thread principal. */
        fun detect(context: Context): DeviceHardware = cached ?: run {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val cores = Runtime.getRuntime().availableProcessors()
            val maxKhz = (0 until cores).maxOfOrNull { i ->
                runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrDefault(0L)
            } ?: 0L
            val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL).filter { it.isNotBlank() && it != Build.UNKNOWN }.joinToString(" ")
            } else Build.HARDWARE.orEmpty()
            DeviceHardware(
                totalRamGb = mi.totalMem / 1_073_741_824f,
                availableRamGb = mi.availMem / 1_073_741_824f,
                cores = cores,
                maxCpuGhz = maxKhz / 1_000_000f,
                soc = soc,
                gpu = runCatching { queryGpu() }.getOrDefault(""),
                is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
            ).also { cached = it }
        }

        /** Nome da GPU com um contexto EGL de 1x1 que é destruído logo em seguida. */
        private fun queryGpu(): String {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return ""
            val v = IntArray(2)
            if (!EGL14.eglInitialize(display, v, 0, v, 1)) return ""
            //sem eglTerminate: no Android ele derrubaria os contextos do resto do app (o 3D da tela)
            run {
                val configs = arrayOfNulls<EGLConfig>(1); val num = IntArray(1)
                val attrs = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
                if (!EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, num, 0) || num[0] == 0) return ""
                val ctx = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
                val surf = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
                try {
                    if (!EGL14.eglMakeCurrent(display, surf, surf, ctx)) return ""
                    return GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
                } finally {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    EGL14.eglDestroySurface(display, surf)
                    EGL14.eglDestroyContext(display, ctx)
                }
            }
        }
    }
}
