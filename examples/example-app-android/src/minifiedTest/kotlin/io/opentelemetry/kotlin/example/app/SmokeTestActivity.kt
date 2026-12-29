package io.opentelemetry.kotlin.example.app

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import io.opentelemetry.example.app.runAllExamples
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Starts [SmokeTestRun] against the OTLP/HTTP base URL in [EXTRA_OTLP_ENDPOINT]. Only exists in the
 * minifiedTest build type, for the instrumented smoke test.
 */
class SmokeTestActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            SmokeTestRun.start(intent.getStringExtra(EXTRA_OTLP_ENDPOINT))
        }
    }

    companion object {
        const val EXTRA_OTLP_ENDPOINT = "otlp_endpoint"
    }
}

object SmokeTestRun {

    const val SUCCESS = "success"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val finished = CountDownLatch(1)
    private val reports = CopyOnWriteArrayList<String>()

    /** Null until the run finishes, then [SUCCESS] or a description of what went wrong. */
    @Volatile
    var outcome: String? = null
        private set

    /**
     * SDK reports at WARNING or ERROR severity. The SDK reports failures it catches in its own or
     * exporter code, such as a class R8 removed, as warnings.
     */
    val sdkErrors: List<String> get() = reports.toList()

    /** Waits until the run finishes, whatever its outcome. Returns false on timeout. */
    fun await(timeoutSecs: Long): Boolean = finished.await(timeoutSecs, TimeUnit.SECONDS)

    internal fun start(endpoint: String?) {
        scope.launch {
            outcome = try {
                checkNotNull(endpoint) { "Missing ${SmokeTestActivity.EXTRA_OTLP_ENDPOINT} extra" }
                val result = runAllExamples("Android smoke test", endpoint, ::onSdkError)
                if (result.succeeded) SUCCESS else result.toString()
            } catch (e: Throwable) {
                Log.e("SmokeTestRun", "Smoke test run threw", e)
                e.stackTraceToString()
            }
            finished.countDown()
        }
    }

    private fun onSdkError(error: SdkError) {
        Log.w("SmokeTestRun", error.toString())
        if (error.severity != SdkErrorSeverity.INFO) {
            reports += error.toString()
        }
    }
}
