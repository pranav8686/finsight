package com.example.firebase

import android.util.Log
import com.example.core.Formatters
import com.example.domain.HeadlineImpactResult
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Uses Firebase AI Logic (no GEMINI_API_KEY required) to generate plain-language
 * English or Marathi explanations of deterministic FinSight headline impact numbers.
 * Always preserves exact figures and never invents financial projections.
 */
class GeminiExplanationService {

    private fun createModel(modelName: String, level: ThinkingLevel) =
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.2f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    suspend fun explainHeadlineImpact(
        result: HeadlineImpactResult,
        language: String // "en" or "mr"
    ): Pair<String, Boolean> {
        val langLabel = if (language == "mr") "Marathi (Devanagari script)" else "clear Indian English"
        val prompt = buildString {
            appendLine("You are FinSight's educational market educator for Indian retail investors.")
            appendLine("Explain the following deterministic portfolio headline impact in 3 short sentences in $langLabel.")
            appendLine("CRITICAL RULES:")
            appendLine("1. Preserve EVERY exact rupee figure and percentage below verbatim. Never alter or round numbers.")
            appendLine("2. Never give buy/sell investment advice or predict future prices.")
            appendLine("3. Mention unknown/undisclosed mutual fund coverage if > ₹0.")
            appendLine()
            appendLine("Headline: ${result.headlineTitle} (${result.source}, ${result.publishedIst})")
            appendLine("Target: ${result.targetSectorOrSymbol}")
            appendLine("Assumed Move: ${Formatters.formatPct(result.assumedMovePct)}")
            appendLine("Direct Share Exposure: ${Formatters.formatRupees(result.directExposureRupees)}")
            appendLine("Disclosed MF Indirect Exposure: ${Formatters.formatRupees(result.indirectExposureRupees)}")
            appendLine("Total Known Exposure: ${Formatters.formatRupees(result.totalKnownExposureRupees)}")
            appendLine("Estimated Rupee Impact: ${Formatters.formatRupees(result.estimatedImpactRupees, signed = true)}")
            appendLine("Undisclosed/Unknown MF Value: ${Formatters.formatRupees(result.unknownFundValueRupees)}")
        }

        // Primary model: gemini-4-hydrogen with LOW thinking
        try {
            val primary = createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
            val response = withTimeout(12_000L) {
                primary.generateContent(prompt)
            }
            val text = response.text?.trim()
            if (!text.isNullOrBlank()) {
                return text to true
            }
        } catch (e: TimeoutCancellationException) {
            Log.w("FinSightAI", "Primary Gemini model timed out; trying fallback")
        } catch (e: Exception) {
            Log.w("FinSightAI", "Primary Gemini model failed (${e.message}); trying fallback")
        }

        // Fallback model: gemini-3.5-flash-lite with MINIMAL thinking
        try {
            val fallback = createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
            val response = withTimeout(15_000L) {
                fallback.generateContent(prompt)
            }
            val text = response.text?.trim()
            if (!text.isNullOrBlank()) {
                return text to true
            }
        } catch (e: Exception) {
            Log.w("FinSightAI", "Fallback Gemini model unavailable: ${e.message}")
        }

        // Deterministic fallback preserving exact figures
        val deterministic = if (language == "mr") result.marathiSummary else result.englishSummary
        return deterministic to false
    }
}
