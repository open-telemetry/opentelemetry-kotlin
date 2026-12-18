@file:Suppress("DEPRECATION")

package io.opentelemetry.kotlin.aliases

import io.opentelemetry.api.OpenTelemetry
import io.opentelemetry.api.baggage.Baggage
import io.opentelemetry.api.baggage.BaggageBuilder
import io.opentelemetry.api.baggage.BaggageEntry
import io.opentelemetry.api.baggage.BaggageEntryMetadata
import io.opentelemetry.api.common.AttributeKey
import io.opentelemetry.api.common.AttributeType
import io.opentelemetry.api.common.Attributes
import io.opentelemetry.api.common.AttributesBuilder
import io.opentelemetry.api.common.KeyValue
import io.opentelemetry.api.common.Value
import io.opentelemetry.api.common.ValueType
import io.opentelemetry.api.internal.ImmutableSpanContext
import io.opentelemetry.api.logs.LogRecordBuilder
import io.opentelemetry.api.logs.Logger
import io.opentelemetry.api.logs.LoggerBuilder
import io.opentelemetry.api.logs.LoggerProvider
import io.opentelemetry.api.logs.Severity
import io.opentelemetry.api.metrics.BatchCallback
import io.opentelemetry.api.metrics.DoubleCounter
import io.opentelemetry.api.metrics.DoubleCounterBuilder
import io.opentelemetry.api.metrics.DoubleGauge
import io.opentelemetry.api.metrics.DoubleGaugeBuilder
import io.opentelemetry.api.metrics.DoubleUpDownCounter
import io.opentelemetry.api.metrics.DoubleUpDownCounterBuilder
import io.opentelemetry.api.metrics.LongCounter
import io.opentelemetry.api.metrics.LongCounterBuilder
import io.opentelemetry.api.metrics.LongGauge
import io.opentelemetry.api.metrics.LongGaugeBuilder
import io.opentelemetry.api.metrics.LongUpDownCounter
import io.opentelemetry.api.metrics.LongUpDownCounterBuilder
import io.opentelemetry.api.metrics.Meter
import io.opentelemetry.api.metrics.MeterBuilder
import io.opentelemetry.api.metrics.MeterProvider
import io.opentelemetry.api.metrics.ObservableDoubleCounter
import io.opentelemetry.api.metrics.ObservableDoubleGauge
import io.opentelemetry.api.metrics.ObservableDoubleMeasurement
import io.opentelemetry.api.metrics.ObservableDoubleUpDownCounter
import io.opentelemetry.api.metrics.ObservableLongCounter
import io.opentelemetry.api.metrics.ObservableLongGauge
import io.opentelemetry.api.metrics.ObservableLongMeasurement
import io.opentelemetry.api.metrics.ObservableLongUpDownCounter
import io.opentelemetry.api.metrics.ObservableMeasurement
import io.opentelemetry.api.trace.Span
import io.opentelemetry.api.trace.SpanBuilder
import io.opentelemetry.api.trace.SpanContext
import io.opentelemetry.api.trace.SpanId
import io.opentelemetry.api.trace.SpanKind
import io.opentelemetry.api.trace.StatusCode
import io.opentelemetry.api.trace.TraceFlags
import io.opentelemetry.api.trace.TraceId
import io.opentelemetry.api.trace.TraceState
import io.opentelemetry.api.trace.TraceStateBuilder
import io.opentelemetry.api.trace.Tracer
import io.opentelemetry.api.trace.TracerBuilder
import io.opentelemetry.api.trace.TracerProvider
import io.opentelemetry.context.Context
import io.opentelemetry.context.ContextKey
import io.opentelemetry.context.ContextStorage
import io.opentelemetry.context.ImplicitContextKeyed
import io.opentelemetry.context.Scope
import io.opentelemetry.context.propagation.ContextPropagators
import io.opentelemetry.context.propagation.TextMapGetter
import io.opentelemetry.context.propagation.TextMapPropagator
import io.opentelemetry.context.propagation.TextMapSetter
import io.opentelemetry.sdk.OpenTelemetrySdk
import io.opentelemetry.sdk.common.Clock
import io.opentelemetry.sdk.common.CompletableResultCode
import io.opentelemetry.sdk.common.InstrumentationLibraryInfo
import io.opentelemetry.sdk.common.InstrumentationScopeInfo
import io.opentelemetry.sdk.common.internal.ScopeConfigurator
import io.opentelemetry.sdk.extension.incubator.trace.samplers.AlwaysRecordSampler
import io.opentelemetry.sdk.extension.incubator.trace.samplers.ComposableSampler
import io.opentelemetry.sdk.extension.incubator.trace.samplers.CompositeSampler
import io.opentelemetry.sdk.extension.incubator.trace.samplers.SamplingIntent
import io.opentelemetry.sdk.logs.LogLimits
import io.opentelemetry.sdk.logs.LogRecordProcessor
import io.opentelemetry.sdk.logs.ReadWriteLogRecord
import io.opentelemetry.sdk.logs.SdkLoggerProvider
import io.opentelemetry.sdk.logs.SdkLoggerProviderBuilder
import io.opentelemetry.sdk.logs.data.Body
import io.opentelemetry.sdk.logs.data.LogRecordData
import io.opentelemetry.sdk.logs.export.LogRecordExporter
import io.opentelemetry.sdk.logs.internal.LoggerConfig
import io.opentelemetry.sdk.logs.internal.SdkLoggerProviderUtil
import io.opentelemetry.sdk.metrics.Aggregation
import io.opentelemetry.sdk.metrics.ExemplarFilter
import io.opentelemetry.sdk.metrics.InstrumentType
import io.opentelemetry.sdk.metrics.SdkMeterProvider
import io.opentelemetry.sdk.metrics.SdkMeterProviderBuilder
import io.opentelemetry.sdk.metrics.data.AggregationTemporality
import io.opentelemetry.sdk.metrics.data.DoubleExemplarData
import io.opentelemetry.sdk.metrics.data.DoublePointData
import io.opentelemetry.sdk.metrics.data.ExponentialHistogramBuckets
import io.opentelemetry.sdk.metrics.data.ExponentialHistogramData
import io.opentelemetry.sdk.metrics.data.ExponentialHistogramPointData
import io.opentelemetry.sdk.metrics.data.GaugeData
import io.opentelemetry.sdk.metrics.data.HistogramData
import io.opentelemetry.sdk.metrics.data.HistogramPointData
import io.opentelemetry.sdk.metrics.data.LongExemplarData
import io.opentelemetry.sdk.metrics.data.LongPointData
import io.opentelemetry.sdk.metrics.data.MetricData
import io.opentelemetry.sdk.metrics.data.MetricDataType
import io.opentelemetry.sdk.metrics.data.SumData
import io.opentelemetry.sdk.metrics.data.SummaryData
import io.opentelemetry.sdk.metrics.export.MetricExporter
import io.opentelemetry.sdk.metrics.export.PeriodicMetricReader
import io.opentelemetry.sdk.metrics.internal.data.ImmutableMetricData
import io.opentelemetry.sdk.resources.Resource
import io.opentelemetry.sdk.resources.ResourceBuilder
import io.opentelemetry.sdk.trace.IdGenerator
import io.opentelemetry.sdk.trace.ReadWriteSpan
import io.opentelemetry.sdk.trace.ReadableSpan
import io.opentelemetry.sdk.trace.SdkTracerProvider
import io.opentelemetry.sdk.trace.SdkTracerProviderBuilder
import io.opentelemetry.sdk.trace.SpanLimits
import io.opentelemetry.sdk.trace.SpanProcessor
import io.opentelemetry.sdk.trace.data.EventData
import io.opentelemetry.sdk.trace.data.LinkData
import io.opentelemetry.sdk.trace.data.SpanData
import io.opentelemetry.sdk.trace.data.StatusData
import io.opentelemetry.sdk.trace.export.SpanExporter
import io.opentelemetry.sdk.trace.internal.ExtendedSpanProcessor
import io.opentelemetry.sdk.trace.internal.SdkTracerProviderUtil
import io.opentelemetry.sdk.trace.internal.TracerConfig
import io.opentelemetry.sdk.trace.samplers.Sampler
import io.opentelemetry.sdk.trace.samplers.SamplingDecision
import io.opentelemetry.sdk.trace.samplers.SamplingResult

