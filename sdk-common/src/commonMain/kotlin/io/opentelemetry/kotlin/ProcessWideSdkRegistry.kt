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
@OptIn(ExperimentalApi::class)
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
        val (registration, first) = lock.write {
            val installed = storage.takeIf { installContextStorage(it) }
            if (installed != null) {
                ownedStorage = installed
            }
            val registration = Registration(installed, errorHandler)
            registrations.add(registration)
            registration to (registrations.size == 1)
        }

        // Installing can replay buffered errors into user code. Keep it outside the lock.
        // The first registration can't be released until we return it.
        if (first) {
            val installed = setProcessSdkErrorHandler(errorSink)
            lock.write { ownsErrorSink = installed }
        }
        return registration
    }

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
