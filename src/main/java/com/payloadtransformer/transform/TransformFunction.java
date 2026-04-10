package com.payloadtransformer.transform;

/**
 * Functional interface for a value transformation.
 *
 * Register implementations in TransformRegistry:
 *   registry.register("maskPhone", value -> value.toString().replaceAll("\\d(?=\\d{4})", "*"));
 */
@FunctionalInterface
public interface TransformFunction {
    Object apply(Object value);
}
