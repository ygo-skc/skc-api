package com.rtomyj.skc.config

import com.rtomyj.skc.config.filter.RequestFilter
import com.rtomyj.skc.util.Flow
import jakarta.validation.constraints.Pattern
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
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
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
    companion object {
        private const val FLOW_MDC = "appFlow"
    }

    @RestController
    @Validated
    class MdcController {
        // publishOn mirrors WebFlux offloading handler work to another thread, doOnSubscribe mirrors where controllers log
        @GetMapping("/mdc")
        @Flow("Test Flow")
        fun mdc(): Mono<Map<String, String>> {
            var flowOnSubscribe = ""
            return Mono
                .just(1)
                .doOnSubscribe { flowOnSubscribe = MDC.get(FLOW_MDC) ?: "" }
                .publishOn(Schedulers.boundedElastic())
                .map { (MDC.getCopyOfContextMap() ?: emptyMap()) + ("flowOnSubscribe" to flowOnSubscribe) }
        }

        @GetMapping("/mdc/error")
        @Flow("Test Flow")
        fun error(): Mono<Map<String, String>> = Mono.error(IllegalStateException("boom"))

        @GetMapping("/mdc/validated/{id}")
        @Flow("Test Flow")
        fun validated(
            @PathVariable("id") @Pattern(regexp = "[0-9]+") id: String,
        ): Mono<Map<String, String>> = Mono.just(mapOf("id" to id))

        // mirrors ExceptionProvider logging - returns MDC as seen while handling the error
        @ExceptionHandler(Exception::class)
        fun onError(): Map<String, String> = MDC.getCopyOfContextMap() ?: emptyMap()
    }

    @Autowired
    private lateinit var client: WebTestClient

    private fun fetchMdc(uri: String = "/mdc"): Map<String, String> =
        client
            .get()
            .uri(uri)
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
    fun `MDC holds flow on subscribe and after thread hop`() {
        val mdc = fetchMdc()

        assertEquals("Test Flow", mdc["flowOnSubscribe"])
        assertEquals("Test Flow", mdc[FLOW_MDC])
    }

    @Test
    fun `MDC holds flow while handling error emitted by handler`() = assertEquals("Test Flow", fetchMdc("/mdc/error")[FLOW_MDC])

    @Test
    fun `MDC holds flow while handling validation error`() = assertEquals("Test Flow", fetchMdc("/mdc/validated/abc")[FLOW_MDC])

    @Test
    fun `Unmatched requests keep their error status`() {
        client
            .get()
            .uri("/missing")
            .exchange()
            .expectStatus()
            .isNotFound
        client
            .post()
            .uri("/mdc")
            .exchange()
            .expectStatus()
            .isEqualTo(405)
    }

    @Test
    fun `Each request gets its own trace id`() = assertNotEquals(fetchMdc()["traceId"], fetchMdc()["traceId"])
}
