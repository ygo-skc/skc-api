package com.rtomyj.skc.config.filter

import org.springframework.http.HttpHeaders
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono

@Component
class ResponseFilter : WebFilter {
    override fun filter(
        serverWebExchange: ServerWebExchange,
        chain: WebFilterChain,
    ): Mono<Void> {
        val response = serverWebExchange.response
        // only allow clients to cache non 5XX errors
        response.beforeCommit {
            if (response.statusCode?.is5xxServerError != true) {
                response.headers.add(HttpHeaders.CACHE_CONTROL, "max-age=300")
            }
            Mono.empty()
        }
        return chain.filter(serverWebExchange)
    }
}
