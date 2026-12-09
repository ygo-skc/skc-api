package com.rtomyj.skc.config.filter

import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import org.springframework.mock.web.server.MockServerWebExchange
import org.springframework.web.server.WebFilterChain
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ResponseFilterTest {
    private fun exchangeWithStatus(status: HttpStatus): MockServerWebExchange {
        val exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/path"))
        val chain =
            WebFilterChain {
                it.response.statusCode = status
                it.response.setComplete()
            }
        ResponseFilter().filter(exchange, chain).block()
        return exchange
    }

    @Test
    fun `Cache-Control set on 2xx`() {
        val exchange = exchangeWithStatus(HttpStatus.OK)
        assertEquals("max-age=300", exchange.response.headers.getFirst(HttpHeaders.CACHE_CONTROL))
    }

    @Test
    fun `Cache-Control omitted on 5xx`() {
        val exchange = exchangeWithStatus(HttpStatus.INTERNAL_SERVER_ERROR)
        assertNull(exchange.response.headers.getFirst(HttpHeaders.CACHE_CONTROL))
    }
}
