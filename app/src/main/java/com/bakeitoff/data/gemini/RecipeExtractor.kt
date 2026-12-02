package com.bakeitoff.data.gemini

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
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
        val requestBody = buildRequestBody(prompt, videoUri, images)
        // 15 attempts keeps the ~1 minute window for a video that's still processing.
        callWithRetries(label = "mídia", maxAttempts = 15, hasVideo = videoUri != null, requestBody = requestBody)
    }

    suspend fun generateFromText(userDescription: String): String? = withContext(Dispatchers.IO) {
        val prompt = """
            O usuário descreveu: "$userDescription".
            Crie uma receita completa e retorne estritamente o objeto JSON.
        """.trimIndent()
        callWithRetries(label = "texto", maxAttempts = 8, hasVideo = false, requestBody = buildRequestBody(prompt))
    }

    // Calls Gemini until it answers, retrying only what can recover (see GeminiErrorClassifier).
    // Returns null when it gives up. With a video, quota and permission errors throw
    // KeyRotatedException so RecipeExtractionRepository uploads the file again with the new key.
    private suspend fun callWithRetries(label: String, maxAttempts: Int, hasVideo: Boolean, requestBody: String): String? {
        var attempts = 0
        var quotaAttempts = 0
        var serverAttempts = 0
        var networkAttempts = 0

        while (attempts < maxAttempts && currentCoroutineContext().isActive) {
            try {
                val text = callGemini(requestBody)
                Log.d("BakeItOffDebug", "Sucesso! Extração ($label) concluída na tentativa ${attempts + 1}.")
                return sanitizeJson(text)
            } catch (e: CancellationException) {
                // Cancellation requested by the user — not a network error to handle/retry.
                throw e
            } catch (e: Exception) {
                attempts++
                when (GeminiErrorClassifier.classify(e)) {
                    GeminiFailure.FILE_NOT_READY -> {
                        if (!hasVideo) return giveUp(label, e)
                        Log.d("BakeItOffDebug", "Vídeo processando (Tentativa $attempts/$maxAttempts). Aguardando 5s...")
                        delay(5000)
                    }

                    GeminiFailure.QUOTA -> {
                        quotaAttempts++
                        if (quotaAttempts > MAX_QUOTA_ATTEMPTS) return giveUp(label, e)
                        Log.w("BakeItOffDebug", "Cota atingida ($label)! Rotacionando chave de API...")
                        apiKeyManager.toggleKey()
                        delay(quotaAttempts * 2000L)
                        if (hasVideo) throw KeyRotatedException()
                    }

                    GeminiFailure.SERVER_BUSY -> {
                        serverAttempts++
                        if (serverAttempts > MAX_SERVER_ATTEMPTS) return giveUp(label, e)
                        val waitTime = GeminiErrorClassifier.serverBackoffMillis(serverAttempts)
                        Log.w("BakeItOffDebug", "Servidor sobrecarregado (${e.message?.take(40)}) em $label. Aguardando ${waitTime / 1000}s...")
                        delay(waitTime)
                    }

                    GeminiFailure.FILE_ACCESS_DENIED -> {
                        if (!hasVideo) return giveUp(label, e)
                        Log.e("BakeItOffDebug", "Erro 403: chave dessincronizada do arquivo. Solicitando re-upload...")
                        throw KeyRotatedException()
                    }

                    GeminiFailure.NETWORK -> {
                        networkAttempts++
                        if (networkAttempts > MAX_NETWORK_ATTEMPTS) return giveUp(label, e)
                        Log.w("BakeItOffDebug", "Falha de rede em $label (${e.javaClass.simpleName}). Tentando de novo em 3s...")
                        delay(3000)
                    }

                    GeminiFailure.FATAL -> return giveUp(label, e)
                }
            }
        }
        return null
    }

    private fun giveUp(label: String, e: Exception): String? {
        Log.e("BakeItOffDebug", "Desistindo da extração ($label): ${e.message}", e)
        return null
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

    // Fires the actual HTTP call and returns the generated text, or throws: GeminiApiException
    // for an HTTP error, GeminiEmptyResponseException for an answer without text, and OkHttp's
    // own IOException (e.g. SocketTimeoutException from readTimeout) for network failures.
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
            val error = runCatching { JSONObject(responseBody).optJSONObject("error") }.getOrNull()
            throw GeminiApiException(
                httpCode = response.code,
                status = error?.optString("status")?.takeIf { it.isNotEmpty() },
                detail = (error?.optString("message")?.takeIf { it.isNotEmpty() } ?: responseBody).take(300)
            )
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
            // Leaves the raw body out on purpose: it's long and mostly token counts.
            val finishReason = candidate?.optString("finishReason")
            val blockReason = json.optJSONObject("promptFeedback")?.optString("blockReason")
            throw GeminiEmptyResponseException("Resposta do Gemini sem texto (finishReason=$finishReason, blockReason=$blockReason)")
        }

        return text
    }

    companion object {
        private const val MODEL_NAME = "gemini-3.5-flash"
        private const val MAX_QUOTA_ATTEMPTS = 4
        private const val MAX_SERVER_ATTEMPTS = 6
        private const val MAX_NETWORK_ATTEMPTS = 3
    }
}

class KeyRotatedException : Exception("A chave foi rotacionada. Necessário re-upload silencioso.")
