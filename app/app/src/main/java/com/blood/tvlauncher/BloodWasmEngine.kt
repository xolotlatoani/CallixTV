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

/**
 * Pure-JVM WebAssembly bridge that runs CallixTV's compiled Blood (`wasm32-wasi`) core engine
 * inside the Chicory runtime.
 *
 * Running the Blood module via Chicory lets a single universal APK execute natively on both
 * 32-bit (`armeabi-v7a`) and 64-bit (`arm64-v8a`) Android TV devices. Note that the Blood
 * binary must be compiled with `-mno-simd128` (`BLOOD_CPU=generic`) for Chicory compatibility.
 */
class BloodWasmEngine(private val context: Context) {
    private val module: WasmModule? by lazy {
        runCatching {
            context.assets.open(EngineConfig.WASM_ASSET_FILENAME).use { stream ->
                Parser.parse(stream)
            }
        }.onFailure { err ->
            Log.e("BloodWasmEngine", "Failed to load ${EngineConfig.WASM_ASSET_FILENAME}", err)
        }.getOrNull()
    }

    fun computeHomeState(
        profile: ProfileInfo,
        hour: Int,
        minute: Int,
        weather: WeatherInfo,
        calendar: List<CalendarEvent>,
        apps: List<InstalledApp>,
        watchNext: List<WatchNextItem>,
        geminiCards: List<InsightCard>,
        moviePicks: List<MoviePick>,
        categoryFilter: String,
        query: String
    ): HomeUiState {
        val lookup = apps.associateBy { it.packageName }
        val inputJson = LauncherJson.encodeEngineInput(
            profile = profile,
            hour = hour,
            minute = minute,
            weather = weather,
            calendar = calendar,
            apps = apps,
            watchNext = watchNext,
            geminiCards = geminiCards,
            moviePicks = moviePicks,
            categoryFilter = categoryFilter,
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
                        if (exit.exitCode() != EngineConfig.WASM_SUCCESS_EXIT_CODE) throw exit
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

        val fallbackGreeting = when {
            hour < EngineConfig.MORNING_END_HOUR -> "Good morning, ${profile.name}"
            hour < EngineConfig.AFTERNOON_END_HOUR -> "Good afternoon, ${profile.name}"
            else -> "Good evening, ${profile.name}"
        }
        return HomeUiState(
            greeting = fallbackGreeting,
            subtitle = "${profile.email.ifBlank { "Local Profile" }}  •  ${apps.size} apps",
            engineBadge = EngineConfig.ENGINE_BADGE_FALLBACK,
            insights = geminiCards,
            moviePicks = moviePicks,
            playNext = watchNext,
            pinnedApps = apps.take(EngineConfig.FALLBACK_PINNED_APPS_LIMIT),
            apps = apps,
            totalApps = apps.size,
            pendingTitles = watchNext.size
        )
    }
}
