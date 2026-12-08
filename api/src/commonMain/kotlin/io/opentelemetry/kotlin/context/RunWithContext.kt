/*
 * Copyright The OpenTelemetry Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi

/**
 * Makes this [Context] current while [block] runs, then restores the previous context, even if
 * [block] throws.
 *
 * Like [Context.attach], this does not change the current context when no [CurrentContextStorage]
 * is installed, but [block] still runs.
 */
@ExperimentalApi
public inline fun <T> Context.runWithContext(block: () -> T): T {
    val scope = attach()
    try {
        return block()
    } finally {
        scope.detach()
    }
}
