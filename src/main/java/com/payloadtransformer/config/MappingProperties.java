package com.payloadtransformer.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for the PayloadTransformer library.
 *
 * application.yml:
 *   payload-transformer:
 *     mapping-config-path: classpath:mappings/mapping-config.json
 */
@Data
@ConfigurationProperties(prefix = "payload-transformer")
public class MappingProperties {

    /**
     * Path to the JSON field mapping config file.
     * Supports Spring Resource paths: classpath:, file:, http:, etc.
     * Default: classpath:mappings/mapping-config.json
     */
    private String mappingConfigPath = "classpath:mappings/mapping-config.json";
}
