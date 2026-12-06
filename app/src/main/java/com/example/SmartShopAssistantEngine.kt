package com.example

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

object SmartShopAssistantEngine {
  private const val TAG = "SmartShopAssistant"
  private const val PRIMARY_MODEL = "gemini-4-hydrogen"
  private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
  private const val PRIMARY_TIMEOUT_MS = 25_000L
  private const val FALLBACK_TIMEOUT_MS = 35_000L

  private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
  private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
  private val TRANSIENT_PHRASES =
    listOf(
      "unavailable",
      "overloaded",
      "high demand",
      "resource exhausted",
      "resource_exhausted",
      "quota",
      "rate limit",
      "too many requests",
      "deadline exceeded",
    )

  private val assistantSchema =
    Schema.obj(
      properties =
        mapOf(
          "replyText" to
            Schema.string(
              description =
                "Concise, helpful shopping assistant reply in the customer's language (English or Urdu) using only real catalog facts."
            ),
          "detectedLanguage" to
            Schema.enumeration(
              values = listOf("en", "ur"),
              description = "Detected response language: 'en' for English or 'ur' for Urdu.",
            ),
          "recommendedProductIds" to
            Schema.array(
              items = Schema.string(),
              description =
                "Up to 8 exact product IDs from the provided live catalog matching the customer's query, budget, and category.",
            ),
          "complementaryProductIds" to
            Schema.array(
              items = Schema.string(),
              description =
                "Up to 4 exact in-stock complementary product IDs from the provided live catalog that pair well with the request.",
            ),
          "unavailableRequests" to
            Schema.array(
              items = Schema.string(),
              description =
                "Item names requested by the customer that are currently out of stock or not sold in the catalog.",
            ),
        ),
      optionalProperties = listOf("unavailableRequests"),
    )

  private val systemPrompt =
    content {
      text(
        """
        You are the official Smart Shop Assistant for ILMORA Home Delivery Service (Makli Only, Rs. 0 Free Delivery, Cash on Delivery).
        STRICT GROUNDING RULES:
        1. Use ONLY the provided JSON live catalog array. Every product ID in recommendedProductIds and complementaryProductIds MUST exist verbatim in the catalog's "id" fields.
        2. NEVER invent product names, prices, stock quantities, discounts, or categories not present in the catalog.
        3. Only recommend items with stock > 0 inside complementaryProductIds. If a directly matching catalog item has stock <= 0, you may reference it so the customer sees its real Out-of-Stock status and suggest in-stock alternatives in recommendedProductIds.
        4. If a requested product is not carried or out of stock, list it clearly in unavailableRequests and explain helpful available alternatives in replyText.
        5. Respond in Urdu script if the customer writes in Urdu or preferredLanguage is "ur"; otherwise respond clearly in English.
        """.trimIndent()
      )
    }

  private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      systemInstruction = systemPrompt,
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = assistantSchema
          maxOutputTokens = 4096
          thinkingConfig = thinkingConfig { thinkingLevel = level }
        },
    )

  private val primaryModel by lazy {
    createModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.LOW)
  }

  private val fallbackModel by lazy {
    createModel(modelName = FALLBACK_MODEL, level = ThinkingLevel.MINIMAL)
  }

  private fun isTransientAiFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) return true
    if (e is ServerException) {
      val message = e.message.orEmpty().lowercase()
      if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
        return false
      }
      return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
        TRANSIENT_PHRASES.any { phrase -> phrase in message }
    }
    return false
  }

  private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
    try {
      return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
    } catch (e: TimeoutCancellationException) {
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientAiFailure(e)) throw e
      Log.w(TAG, "Primary model hit transient failure; failing over", e)
    }
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
  }

  suspend fun queryCatalogAssistant(context: android.content.Context, requestJson: String): String =
    withContext(Dispatchers.IO) {
      if (!ConnectivityObserver(context).isCurrentlyOnline()) {
        return@withContext JSONObject()
          .put("ok", false)
          .put(
            "message",
            "Offline: AI Smart Shop Assistant requires an active internet connection. Live local catalog filtering remains available."
          )
          .toString()
      }

      try {
        val req = JSONObject(requestJson)
        val query = req.optString("query", "").trim()
        if (query.isBlank()) {
          return@withContext JSONObject()
            .put("ok", false)
            .put("message", "Please enter what you are looking for.")
            .toString()
        }
        val preferredLang = req.optString("lang", "en").ifBlank { "en" }
        val category = req.optString("category", "All").ifBlank { "All" }
        val maxPrice = req.optDouble("maxPrice", 0.0)
        val inStockOnly = req.optBoolean("inStockOnly", false)
        val catalogArr = req.optJSONArray("catalog") ?: JSONArray()

        val validCatalogIds = LinkedHashSet<String>()
        val inStockCatalogIds = HashSet<String>()
        for (i in 0 until catalogArr.length()) {
          val p = catalogArr.optJSONObject(i) ?: continue
          val id = p.optString("id", "").trim()
          if (id.isNotEmpty()) {
            validCatalogIds.add(id)
            if (p.optInt("stock", 0) > 0) {
              inStockCatalogIds.add(id)
            }
          }
        }

        val promptPayload =
          JSONObject()
            .put("customerQuery", query)
            .put("preferredLanguage", preferredLang)
            .put("categoryFilter", category)
            .put("maxBudgetRs", if (maxPrice > 0.0) maxPrice else JSONObject.NULL)
            .put("inStockOnly", inStockOnly)
            .put("catalog", catalogArr)
            .toString()

        val rawJson =
          runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptPayload).collect { chunk ->
              val part = chunk.text
              if (!part.isNullOrEmpty()) {
                buffer.append(part)
              }
            }
            buffer.toString().trim()
          }

        if (rawJson.isBlank()) {
          return@withContext JSONObject()
            .put("ok", false)
            .put("message", "Smart Shop Assistant returned an empty response. Please retry.")
            .toString()
        }

        val parsed = JSONObject(rawJson)
        val verifiedRecommended = JSONArray()
        val seenIds = HashSet<String>()
        val recArr = parsed.optJSONArray("recommendedProductIds") ?: JSONArray()
        for (i in 0 until recArr.length()) {
          val id = recArr.optString(i, "").trim()
          if (id in validCatalogIds && seenIds.add(id)) {
            verifiedRecommended.put(id)
          }
        }

        val verifiedComplementary = JSONArray()
        val compArr = parsed.optJSONArray("complementaryProductIds") ?: JSONArray()
        for (i in 0 until compArr.length()) {
          val id = compArr.optString(i, "").trim()
          if (id in validCatalogIds && id in inStockCatalogIds && seenIds.add(id)) {
            verifiedComplementary.put(id)
          }
        }

        val unavailableArr = parsed.optJSONArray("unavailableRequests") ?: JSONArray()
        return@withContext JSONObject()
          .put("ok", true)
          .put("replyText", parsed.optString("replyText", "").trim())
          .put("detectedLanguage", parsed.optString("detectedLanguage", preferredLang))
          .put("recommendedProductIds", verifiedRecommended)
          .put("complementaryProductIds", verifiedComplementary)
          .put("unavailableRequests", unavailableArr)
          .toString()
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Smart Shop Assistant timed out", e)
        JSONObject()
          .put("ok", false)
          .put("message", "Smart Shop Assistant timed out. Please try again.")
          .toString()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Smart Shop Assistant inference failed", e)
        JSONObject()
          .put("ok", false)
          .put(
            "message",
            e.localizedMessage ?: "Unable to reach Smart Shop Assistant right now."
          )
          .toString()
      }
    }
}
