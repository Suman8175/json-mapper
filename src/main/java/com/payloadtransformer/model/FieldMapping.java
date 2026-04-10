package com.payloadtransformer.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Represents a single field mapping rule.
 *
 * Used for both directions:
 *   - Request  (outbound): from = your internal field, to = their API field
 *   - Response (inbound) : from = their response field, to = your DTO field
 *
 * Example JSON entries:
 *   { "from": "name",         "to": "fullname" }
 *   { "from": "address.city", "to": "billing.cityName" }
 *   { "from": "isActive",     "to": "status",  "transform": "boolToYN" }
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class FieldMapping {

    /**
     * Source path in dot-notation.
     * For request: internal domain field  (e.g. "address.city")
     * For response: external response key (e.g. "billing.cityName")
     */
    private String from;

    /**
     * Target path in dot-notation.
     * For request: external service key   (e.g. "billing.cityName")
     * For response: internal DTO field    (e.g. "address.city")
     */
    private String to;

    /**
     * Optional transform function name registered in TransformRegistry.
     * e.g. "boolToYN", "dateToUnix", "uppercase", "ynToBool"
     * If null or blank, value is copied as-is.
     */
    private String transform;
}
