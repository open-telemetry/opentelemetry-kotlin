/*
 * Copyright The OpenTelemetry Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.runWithContext

/**
 * Makes this [Baggage] current while [block] runs, then restores the previous context, even if
 * [block] throws.
 *
 * The baggage is stored in [Context.current], so any context that is already current is kept. Like
 * [Context.attach], this does not change the current context when no
 * [io.opentelemetry.kotlin.context.CurrentContextStorage] is installed, but [block] still runs.
 *
 * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance.
 *
 * https://opentelemetry.io/docs/specs/otel/baggage/api/#context-interaction
 */
@ExperimentalApi
public inline fun <T> Baggage.runWithBaggage(block: () -> T): T =
    Baggage.storeInContext(Context.current(), this).runWithContext(block)
