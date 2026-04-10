package com.payloadtransformer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payloadtransformer.loader.MappingConfigLoader;
import com.payloadtransformer.model.FieldMapping;
import com.payloadtransformer.transform.TransformRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Core transformer — the single bean you inject anywhere in your app.
 *
 * ── OUTBOUND (your object → their JSON) ──────────────────────────────────────
 *
 *   Map<String, Object> payload = transformer.transform(myOrder, "serviceC");
 *   restTemplate.postForEntity(url, payload, Void.class);
 *
 *   // For bulk / list endpoints:
 *   List<Map<String,Object>> payload = transformer.transformList(orders, "serviceC");
 *
 * ── INBOUND (their response → your DTO) ──────────────────────────────────────
 *
 *   // When response keys differ from your DTO fields:
 *   Map<String,Object> raw = restTemplate.postForObject(url, payload, Map.class);
 *   MyResponseDto dto = transformer.reverseTransform(raw, "serviceC", MyResponseDto.class);
 *
 *   // For list responses:
 *   List<Map<String,Object>> rawList = restTemplate.exchange(..., new ParameterizedTypeReference<>(){}).getBody();
 *   List<MyResponseDto> dtos = transformer.reverseTransformList(rawList, "serviceC", MyResponseDto.class);
 *
 * ── MAPPING CONFIG ────────────────────────────────────────────────────────────
 *
 *   mapping-config.json — no code changes needed when adding a new service:
 *
 *   "serviceC": {
 *     "request": [
 *       { "from": "name",  "to": "fullname" },
 *       { "from": "city",  "to": "address.city" }
 *     ],
 *     "response": [
 *       { "from": "respCode", "to": "responseCode" },
 *       { "from": "txnRef",   "to": "transactionRef" }
 *     ]
 *   }
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayloadTransformer {

    private final MappingConfigLoader configLoader;
    private final TransformRegistry transformRegistry;
    private final ObjectMapper objectMapper;

    // ─────────────────────────────────────────────────────────────────────────
    // OUTBOUND — your domain object → external service JSON
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Transform a single domain object into an external service payload.
     *
     * @param source      Any POJO, record, or Map representing your internal model
     * @param serviceName Key in mapping-config.json (e.g. "serviceC")
     * @return            Map structured as the external service expects
     */
    public Map<String, Object> transform(Object source, String serviceName) {
        Map<String, Object> sourceMap = toMap(source);
        List<FieldMapping> mappings = configLoader.getRequestMappings(serviceName);

        if (mappings.isEmpty()) {
            log.warn("PayloadTransformer: no REQUEST mappings for '{}' — returning raw source map", serviceName);
            return sourceMap;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        for (FieldMapping mapping : mappings) {
            Object value = getNestedValue(sourceMap, mapping.getFrom());
            if (value == null) {
                log.debug("PayloadTransformer: field '{}' is null/missing in source", mapping.getFrom());
                continue;
            }
            Object transformed = transformRegistry.applyTransform(mapping.getTransform(), value);
            setNestedValue(result, mapping.getTo(), transformed);
        }

        log.debug("PayloadTransformer: [{}] request → {} fields mapped", serviceName, mappings.size());
        return result;
    }

    /**
     * Transform a list of domain objects — use for bulk / array body endpoints.
     *
     * @param sourceList  List of POJOs, records, or Maps
     * @param serviceName Key in mapping-config.json
     * @return            List of Maps, each structured for the external service
     */
    public List<Map<String, Object>> transformList(List<?> sourceList, String serviceName) {
        if (sourceList == null || sourceList.isEmpty()) return List.of();
        return sourceList.stream()
                .map(item -> transform(item, serviceName))
                .collect(Collectors.toList());
    }

    /**
     * Transform and serialize directly to a JSON string.
     * Convenience method when you need a String body.
     */
    public String transformToJson(Object source, String serviceName) {
        try {
            return objectMapper.writeValueAsString(transform(source, serviceName));
        } catch (Exception e) {
            throw new PayloadTransformException(
                "Failed to serialize transformed payload for service: " + serviceName, e);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // INBOUND — external service response → your DTO
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Map an external service's response back to your internal DTO.
     *
     * Uses the "response" block in mapping-config.json to rename keys
     * from the external service's naming convention to yours.
     *
     * @param serviceResponse Raw Map from the external service response
     * @param serviceName     Key in mapping-config.json
     * @param targetType      Your DTO class to deserialize into
     * @return                Populated instance of your DTO
     */
    public <T> T reverseTransform(Map<String, Object> serviceResponse, String serviceName, Class<T> targetType) {
        List<FieldMapping> mappings = configLoader.getResponseMappings(serviceName);

        if (mappings.isEmpty()) {
            // No response mappings defined — keys must already match your DTO.
            // Jackson will handle it directly.
            log.debug("PayloadTransformer: no RESPONSE mappings for '{}' — mapping keys directly", serviceName);
            return objectMapper.convertValue(serviceResponse, targetType);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        for (FieldMapping mapping : mappings) {
            Object value = getNestedValue(serviceResponse, mapping.getFrom()); // their key
            if (value == null) {
                log.debug("PayloadTransformer: response field '{}' is null/missing", mapping.getFrom());
                continue;
            }
            Object transformed = transformRegistry.applyTransform(mapping.getTransform(), value);
            setNestedValue(result, mapping.getTo(), transformed); // your key
        }

        log.debug("PayloadTransformer: [{}] response → {} fields mapped to {}", serviceName, mappings.size(), targetType.getSimpleName());
        return objectMapper.convertValue(result, targetType);
    }

    /**
     * Map a list of external service responses back to a list of your DTOs.
     * Use when the external API returns a JSON array.
     *
     * @param serviceResponseList List of raw Maps from the external service
     * @param serviceName         Key in mapping-config.json
     * @param targetType          Your DTO class
     * @return                    List of populated DTO instances
     */
    public <T> List<T> reverseTransformList(List<Map<String, Object>> serviceResponseList,
                                             String serviceName,
                                             Class<T> targetType) {
        if (serviceResponseList == null || serviceResponseList.isEmpty()) return List.of();
        return serviceResponseList.stream()
                .map(item -> reverseTransform(item, serviceName, targetType))
                .collect(Collectors.toList());
    }

    /**
     * Convenience: takes the raw response Object from RestTemplate
     * (which may come back as a LinkedHashMap) and casts safely.
     *
     * Usage:
     *   Object raw = restTemplate.postForObject(url, payload, Object.class);
     *   MyResponseDto dto = transformer.reverseTransformRaw(raw, "serviceC", MyResponseDto.class);
     */
    @SuppressWarnings("unchecked")
    public <T> T reverseTransformRaw(Object rawResponse, String serviceName, Class<T> targetType) {
        if (rawResponse instanceof Map<?, ?> map) {
            return reverseTransform((Map<String, Object>) map, serviceName, targetType);
        }
        throw new PayloadTransformException(
            "reverseTransformRaw: expected a Map response from service '" + serviceName +
            "' but got: " + (rawResponse == null ? "null" : rawResponse.getClass().getName()) +
            ". For list responses use reverseTransformList().");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Nested path helpers — dot-notation (e.g. "address.city")
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Read a value from a nested map using dot-notation path.
     *   getNestedValue(map, "address.city") → map["address"]["city"]
     */
    @SuppressWarnings("unchecked")
    Object getNestedValue(Map<String, Object> source, String path) {
        String[] keys = path.split("\\.");
        Object current = source;
        for (String key : keys) {
            if (current instanceof Map<?, ?> map) {
                current = ((Map<String, Object>) map).get(key);
            } else {
                return null;
            }
        }
        return current;
    }

    /**
     * Write a value into a nested map using dot-notation path.
     * Creates intermediate maps as needed.
     *   setNestedValue(result, "billing.address.city", "Pokhara")
     *   → result = { "billing": { "address": { "city": "Pokhara" } } }
     */
    @SuppressWarnings("unchecked")
    void setNestedValue(Map<String, Object> target, String path, Object value) {
        String[] keys = path.split("\\.");
        Map<String, Object> current = target;
        for (int i = 0; i < keys.length - 1; i++) {
            current = (Map<String, Object>) current.computeIfAbsent(
                keys[i], k -> new LinkedHashMap<>()
            );
        }
        current.put(keys[keys.length - 1], value);
    }

    /**
     * Access the TransformRegistry to register custom transform functions.
     *
     * Example:
     *   transformer.getTransformRegistry().register("maskPhone",
     *       value -> value.toString().replaceAll("\\d(?=\\d{4})", "*"));
     */
    public TransformRegistry getTransformRegistry() {
        return transformRegistry;
    }

    /**
     * Convert any POJO, record, or Map to a flat Map<String, Object> via Jackson.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(Object source) {
        if (source instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        return objectMapper.convertValue(source, Map.class);
    }
}
