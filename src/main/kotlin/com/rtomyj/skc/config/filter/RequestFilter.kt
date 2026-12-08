package com.rtomyj.skc.config.filter

import com.rtomyj.skc.util.Flow
import com.rtomyj.skc.util.constant.AppConstants.CLIENT_IP_MDC
import io.micrometer.context.integration.Slf4jThreadLocalAccessor
import org.springframework.http.HttpHeaders.USER_AGENT
import org.springframework.http.server.reactive.ServerHttpRequest
import org.springframework.stereotype.Component
import org.springframework.web.reactive.result.method.annotation.RequestMappingHandlerMapping
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono
import kotlin.jvm.optionals.getOrNull

@Component
class RequestFilter(
    private val handlerMapping: RequestMappingHandlerMapping,
) : WebFilter {
    companion object {
        private const val X_FORWARDED_FOR = "X-Forwarded-For"
        private const val CLIENT_ID_NAME = "CLIENT_ID"
        private const val REQ_PATH_MDC = "reqPath"
        private const val CLIENT_ID_MDC = "clientID"
        private const val USER_AGENT_MDC = "userAgent"
        private const val FLOW_MDC = "appFlow"

        // keys owned by this filter - propagation restores only these so tracing's traceId/spanId survive thread hops
        val MDC_KEYS = listOf(CLIENT_IP_MDC, REQ_PATH_MDC, CLIENT_ID_MDC, USER_AGENT_MDC, FLOW_MDC)

        /**
         * Builds MDC values for a request. MDC is used to hold useful info that will later be used in logs to better track requests.
         * @param request Contains useful information about new requests to the server from the client that will be used to access IP address and header information.
         * @param flow Value of the matched handler's @Flow, if any.
         */
        fun mdcValues(
            request: ServerHttpRequest,
            flow: String? = null,
        ): Map<String, String?> {
            val headers = request.headers
            val clientIP =
                if (headers
                        .getFirst(X_FORWARDED_FOR)
                        .isNullOrBlank()
                ) {
                    request.remoteAddress?.address?.hostAddress ?: ""
                } else {
                    headers.getFirst(X_FORWARDED_FOR)
                }
            val queryParams = if (request.uri.query.isNullOrBlank()) "" else "?" + request.uri.query

            // proxies and load balancers will forward client IP address in HTTP_X_FORWARDED_FOR header. If header exists, use value. Otherwise, use requests IP
            return mapOf(
                CLIENT_IP_MDC to
                    clientIP
                        ?.replace("[", "")
                        ?.replace("]", ""),
                REQ_PATH_MDC to request.uri.path + queryParams,
                CLIENT_ID_MDC to headers.getFirst(CLIENT_ID_NAME),
                USER_AGENT_MDC to headers.getFirst(USER_AGENT),
                FLOW_MDC to flow,
            )
        }
    }

    // MDC is restored from this context entry on every thread hop, see ContextPropagationConfig
    override fun filter(
        serverWebExchange: ServerWebExchange,
        chain: WebFilterChain,
    ): Mono<Void> =
        handlerMapping
            .getHandlerInternal(serverWebExchange)
            .mapNotNull { it.getMethodAnnotation(Flow::class.java)?.value }
            .onErrorComplete(ResponseStatusException::class.java) // path matched but request can't be served (405, 406, 415) - DispatcherHandler reports it
            .singleOptional()
            .flatMap { flow ->
                chain
                    .filter(serverWebExchange)
                    .contextWrite { it.put(Slf4jThreadLocalAccessor.KEY, mdcValues(serverWebExchange.request, flow.getOrNull())) }
            }
}
