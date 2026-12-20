package io.heapy.tgpt.openai

import com.openai.client.OpenAIClient
import com.openai.core.MultipartField
import com.openai.models.Reasoning
import com.openai.models.ReasoningEffort
import com.openai.models.audio.transcriptions.TranscriptionCreateParams
import com.openai.models.responses.Response
import com.openai.models.responses.ResponseCreateParams
import java.io.InputStream
import io.heapy.komok.tech.logging.Logger
import io.heapy.tgpt.infra.Loom
import io.heapy.tgpt.infra.configuration.OpenAiConfiguration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.jvm.optionals.getOrNull

class OpenAiService(
    private val client: OpenAIClient,
    private val configuration: OpenAiConfiguration,
) {
    val systemPrompt: String get() = configuration.systemPrompt
    val webSearchEnabled: Boolean get() = configuration.webSearchEnabled

    suspend fun createResponse(
        params: ResponseCreateParams,
    ): Response {
        return withContext(Dispatchers.Loom) {
            log.info("Calling responses API with model ${configuration.model}")
            client.responses().create(
                params.toBuilder()
                    .reasoning(Reasoning.builder().effort(ReasoningEffort.MEDIUM).build())
                    .build()
            )
        }
    }

    suspend fun transcribe(
        audioBytes: ByteArray,
    ): String {
        return withContext(Dispatchers.Loom) {
            log.info("Calling Whisper transcription")
            val params = TranscriptionCreateParams.builder()
                .model(configuration.whisperModel)
                .file(
                    MultipartField.builder<InputStream>()
                        .value(audioBytes.inputStream())
                        .filename("audio.ogg")
                        .build()
                )
                .build()
            client.audio().transcriptions().create(params).asTranscription().textOrThrow()
        }
    }

    fun model(): String = configuration.model

    fun maxTokens(): Int = configuration.maxTokens

    private companion object : Logger()
}

internal fun Response.outputText(): String? =
    output().getOrNull().orEmpty().asSequence()
        .filter { it.isMessage() }
        .flatMap { it.asMessage().content().getOrNull().orEmpty() }
        .filter { it.isOutputText() }
        .joinToString("") { it.asOutputText().text().orElse("") }
        .ifBlank { null }

internal data class TokenUsage(val input: Int, val output: Int, val total: Int)

internal fun Response.tokenUsage(): TokenUsage? {
    val usage = usage().getOrNull() ?: return null
    val input = usage.inputTokens().getOrNull()?.toInt() ?: return null
    val output = usage.outputTokens().getOrNull()?.toInt() ?: return null
    return TokenUsage(input, output, usage.totalTokens().getOrNull()?.toInt() ?: (input + output))
}
