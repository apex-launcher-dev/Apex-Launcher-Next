/*
 * Apex Launcher Next
 * Copyright (C) 2025-2026 Apex Team Launcher & contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.russoviller.cryogenic.game.horizon

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.launch.RuntimeMode
import com.russoviller.cryogenic.game.path.GamePathManager
import com.russoviller.cryogenic.game.version.installed.VersionConfig
import com.russoviller.cryogenic.game.version.installed.VersionsManager
import com.russoviller.cryogenic.ui.components.CryoButton
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.MarqueeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

const val HORIZON_DEFAULT_PROFILE_NAME = "26.3-Horizon"

object HorizonProfileHelper {

    /**
     * Creates a lightweight vanilla 26.3 profile (`26.3-Horizon`) configured for [RuntimeMode.HORIZON_RUST]
     * if no Horizon-enabled 26.3 profile exists yet, allowing users to run Horizon directly without
     * downloading legacy Java/LWJGL client jars.
     */
    suspend fun ensureDefaultHorizonProfile(): String = withContext(Dispatchers.IO) {
        val gameHome = GamePathManager.currentPath.value
        val existingHorizon = VersionsManager.versions.value.firstOrNull { ver ->
            ver.isValid() &&
                ver.getVersionInfo()?.minecraftVersion == HORIZON_VANILLA_VERSION &&
                ver.getRuntimeMode() == RuntimeMode.HORIZON_RUST
        }
        if (existingHorizon != null) {
            VersionsManager.saveVersion(existingHorizon)
            return@withContext existingHorizon.getVersionName()
        }

        val versionDir = File(VersionsManager.getVersionsHome(gameHome), HORIZON_DEFAULT_PROFILE_NAME).apply {
            mkdirs()
        }
        val jsonFile = File(versionDir, "$HORIZON_DEFAULT_PROFILE_NAME.json")
        if (!jsonFile.isFile || jsonFile.length() == 0L) {
            val descriptor = """
                {
                  "id": "$HORIZON_VANILLA_VERSION",
                  "type": "release",
                  "launchFor": {
                    "infos": [
                      { "name": "Minecraft", "version": "$HORIZON_VANILLA_VERSION" }
                    ]
                  },
                  "arguments": { "game": [] },
                  "libraries": []
                }
            """.trimIndent()
            jsonFile.writeText(descriptor)
        }

        val config = VersionConfig.parseConfig(versionDir).apply {
            runtimeMode = RuntimeMode.HORIZON_RUST
            if (versionSummary.isBlank()) {
                versionSummary = "Horizon Rust Native ($HORIZON_VANILLA_VERSION)"
            }
            save()
        }
        check(config.runtimeMode == RuntimeMode.HORIZON_RUST)

        VersionsManager.refresh("[HorizonProfile] ensureDefaultHorizonProfile", HORIZON_DEFAULT_PROFILE_NAME)
        HORIZON_DEFAULT_PROFILE_NAME
    }
}

@Composable
fun HorizonPrepareDialog(
    context: Context,
    onDismiss: () -> Unit,
    onPrepared: (String?) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<HorizonPrepareProgress?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val nativePresent = remember(refreshTick) { HorizonBridge.isNativeRuntimeAvailable(context) }
    val engineDataPresent = remember(refreshTick) { HorizonBridge.hasEngineDataAvailable(context) }
    val dataPrepared = remember(refreshTick) { HorizonBridge.isResourcesPrepared(context) }

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = {
            Text(
                text = stringResource(R.string.horizon_setup_dialog_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.horizon_setup_dialog_desc),
                    style = MaterialTheme.typography.bodySmall
                )

                val yes = stringResource(R.string.generic_yes)
                val no = stringResource(R.string.generic_no)
                Text(
                    text = "• libhorizon_android.so: ${if (nativePresent) yes else no}\n" +
                        "• engine-data.zip: ${if (engineDataPresent) yes else no}\n" +
                        "• Horizon 26.3 Data & Sound: ${if (dataPrepared) yes else no}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (dataPrepared) CryoGlassColors.Accent else MaterialTheme.colorScheme.onSurface
                )

                progress?.let { p ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(p.stageLabel.ifBlank { stringResource(R.string.horizon_preparing_default) })
                            if (p.totalBytes > 0L) {
                                val doneMb = p.doneBytes / (1024.0 * 1024.0)
                                val totalMb = p.totalBytes / (1024.0 * 1024.0)
                                append(String.format(" (%.1f / %.1f MiB)", doneMb, totalMb))
                            }
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                    if (p.fraction >= 0f) {
                        LinearProgressIndicator(
                            progress = { p.fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = CryoGlassColors.Accent
                    )
                }

                errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            CryoButton(
                enabled = !running && nativePresent && engineDataPresent,
                onClick = {
                    running = true
                    errorMessage = null
                    statusMessage = null
                    scope.launch {
                        val result = HorizonBridge.prepareHorizonData(context) { p ->
                            progress = p
                        }
                        result.onSuccess {
                            val profile = runCatching { HorizonProfileHelper.ensureDefaultHorizonProfile() }.getOrNull()
                            refreshTick++
                            statusMessage = context.getString(R.string.horizon_prepare_success, profile ?: HORIZON_VANILLA_VERSION)
                            running = false
                            onPrepared(profile)
                        }.onFailure { err ->
                            refreshTick++
                            errorMessage = err.message ?: context.getString(R.string.generic_error)
                            running = false
                        }
                    }
                }
            ) {
                MarqueeText(
                    text = stringResource(
                        if (dataPrepared) R.string.horizon_reverify_button
                        else R.string.horizon_prepare_button
                    )
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (dataPrepared && !running) {
                    OutlinedButton(
                        onClick = {
                            HorizonBridge.clearPreparedData(context)
                            refreshTick++
                            statusMessage = context.getString(R.string.horizon_cleared_status)
                            errorMessage = null
                        }
                    ) {
                        Text(text = stringResource(R.string.horizon_clear_data_button))
                    }
                }
                OutlinedButton(
                    enabled = !running,
                    onClick = onDismiss
                ) {
                    Text(text = stringResource(R.string.generic_close))
                }
            }
        }
    )
}
