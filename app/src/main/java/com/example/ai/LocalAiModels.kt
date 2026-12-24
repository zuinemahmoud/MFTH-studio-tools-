package com.example.ai

enum class LocalServerProtocol(
    val id: String,
    val label: String,
    val modelsPath: String,
    val chatPath: String,
) {
    OLLAMA("ollama", "Ollama", "/api/tags", "/api/chat"),
    OPENAI_COMPAT("openai_lan", "LM Studio / OpenAI LAN", "/v1/models", "/v1/chat/completions");

    companion object {
        fun fromId(id: String): LocalServerProtocol = entries.firstOrNull { it.id == id } ?: OLLAMA
    }
}

data class LanServerConfig(
    val protocol: LocalServerProtocol = LocalServerProtocol.OLLAMA,
    val baseUrl: String = "",
    val modelId: String = "",
)

data class LanProbeResult(
    val reachable: Boolean,
    val latencyMs: Long = 0L,
    val discoveredModels: List<String> = emptyList(),
    val errorMessage: String? = null,
)

data class DeviceAiCapability(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val cpuCores: Int,
    val freeStorageMb: Long,
    val verdictTitle: String,
    val verdictDetail: String,
    val suitableForSmallModel: Boolean,
)

data class RegisteredLocalModel(
    val name: String,
    val sizeMb: Long,
    val sha256Short: String,
    val formatLabel: String,
)
