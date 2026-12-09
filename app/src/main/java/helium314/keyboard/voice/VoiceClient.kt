package helium314.keyboard.voice

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import java.io.IOException

/** Claude cleanup, straight to Anthropic (official Java SDK). Speech to text is Google's, free. */
class VoiceClient(private val key: String) {

    data class Result(val text: String, val cost: Double)

    fun chat(model: String, system: String, user: String): Result {
        if (key.isBlank()) throw IOException("Add your Anthropic API key in Voice settings first.")
        val params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(2000L)
            .system(system)
            .addUserMessage(user)
            // low effort keeps dictation fast (both models think by default)
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            .build()
        try {
            val r = client(key).messages().create(params)
            val text = r.content().stream().flatMap { it.text().stream() }.map { it.text() }
                .toList().joinToString("").trim()
            val u = r.usage()
            val (inPrice, outPrice) = if (model == SONNET) 2.0 to 10.0 else 1.0 to 5.0 // $ per 1M tokens (Haiku price is an estimate)
            return Result(text, (u.inputTokens() * inPrice + u.outputTokens() * outPrice) / 1_000_000)
        } catch (e: UnauthorizedException) {
            throw IOException("Anthropic rejected the key. Check it in Voice settings.")
        } catch (e: PermissionDeniedException) {
            throw IOException("This key is not allowed to use $model.")
        } catch (e: RateLimitException) {
            throw IOException("Too many requests. Wait a moment and try again.")
        } catch (e: AnthropicServiceException) {
            throw IOException(if (e.statusCode() == 402 || e.statusCode() == 400 && "credit" in (e.message ?: ""))
                "Anthropic credit is used up. Add credit in the Anthropic Console." else "Claude error ${e.statusCode()}.")
        } catch (e: AnthropicIoException) {
            throw IOException("No internet connection to Claude.")
        }
    }

    companion object {
        const val HAIKU = "claude-haiku-5-5"
        const val SONNET = "claude-sonnet-5-5"
        private var cached: Pair<String, AnthropicClient>? = null

        /** One client per key, reused between messages (keeps the connection warm = faster). */
        private fun client(key: String): AnthropicClient =
            cached?.takeIf { it.first == key }?.second
                ?: AnthropicOkHttpClient.builder().apiKey(key).build().also { cached = key to it }
    }
}
