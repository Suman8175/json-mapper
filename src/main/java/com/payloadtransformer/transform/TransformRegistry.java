package com.payloadtransformer.transform;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Registry for all transform functions (built-in + custom).
 *
 * Auto-configured with built-in transforms on startup.
 * Consumer apps can inject this bean and register custom transforms.
 *
 * Example (in your Spring Boot app):
 *
 *   @Autowired TransformRegistry registry;
 *
 *   // Mask all but last 4 digits of a phone number
 *   registry.register("maskPhone", value ->
 *       value.toString().replaceAll("\\d(?=\\d{4})", "*"));
 *
 *   // Convert to Nepali date (plug in your own logic)
 *   registry.register("toNepaliDate", value ->
 *       NepaliCalendar.fromIso(value.toString()));
 */
@Slf4j
@Component
public class TransformRegistry {

    private final Map<String, TransformFunction> functions = new HashMap<>();

    public TransformRegistry() {
        functions.putAll(BuiltInTransforms.ALL);
        log.info("PayloadTransformer: registered {} built-in transforms: {}",
                functions.size(), functions.keySet());
    }

    /**
     * Register a custom transform function.
     * Overwrites if the name already exists (allows overriding built-ins).
     */
    public void register(String name, TransformFunction function) {
        functions.put(name, function);
        log.debug("PayloadTransformer: registered custom transform '{}'", name);
    }

    public Optional<TransformFunction> get(String name) {
        return Optional.ofNullable(functions.get(name));
    }

    /**
     * Apply a named transform to a value.
     * Returns the original value unchanged if transform name is null or not registered.
     */
    public Object applyTransform(String transformName, Object value) {
        if (transformName == null || transformName.isBlank()) return value;

        return get(transformName)
                .map(fn -> fn.apply(value))
                .orElseGet(() -> {
                    log.warn("PayloadTransformer: transform '{}' not found, returning value as-is", transformName);
                    return value;
                });
    }

    public Map<String, TransformFunction> getAllRegistered() {
        return Map.copyOf(functions);
    }
}
