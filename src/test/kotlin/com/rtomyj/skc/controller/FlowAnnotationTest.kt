package com.rtomyj.skc.controller

import com.rtomyj.skc.util.Flow
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.core.type.filter.AnnotationTypeFilter
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@Tag("Controller")
class FlowAnnotationTest {
    @Test
    fun `Every endpoint declares a Flow so its logs carry app flow`() {
        val scanner = ClassPathScanningCandidateComponentProvider(false).apply { addIncludeFilter(AnnotationTypeFilter(RestController::class.java)) }
        val endpoints =
            scanner
                .findCandidateComponents(javaClass.packageName)
                .map { Class.forName(it.beanClassName) }
                .flatMap { it.declaredMethods.toList() }
                .filter { AnnotatedElementUtils.hasAnnotation(it, RequestMapping::class.java) }

        assertTrue(endpoints.isNotEmpty())
        val missing = endpoints.filter { it.getAnnotation(Flow::class.java) == null }.map { "${it.declaringClass.simpleName}.${it.name}" }
        assertTrue(missing.isEmpty(), "Endpoints missing @Flow: $missing")
    }
}