typealias OtelJavaBaggage = Baggage
typealias OtelJavaBaggageBuilder = BaggageBuilder
typealias OtelJavaBaggageEntry = BaggageEntry
typealias OtelJavaBaggageEntryMetadata = BaggageEntryMetadata
typealias OtelJavaAttributes = Attributes
typealias OtelJavaAttributeKey<T> = AttributeKey<T>
typealias OtelJavaAttributeType = AttributeType
typealias OtelJavaSpan = Span
typealias OtelJavaSpanContext = SpanContext
typealias OtelJavaTraceFlags = TraceFlags
typealias OtelJavaTraceState = TraceState
typealias OtelJavaSpanKind = SpanKind
typealias OtelJavaStatusCode = StatusCode
typealias OtelJavaContext = Context
typealias OtelJavaContextStorage = ContextStorage
typealias OtelJavaContextKey<T> = ContextKey<T>
typealias OtelJavaTracer = Tracer
typealias OtelJavaTracerProvider = TracerProvider
typealias OtelJavaClock = Clock
typealias OtelJavaImmutableSpanContext = ImmutableSpanContext
typealias OtelJavaOpenTelemetry = OpenTelemetry
typealias OtelJavaLoggerProvider = LoggerProvider
typealias OtelJavaLoggerBuilder = LoggerBuilder
typealias OtelJavaLogger = Logger
typealias OtelJavaSeverity = Severity
typealias OtelJavaCompletableResultCode = CompletableResultCode
typealias OtelJavaLogRecordData = LogRecordData
typealias OtelJavaLogRecordExporter = LogRecordExporter
typealias OtelJavaResource = Resource
typealias OtelJavaEventData = EventData
typealias OtelJavaSpanData = SpanData
typealias OtelJavaLinkData = LinkData
typealias OtelJavaStatusData = StatusData
typealias OtelJavaInstrumentationScopeInfo = InstrumentationScopeInfo
typealias OtelJavaLogRecordProcessor = LogRecordProcessor
typealias OtelJavaReadWriteLogRecord = ReadWriteLogRecord
typealias OtelJavaSpanExporter = SpanExporter
typealias OtelJavaReadWriteSpan = ReadWriteSpan
typealias OtelJavaReadableSpan = ReadableSpan
typealias OtelJavaSpanProcessor = SpanProcessor
typealias OtelJavaExtendedSpanProcessor = ExtendedSpanProcessor
typealias OtelJavaOpenTelemetrySdk = OpenTelemetrySdk
typealias OtelJavaSdkLoggerProvider = SdkLoggerProvider
typealias OtelJavaSdkLoggerProviderBuilder = SdkLoggerProviderBuilder
typealias OtelJavaSdkLoggerProviderUtil = SdkLoggerProviderUtil
typealias OtelJavaLoggerConfig = LoggerConfig
typealias OtelJavaScopeConfigurator<T> = ScopeConfigurator<T>
typealias OtelJavaMeterProvider = MeterProvider
typealias OtelJavaMeterBuilder = MeterBuilder
typealias OtelJavaMeter = Meter
typealias OtelJavaBatchCallback = BatchCallback
typealias OtelJavaDoubleCounter = DoubleCounter
typealias OtelJavaLongCounter = LongCounter
typealias OtelJavaDoubleCounterBuilder = DoubleCounterBuilder
typealias OtelJavaDoubleGauge = DoubleGauge
typealias OtelJavaDoubleGaugeBuilder = DoubleGaugeBuilder
typealias OtelJavaLongCounterBuilder = LongCounterBuilder
typealias OtelJavaLongGauge = LongGauge
typealias OtelJavaLongGaugeBuilder = LongGaugeBuilder
typealias OtelJavaDoubleUpDownCounter = DoubleUpDownCounter
typealias OtelJavaLongUpDownCounter = LongUpDownCounter
typealias OtelJavaDoubleUpDownCounterBuilder = DoubleUpDownCounterBuilder
typealias OtelJavaLongUpDownCounterBuilder = LongUpDownCounterBuilder
typealias OtelJavaObservableDoubleCounter = ObservableDoubleCounter
typealias OtelJavaObservableDoubleGauge = ObservableDoubleGauge
typealias OtelJavaObservableLongCounter = ObservableLongCounter
typealias OtelJavaObservableLongGauge = ObservableLongGauge
typealias OtelJavaObservableDoubleUpDownCounter = ObservableDoubleUpDownCounter
typealias OtelJavaObservableLongUpDownCounter = ObservableLongUpDownCounter
typealias OtelJavaObservableMeasurement = ObservableMeasurement
typealias OtelJavaObservableLongMeasurement = ObservableLongMeasurement
typealias OtelJavaObservableDoubleMeasurement = ObservableDoubleMeasurement
typealias OtelJavaSdkMeterProvider = SdkMeterProvider
typealias OtelJavaSdkMeterProviderBuilder = SdkMeterProviderBuilder
typealias OtelJavaAggregationTemporality = AggregationTemporality
typealias OtelJavaDoubleExemplarData = DoubleExemplarData
typealias OtelJavaDoublePointData = DoublePointData
typealias OtelJavaExponentialHistogramBuckets = ExponentialHistogramBuckets
typealias OtelJavaExponentialHistogramData = ExponentialHistogramData
typealias OtelJavaExponentialHistogramPointData = ExponentialHistogramPointData
typealias OtelJavaGaugeData<T> = GaugeData<T>
typealias OtelJavaHistogramData = HistogramData
typealias OtelJavaHistogramPointData = HistogramPointData
typealias OtelJavaImmutableMetricData = ImmutableMetricData
typealias OtelJavaLongExemplarData = LongExemplarData
typealias OtelJavaLongPointData = LongPointData
typealias OtelJavaMetricData = MetricData
typealias OtelJavaMetricDataType = MetricDataType
typealias OtelJavaSumData<T> = SumData<T>
typealias OtelJavaSummaryData = SummaryData
typealias OtelJavaMetricExporter = MetricExporter
typealias OtelJavaPeriodicMetricReader = PeriodicMetricReader
typealias OtelJavaInstrumentType = InstrumentType
typealias OtelJavaAggregation = Aggregation
typealias OtelJavaExemplarFilter = ExemplarFilter
typealias OtelJavaSdkTracerProvider = SdkTracerProvider
typealias OtelJavaSdkTracerProviderBuilder = SdkTracerProviderBuilder
typealias OtelJavaSdkTracerProviderUtil = SdkTracerProviderUtil
typealias OtelJavaTracerConfig = TracerConfig
typealias OtelJavaBody = Body
typealias OtelJavaValue<T> = Value<T>
typealias OtelJavaValueType = ValueType
typealias OtelJavaKeyValue = KeyValue
typealias OtelJavaInstrumentationLibraryInfo = InstrumentationLibraryInfo
typealias OtelJavaAttributesBuilder = AttributesBuilder
typealias OtelJavaSpanBuilder = SpanBuilder
typealias OtelJavaContextPropagators = ContextPropagators
typealias OtelJavaTextMapPropagator = TextMapPropagator
typealias OtelJavaTextMapGetter<C> = TextMapGetter<C>
typealias OtelJavaTextMapSetter<C> = TextMapSetter<C>
typealias OtelJavaImplicitContextKeyed = ImplicitContextKeyed
typealias OtelJavaScope = Scope
typealias OtelJavaTracerBuilder = TracerBuilder
typealias OtelJavaSpanId = SpanId
typealias OtelJavaTraceId = TraceId
typealias OtelJavaIdGenerator = IdGenerator
typealias OtelJavaTraceStateBuilder = TraceStateBuilder
typealias OtelJavaLogRecordBuilder = LogRecordBuilder
typealias OtelJavaResourceBuilder = ResourceBuilder
typealias OtelJavaSpanLimits = SpanLimits
typealias OtelJavaLogLimits = LogLimits
typealias OtelJavaSampler = Sampler
typealias OtelJavaSamplingResult = SamplingResult
typealias OtelJavaSamplingDecision = SamplingDecision
typealias OtelJavaAlwaysRecordSampler = AlwaysRecordSampler
typealias OtelJavaComposableSampler = ComposableSampler
typealias OtelJavaCompositeSampler = CompositeSampler
typealias OtelJavaSamplingIntent = SamplingIntent
