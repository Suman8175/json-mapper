package com.payloadtransformer.model;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the full mapping config for one external service.
 *
 * Supports TWO formats:
 *
 * ── OLD FORMAT (backward compatible) ──
 * "serviceA": {
 *   "request": [{ "from": "name", "to": "firstName" }, ...],
 *   "response": [{ "from": "respCode", "to": "responseCode" }, ...]
 * }
 *
 * ── NEW FORMAT (multiple operations) ──
 * "serviceA": {
 *   "login": {
 *     "request": [{ "from": "username", "to": "user" }, ...],
 *     "response": [{ "from": "token", "to": "authToken" }, ...]
 *   },
 *   "payment": {
 *     "request": [{ "from": "amount", "to": "amt" }, ...],
 *     "response": [{ "from": "txnId", "to": "transactionId" }, ...]
 *   }
 * }
 *
 * When using old format, use transform(obj, "serviceA")
 * When using new format, use transform(obj, "serviceA", "login")
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ServiceMappingConfig {

    /**
     * Top-level request mappings (OLD FORMAT).
     * Used when service has simple request/response without operations.
     */
    private List<FieldMapping> request;

    /**
     * Top-level response mappings (OLD FORMAT).
     * Used when service has simple request/response without operations.
     */
    private List<FieldMapping> response;

    /**
     * NEW FORMAT: Named operations (login, payment, refund, etc.)
     * Each operation has its own request/response mappings.
     * Key = operation name, Value = OperationConfig with request/response.
     */
    private Map<String, OperationConfig> operations = new HashMap<>();

    /**
     * Jackson will call this for any unknown properties.
     * Used to capture operation blocks in new format.
     */
    @JsonAnySetter
    public void setOperation(String operationName, Object value) {
        if (value instanceof Map<?, ?> map) {
            try {
                // Use ObjectMapper to properly deserialize nested lists
                ObjectMapper mapper = new ObjectMapper();
                
                @SuppressWarnings("unchecked")
                List<FieldMapping> req = mapper.convertValue(
                    map.get("request"), 
                    mapper.getTypeFactory().constructCollectionType(List.class, FieldMapping.class)
                );
                
                @SuppressWarnings("unchecked")
                List<FieldMapping> resp = mapper.convertValue(
                    map.get("response"), 
                    mapper.getTypeFactory().constructCollectionType(List.class, FieldMapping.class)
                );
                
                OperationConfig opConfig = new OperationConfig(req, resp);
                operations.put(operationName, opConfig);
            } catch (Exception e) {
                // Ignore if it's not a valid operation
            }
        }
    }

    public List<FieldMapping> getRequest() {
        return request != null ? request : Collections.emptyList();
    }

    public List<FieldMapping> getResponse() {
        return response != null ? response : Collections.emptyList();
    }

    /**
     * Get operation-specific request mappings.
     * Returns empty list if operation doesn't exist.
     */
    public List<FieldMapping> getOperationRequest(String operationName) {
        OperationConfig config = operations.get(operationName);
        return config != null && config.getRequest() != null ? config.getRequest() : Collections.emptyList();
    }

    /**
     * Get operation-specific response mappings.
     * Returns empty list if operation doesn't exist.
     */
    public List<FieldMapping> getOperationResponse(String operationName) {
        OperationConfig config = operations.get(operationName);
        return config != null && config.getResponse() != null ? config.getResponse() : Collections.emptyList();
    }

    /**
     * Check if this service supports the given operation.
     */
    public boolean hasOperation(String operationName) {
        return operations.containsKey(operationName);
    }

    /**
     * Inner class to hold request/response for a single operation.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class OperationConfig {
        private List<FieldMapping> request;
        private List<FieldMapping> response;
    }
}
