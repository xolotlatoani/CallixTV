package com.blood.tvlauncher

import android.content.Context
import android.util.Log
import com.dylibso.chicory.runtime.ImportValues
import com.dylibso.chicory.runtime.Instance
import com.dylibso.chicory.wasi.WasiExitException
import com.dylibso.chicory.wasi.WasiOptions
import com.dylibso.chicory.wasi.WasiPreview1
import com.dylibso.chicory.wasm.Parser
import com.dylibso.chicory.wasm.WasmModule
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class BloodWasmEngine(private val context: Context) {
    private val module: WasmModule? by lazy {
        runCatching {
            context.assets.open("launcher_engine.wasm").use { stream ->
                Parser.parse(stream)
            }
        }.onFailure { err ->
            Log.e("BloodWasmEngine", "Failed to load launcher_engine.wasm", err)
        }.getOrNull()
    }

    fun computeHomeState(
        profile: ProfileInfo,
        hour: Int,
        apps: List<InstalledApp>,
        watchNext: List<WatchNextItem>,
        geminiCards: List<InsightCard>,
        query: String
    ): HomeUiState {
        val lookup = apps.associateBy { it.packageName }
        val inputJson = LauncherJson.encodeEngineInput(
            profile = profile,
            hour = hour,
            apps = apps,
            watchNext = watchNext,
            geminiCards = geminiCards,
            query = query
        )

        val wasm = module
        if (wasm != null) {
            val result = runCatching {
                val stdin = ByteArrayInputStream(inputJson.toByteArray(StandardCharsets.UTF_8))
                val stdout = ByteArrayOutputStream()
                val stderr = ByteArrayOutputStream()
                val options = WasiOptions.builder()
                    .withStdin(stdin)
                    .withStdout(stdout)
                    .withStderr(stderr)
                    .build()

                WasiPreview1.builder().withOptions(options).build().use { wasi ->
                    val imports = ImportValues.builder()
                        .addFunction(*wasi.toHostFunctions())
                        .build()
                    try {
                        Instance.builder(wasm)
                            .withImportValues(imports)
                            .build()
                    } catch (exit: WasiExitException) {
                        if (exit.exitCode() != 0) throw exit
                    }
                }
                stdout.toString(StandardCharsets.UTF_8.name()).trim()
            }.onFailure { err ->
                Log.e("BloodWasmEngine", "WASM execution error", err)
            }.getOrNull()

            if (!result.isNullOrBlank() && result.startsWith("{") && !result.contains("\"error\"")) {
                return LauncherJson.decodeEngineOutput(result, lookup)
            }
        }

        // Safe fallback if WASM asset is missing during early dev
        val fallbackGreeting = when {
            hour < 12 -> "Good morning, ${profile.name}"
            hour < 18 -> "Good afternoon, ${profile.name}"
            else -> "Good evening, ${profile.name}"
        }
        return HomeUiState(
            greeting = fallbackGreeting,
            subtitle = "${profile.email.ifBlank { "Local Profile" }}  |  ${apps.size} apps",
            engineBadge = "Fallback (WASM unavailable)",
            insights = geminiCards.ifEmpty {
                listOf(
                    InsightCard(
                        tag = "FOR YOU",
                        title = "Welcome, ${profile.name}",
                        body = "Add a Gemini API key in Settings to generate personalized cards."
                    )
                )
            },
            playNext = watchNext,
            apps = apps,
            totalApps = apps.size,
            pendingTitles = watchNext.size
        )
    }
}
