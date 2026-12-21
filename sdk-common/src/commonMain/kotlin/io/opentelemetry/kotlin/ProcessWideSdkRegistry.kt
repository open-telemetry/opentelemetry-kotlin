package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.context.CurrentContextStorage
import io.opentelemetry.kotlin.context.installContextStorage
import io.opentelemetry.kotlin.context.uninstallContextStorage
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler

/**
 * Shares process-wide state between the Kotlin and compat SDKs. Storage must outlive the SDK
 * that installed it, while API errors go to the earliest registered SDK still running.
 */
@InternalApi
public object ProcessWideSdkRegistry {

    private val lock = ReentrantReadWriteLock()
    private val registrations = mutableListOf<Registration>()
    private var ownedStorage: CurrentContextStorage? = null
    private var ownsErrorSink = false

    private val errorSink = SdkErrorHandler { error ->
        val handler = lock.read { registrations.firstOrNull()?.errorHandler }
        handler?.onError(error)
    }

    public fun register(storage: CurrentContextStorage, errorHandler: SdkErrorHandler): Registration {
        val registration = lock.write {
            val installed = storage.takeIf { installContextStorage(it) }
            if (installed != null) {
                ownedStorage = installed
            }
            Registration(installed, errorHandler).also(registrations::add)
        }

        // A manually installed handler may have been cleared since the last registration.
        // Installation can replay buffered errors into user code, so keep it outside the lock.
        if (setProcessSdkErrorHandler(errorSink)) {
            lock.write { ownsErrorSink = true }
        }
        return registration
    }

    @InternalApi
    public class Registration internal constructor(
        public val installedStorage: CurrentContextStorage?,
        internal val errorHandler: SdkErrorHandler,
    ) {
        public fun release() {
            lock.write {
                if (registrations.remove(this) && registrations.isEmpty()) {
                    ownedStorage?.let(::uninstallContextStorage)
                    ownedStorage = null
                    if (ownsErrorSink) {
                        setProcessSdkErrorHandler(null)
                        ownsErrorSink = false
                    }
                }
            }
        }
    }
}
