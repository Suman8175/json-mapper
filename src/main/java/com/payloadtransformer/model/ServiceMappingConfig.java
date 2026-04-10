package com.payloadtransformer.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * Holds the full mapping config for one external service.
 *
 * Corresponds to one service block in mapping-config.json:
 *
 * "serviceC": {
 *   "request": [
 *     { "from": "name",  "to": "fullname" },
 *     { "from": "city",  "to": "address.city" }
 *   ],
 *   "response": [
 *     { "from": "respCode", "to": "responseCode" },
 *     { "from": "txnRef",   "to": "transactionRef" }
 *   ]
 * }
 *
 * Both "request" and "response" are optional.
 * If "response" is omitted, reverseTransform() returns an empty map
 * (keys must then match your DTO field names naturally via Jackson).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ServiceMappingConfig {

    /**
     * Outbound mappings: internal domain → external service JSON.
     */
    private List<FieldMapping> request;

    /**
     * Inbound mappings: external service response → internal DTO.
     */
    private List<FieldMapping> response;

    public List<FieldMapping> getRequest() {
        return request != null ? request : Collections.emptyList();
    }

    public List<FieldMapping> getResponse() {
        return response != null ? response : Collections.emptyList();
    }
}
