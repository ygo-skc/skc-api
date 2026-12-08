package com.rtomyj.skc.util

// feature being used, logged as app.flow on every log of a request - read by RequestFilter
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Flow(
    val value: String,
)
