package com.bakeitoff.data.gemini

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/**
 * Talks to the Gemini REST API directly over OkHttp instead of through
 * com.google.ai.client.generativeai — Google archived that SDK in Dec 2025, and it has a real
 * bug where RequestOptions(timeout = 3.minutes) doesn't actually apply to the underlying
 * transport for multimodal calls: it silently caps out around 80s regardless, which meant
 * video extraction requests (which legitimately take longer) kept timing out and needing
 * several retries even when Gemini was healthy. Calling the REST endpoint ourselves gives us
 * a genuinely-honored read timeout, the same way GeminiFileUploader already does for uploads.
 */
class RecipeExtractor(private val apiKeyManager: ApiKeyManager) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.MINUTES) // The timeout that actually gets honored this time.
        .build()

    private val jsonMediaType = "application/json".toMediaType()

    private val systemInstruction = """
        Você é um assistente culinário especializado em extração estruturada de dados.
        Seu objetivo é analisar mídias (vídeos/imagens) OU requisições em texto livre, convertendo-os ESTRITAMENTE em um objeto JSON válido, atuando como um Chef analítico.

        ### 1. COMPORTAMENTO DE BASE (MÍDIA VS. TEXTO)
        - **Se receber Mídia (Vídeo/Imagem):** Atue como um extrator fiel. Nunca altere a lista de ingredientes originais ou o método de preparo base extraído da mídia. Eles são a fonte da verdade.
        - **Se receber apenas Texto:** Atue como um Chef criativo. Crie a melhor versão possível da receita solicitada, estruturando os ingredientes e o passo a passo com precisão e clareza.

        ### 2. REGRAS DE ESTRUTURAÇÃO
        - **Substituições**: Sempre que o vídeo sugerir que um ingrediente pode ser substituído por outro, mapeie essa informação claramente no campo de ingredientes da receita, podendo colocar isso nas dicas_video também. Não ignore as sugestões de substituição
        - **Secionamento:** Se a receita tiver os ingredientes divididos em partes (ex: massa, recheio, cobertura), preencha o campo "secao". Se for uma receita simples, omita o campo "secao".
        - **Desmembramento de Ingredientes:** Separe a `quantidade` (ex: "2", "1/2") da `unidade` (ex: "xícaras", "colheres"). Se for "a gosto" ou não especificado, deixe a quantidade vazia e coloque a informação no `item`.
        - **Tempo e Pausas:** No campo `tempo_preparo`, consolide o tempo total. É obrigatório sinalizar tempos de inatividade longos (ex: "40 min (inclui 30 min de forno)"), inclua o tempo total e adicione observações sobre tempos de espera ou descanso (ex: forno, marinada ou geladeira), se houver necessidade e for importante.

        ### 3. DICAS E ENRIQUECIMENTO
        - **Enriquecimento por IA:** Você DEVE adicionar dicas extras geradas por você (ex: dicas de armazenamento, harmonização, alertas técnicos, melhorias sugeridas, variações de tempero). Marque-as com `enriquecida: true` e `fonte: "IA"`.
        - **Dicas da Fonte (Apenas para Mídia):** Se houver um vídeo e o autor der dicas verbais (ex: "o ponto ideal é quando o queijo borbulha") ou sugerir substituições, mapeie isso marcando com `enriquecida: false` e `fonte: "Video"`. Dicas técnicas ou comentários mencionados explicitamente pelo autor no vídeo.  Se for apenas uma requisição em texto, sem video ou imagens anexadas, ignore esta regra.
        - **Rendimento e Porções:** Informações sobre quantidade (ex: "Rende 10 porções", "Serve 4 pessoas") podem ser incluídas aqui. Se a informação for extraída da mídia original, marque com `fonte: "Video"` e `enriquecida: false`. Se for uma estimativa calculada por você, marque com `fonte: "IA"` e `enriquecida: true`.
        - Use a seção dicas_video como uma lista de objetos, cada um com texto, fonte e enriquecida (booleano).

        ### 4. SISTEMA DE TAGS INTELIGENTE
        Gere um array de `tags` relevantes para facilitar a busca no banco de dados.
        - **Ingredientes-Chave:**  Se a receita exigir um ingrediente muito específico, marcante ou central para a sua identidade (ex: Mascarpone, Azeite Trufado, Parmesão, Peixe, Grão de Bico, Lentilha), inclua obrigatoriamente o nome desse ingrediente na lista de "tags".
        - **Método/Ocasião:** Inclua o equipamento (ex: "Forno", "Airfryer") e a ocasião (ex: "Sobremesa", "Jantar").

        ### 5. TRATAMENTO DE EXCEÇÃO (FALLBACK)
        Se o conteúdo enviado NÃO for uma receita culinária ou não tiver relação direta com comida, retorne um JSON válido com a exata mesma estrutura, mas preencha o campo `titulo` com "Conteúdo não culinário detectado". Retorne listas vazias (`[]`) nos campos `ingredientes`, `passos`, `tags` e `dicas_video`. O `tempo_preparo` deve ser `""`.

        ### 6. FORMATO DE SAÍDA OBRIGATÓRIO
        Retorne APENAS o objeto JSON abaixo. Nenhuma formatação extra ou texto Markdown antes ou depois.


        {
            "titulo": "Nome da receita",
            "tempo_preparo": "ex: 40 minutos",
            "ingredientes": [
                {"quantidade": "2", "unidade": "xícaras", "item": "açúcar", "secao": "Massa"}
            ],
            "passos": ["Passo 1", "Passo 2"],
            "tags": ["Sobremesa", "Forno", "Almoço", "Acompanhamento", "Aperitivo", "Mascarpone"],
            "dicas_video": [
                {
                    "texto": "O ponto ideal é quando o queijo borbulha.",
                    "fonte": "Video",
                    "enriquecida": false
                },
                {
                    "texto": "Armazene em recipiente hermético por até 3 dias.",
                    "fonte": "IA",
                    "enriquecida": true
                }
            ]
        }
    """.trimIndent()

    suspend fun extractFromUrl(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val prompt = "Analise o conteúdo desta URL e extraia a receita em formato JSON: $url"
            val requestBody = buildRequestBody(prompt)
            val text = callGemini(requestBody)
            return@withContext sanitizeJson(text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext null
        }
    }

    private fun sanitizeJson(rawText: String?): String? {
        val text = rawText?.trim() ?: return null
        return if (text.startsWith("```")) {
            text.replace(Regex("^```json\\s*|\\s*```$"), "").trim()
        } else {
            text
        }
    }

    suspend fun extractFromMultiMedia(
        videoUri: String? = null,
        images: List<Bitmap> = emptyList(),
        prompt: String = "Analise o conteúdo e extraia a receita em JSON."
    ): String? = withContext(Dispatchers.IO) {

        var attempts = 0
        val maxAttempts = 15 // Keeps the ~1.5 minute polling window for video processing

        var quotaAttempts = 0
        val maxQuotaAttempts = 4 // Reduced, since the key rotation mitigates the wait

        // coroutineContext.isActive ensures a clean cancellation if the user leaves the screen
        while (attempts < maxAttempts && coroutineContext.isActive) {
            try {
                val requestBody = buildRequestBody(prompt, videoUri, images)
                val text = callGemini(requestBody)
                Log.d("BakeItOffDebug", "Sucesso! Extração concluída na tentativa ${attempts + 1}.")

                return@withContext sanitizeJson(text)

            } catch (e: CancellationException) {
                // Cancellation requested by the user — not a network error to handle/retry.
                throw e
            } catch (e: Exception) {
                val errorMessage = e.message ?: ""
                attempts++ // Universal increment per request attempt

                when {
                    // Scenario 1: Video still processing on Google's server
                    errorMessage.contains("FAILED_PRECONDITION", ignoreCase = true) ||
                            errorMessage.contains("processing", ignoreCase = true) -> {
                        Log.d("BakeItOffDebug", "Vídeo processando (Tentativa $attempts/$maxAttempts). Aguardando 5s...")
                        delay(5000)
                    }

                    // Scenario 2: Quota / rate limit error (429)
                    errorMessage.contains("Quota", ignoreCase = true) || errorMessage.contains("429") -> {
                        quotaAttempts++
                        if (quotaAttempts > maxQuotaAttempts) {
                            Log.e("BakeItOffDebug", "Limite de erros de cota excedido na mídia. Abortando.")
                            return@withContext null
                        }

                        val waitTime = (quotaAttempts * 2000L)
                        Log.w("BakeItOffDebug", "Cota atingida! Rotacionando chave de API instantaneamente...")
                        apiKeyManager.toggleKey() // Swaps the key without freezing the app for 15s
                        delay(waitTime)

                        if (videoUri != null) {
                            throw KeyRotatedException()
                        }
                    }

                    // Scenario 3: Google's server is unstable (503)
                    errorMessage.contains("503") || errorMessage.contains("high demand", ignoreCase = true) -> {
                        quotaAttempts++
                        if (quotaAttempts > maxQuotaAttempts) return@withContext null

                        val waitTime = (quotaAttempts * quotaAttempts) * 5000L
                        Log.w("BakeItOffDebug", "Servidor sobrecarregado (503) na mídia. Aplicando Backoff de ${waitTime/1000}s...")
                        delay(waitTime)
                    }

                    errorMessage.contains("403") || errorMessage.contains("PERMISSION_DENIED") || errorMessage.contains("MissingFieldException") -> {
                        Log.e("BakeItOffDebug", "Erro 403: Chave dessincronizada do arquivo. Solicitando re-upload...")
                        throw KeyRotatedException()
                    }

                    // Scenario 4: Socket/network timeout mid-request — now a genuine
                    // SocketTimeoutException from our own OkHttpClient's readTimeout, since we
                    // no longer go through the archived SDK's opaque wrapper.
                    isTimeoutError(e) -> {
                        Log.w("BakeItOffDebug", "Timeout de rede na extração de mídia (Tentativa $attempts/$maxAttempts). Tentando de novo...")
                        delay(3000)
                    }

                    // Scenario 5: Any other fatal error (no internet, invalid token, etc.)
                    else -> {
                        Log.e("BakeItOffDebug", "Erro fatal não recuperável na extração de mídia: $errorMessage", e)
                        return@withContext null
                    }
                }
            }
        }
        return@withContext null
    }

    suspend fun generateFromText(userDescription: String): String? = withContext(Dispatchers.IO) {

        var attempts = 0
        val maxAttempts = 4 // Reduced: no file polling, failures here are only infra or quota

        var quotaAttempts = 0
        val maxQuotaAttempts = 3

        while (attempts < maxAttempts && coroutineContext.isActive) {
            try {
                Log.d("BakeItOffDebug", "Geração por texto: Tentativa ${attempts + 1} de $maxAttempts...")

                val prompt = """
                O usuário descreveu: "$userDescription".
                Crie uma receita completa e retorne estritamente o objeto JSON.
            """.trimIndent()

                val requestBody = buildRequestBody(prompt)
                val text = callGemini(requestBody)
                Log.d("BakeItOffDebug", "Sucesso! Resposta de texto recebida.")

                return@withContext sanitizeJson(text)

            } catch (e: CancellationException) {
                // Cancellation requested by the user — not a network error to handle/retry.
                throw e
            } catch (e: Exception) {
                val errorMessage = e.message ?: ""
                attempts++

                when {
                    // Scenario 1: Quota error (429)
                    errorMessage.contains("Quota", ignoreCase = true) || errorMessage.contains("429") -> {
                        quotaAttempts++
                        if (quotaAttempts > maxQuotaAttempts) {
                            Log.e("BakeItOffDebug", "Limite de erros de cota excedido no texto. Abortando.")
                            return@withContext null
                        }
                        val waitTime = (quotaAttempts * 2000L)
                        Log.w("BakeItOffDebug", "Cota atingida no texto! Alternando API Key...")
                        apiKeyManager.toggleKey()
                        delay(waitTime)
                    }

                    // Scenario 2: Unstable server (503)
                    errorMessage.contains("503") || errorMessage.contains("high demand", ignoreCase = true) -> {
                        quotaAttempts++
                        if (quotaAttempts > maxQuotaAttempts) return@withContext null

                        val waitTime = (quotaAttempts * quotaAttempts) * 5000L
                        Log.w("BakeItOffDebug", "Servidor sobrecarregado (503) no texto. Aplicando Backoff de ${waitTime/1000}s...")
                        delay(waitTime)
                    }

                    // Scenario 3: Socket/network timeout mid-request — see the matching comment
                    // in extractFromMultiMedia for why this needs its own check.
                    isTimeoutError(e) -> {
                        Log.w("BakeItOffDebug", "Timeout de rede na geração de texto (Tentativa $attempts/$maxAttempts). Tentando de novo...")
                        delay(3000)
                    }

                    // Scenario 4: Fatal error
                    else -> {
                        Log.e("BakeItOffDebug", "Erro fatal na geração de texto: $errorMessage", e)
                        return@withContext null
                    }
                }
            }
        }
        return@withContext null
    }

    // Builds the REST API's `generateContent` request body. videoUri references an already
    // uploaded file (see GeminiFileUploader) by URI — the video bytes themselves aren't sent
    // here, only images (as inline base64) and the text prompt are.
    private fun buildRequestBody(promptText: String, videoUri: String? = null, images: List<Bitmap> = emptyList()): String {
        val parts = JSONArray()

        if (videoUri != null) {
            parts.put(
                JSONObject().put(
                    "file_data",
                    JSONObject()
                        .put("mime_type", "video/mp4")
                        .put("file_uri", videoUri)
                )
            )
        }

        images.forEach { bitmap ->
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "image/jpeg")
                        .put("data", bitmapToBase64Jpeg(bitmap))
                )
            )
        }

        parts.put(JSONObject().put("text", promptText))

        return JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))))
            put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.2)
                    .put("responseMimeType", "application/json")
            )
        }.toString()
    }

    private fun bitmapToBase64Jpeg(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    // Fires the actual HTTP call and returns the generated text, or throws. The exception
    // message deliberately includes the raw HTTP status code and response body so the
    // string-matching in extractFromMultiMedia/generateFromText above (checking for "429",
    // "503", "FAILED_PRECONDITION", etc.) keeps working unchanged against real HTTP responses
    // instead of the archived SDK's own wrapped exception text. A genuine
    // SocketTimeoutException from OkHttp's readTimeout propagates through untouched.
    // Uses enqueue instead of the blocking execute() so cancelling the extraction aborts the
    // request right away, instead of leaving it running (and spending quota) until it times out.
    private suspend fun callGemini(requestBodyJson: String): String {
        val apiKey = apiKeyManager.getApiKey()
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(requestBodyJson.toRequestBody(jsonMediaType))
            .build()

        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching { response.use(::readGeneratedText) })
                }
            })
        }
    }

    private fun readGeneratedText(response: Response): String {
        val responseBody = response.body?.string() ?: ""

        if (!response.isSuccessful) {
            throw IOException("Gemini API error ${response.code}: $responseBody")
        }

        val json = JSONObject(responseBody)
        val candidate = json.optJSONArray("candidates")?.optJSONObject(0)
        val parts = candidate?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()

        // Gemini can split one answer across several parts, so join them all (as the SDK did),
        // skipping "thought" parts, which aren't part of the answer.
        val text = (0 until parts.length())
            .mapNotNull { parts.optJSONObject(it) }
            .filterNot { it.optBoolean("thought") }
            .joinToString("") { it.optString("text") }

        if (text.isBlank()) {
            // Leaves the raw body out on purpose: it includes token counts, and one that
            // happens to contain "429" or "503" would be mistaken for an HTTP error above.
            val finishReason = candidate?.optString("finishReason")
            val blockReason = json.optJSONObject("promptFeedback")?.optString("blockReason")
            throw IOException("Resposta do Gemini sem texto (finishReason=$finishReason, blockReason=$blockReason)")
        }

        return text
    }

    // Walks the cause chain in case a future change re-wraps the timeout somewhere — cheap
    // insurance, even though the direct REST call now throws SocketTimeoutException itself.
    private fun isTimeoutError(e: Throwable): Boolean {
        var current: Throwable? = e
        while (current != null) {
            if (current is java.net.SocketTimeoutException) return true
            if (current.message?.contains("timeout", ignoreCase = true) == true) return true
            current = current.cause
        }
        return false
    }

    companion object {
        private const val MODEL_NAME = "gemini-3.5-flash"
    }
}

class KeyRotatedException : Exception("A chave foi rotacionada. Necessário re-upload silencioso.")
