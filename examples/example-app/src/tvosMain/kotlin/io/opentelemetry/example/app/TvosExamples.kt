package io.opentelemetry.example.app

import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Entry point for the tvOS app. Runs [runAllExamples] on the main thread, then passes a summary of
 * the result to [onComplete].
 *
 * Compose Multiplatform doesn't support tvOS, so the tvOS app draws its UI in SwiftUI and calls this
 * function instead of sharing the Compose UI with the other targets.
 */
fun runTvosExamples(onComplete: (String) -> Unit) {
    MainScope().launch {
        val summary = try {
            runAllExamples("tvOS").toString()
        } catch (e: Exception) {
            "Failed to run examples: ${e.message}"
        }
        onComplete(summary)
    }
}
