package io.opentelemetry.kotlin

import kotlin.experimental.ExperimentalNativeApi

/**
 * Frames come from Kotlin/Native's `getStackTrace()`, which gives one string per frame, for
 * example `0   app.kexe   0x0000000100003f2c   kfun:#main(){} + 92 (/src/Main.kt:3:5)`.
 * File and line details depend on the binary's debug information.
 */
public actual fun safeExceptionAttributes(throwable: Throwable): SafeExceptionAttributes =
    safeExceptionAttributesWithFrames(throwable, ::nativeStackFrames)

@OptIn(ExperimentalNativeApi::class)
private fun nativeStackFrames(throwable: Throwable): List<String> = throwable.getStackTrace().asList()
