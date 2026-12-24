package io.opentelemetry.kotlin.export

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.okhttp.OkHttpConfig
import okhttp3.Dispatcher

internal val otlpOkHttpEngineFactory: HttpClientEngineFactory<OkHttpConfig> =
    object : HttpClientEngineFactory<OkHttpConfig> {
        override fun create(block: OkHttpConfig.() -> Unit): HttpClientEngine = OkHttp.create {
            config {
                dispatcher(
                    Dispatcher().apply {
                        maxRequests = Int.MAX_VALUE
                        maxRequestsPerHost = Int.MAX_VALUE
                    }
                )
            }
            block()
        }
    }

internal actual val httpEngineFactory: HttpClientEngineFactory<*> = otlpOkHttpEngineFactory

internal actual val supportsHttpCompression: Boolean = true
