package com.rtomyj.skc.config

import com.rtomyj.skc.config.filter.RequestFilter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.slf4j.MDC
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.micrometer.observation.autoconfigure.ObservationAutoConfiguration
import org.springframework.boot.micrometer.tracing.autoconfigure.MicrometerTracingAutoConfiguration
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.OpenTelemetryTracingAutoConfiguration
import org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetrySdkAutoConfiguration
import org.springframework.boot.reactor.autoconfigure.ReactorAutoConfiguration
import org.springframework.boot.webflux.autoconfigure.WebFluxObservationAutoConfiguration
import org.springframework.boot.webflux.test.autoconfigure.WebFluxTest
import org.springframework.context.annotation.Import
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.test.web.reactive.server.expectBody
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers

@WebFluxTest(controllers = [TracingMdcTest.MdcController::class], properties = ["management.tracing.enabled=true"])
@ImportAutoConfiguration(
    ReactorAutoConfiguration::class,
    ObservationAutoConfiguration::class,
    OpenTelemetrySdkAutoConfiguration::class,
    OpenTelemetryTracingAutoConfiguration::class,
    MicrometerTracingAutoConfiguration::class,
    WebFluxObservationAutoConfiguration::class,
)
@Import(ContextPropagationConfig::class, RequestFilter::class, TracingMdcTest.MdcController::class)
@Tag("Config")
class TracingMdcTest {
    @RestController
    class MdcController {
        // publishOn mirrors WebFlux offloading handler work to another thread
        @GetMapping("/mdc")
        fun mdc(): Mono<Map<String, String>> =
            Mono
                .just(1)
                .publishOn(Schedulers.boundedElastic())
                .map { MDC.getCopyOfContextMap() ?: emptyMap() }
    }

    @Autowired
    private lateinit var client: WebTestClient

    private fun fetchMdc(): Map<String, String> =
        client
            .get()
            .uri("/mdc")
            .header("CLIENT_ID", "test-client")
            .exchange()
            .expectStatus()
            .isOk
            .expectBody<Map<String, String>>()
            .returnResult()
            .responseBody!!

    @Test
    fun `MDC holds trace ids alongside request filter values after thread hop`() {
        val mdc = fetchMdc()

        assertNotNull(mdc["traceId"])
        assertNotNull(mdc["spanId"])
        assertEquals("test-client", mdc["clientID"])
        assertEquals("/mdc", mdc["reqPath"])
    }

    @Test
    fun `Each request gets its own trace id`() = assertNotEquals(fetchMdc()["traceId"], fetchMdc()["traceId"])
}
