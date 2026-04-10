package com.payloadtransformer.loader;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payloadtransformer.config.MappingProperties;
import com.payloadtransformer.model.FieldMapping;
import com.payloadtransformer.model.ServiceMappingConfig;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Loads and caches the field mapping configuration from JSON.
 *
 * Config file path is set via application.yml:
 *   payload-transformer:
 *     mapping-config-path: classpath:mappings/mapping-config.json
 *
 * Expected JSON structure — each service has "request" and "response" blocks:
 *
 * {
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
 * }
 *
 * Both "request" and "response" are optional per service.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MappingConfigLoader {

    private final MappingProperties properties;
    private final ResourceLoader resourceLoader;
    private final ObjectMapper objectMapper;

    // serviceName → ServiceMappingConfig { request[], response[] }
    private Map<String, ServiceMappingConfig> configCache;

    @PostConstruct
    public void load() {
        String path = properties.getMappingConfigPath();
        log.info("PayloadTransformer: loading mapping config from '{}'", path);
        try {
            InputStream inputStream = resourceLoader.getResource(path).getInputStream();
            configCache = objectMapper.readValue(
                    inputStream,
                    new TypeReference<Map<String, ServiceMappingConfig>>() {}
            );
            log.info("PayloadTransformer: loaded mappings for {} services: {}",
                    configCache.size(), configCache.keySet());
        } catch (IOException e) {
            throw new IllegalStateException(
                "PayloadTransformer: failed to load mapping config from '" + path + "'", e);
        }
    }

    /**
     * Get REQUEST (outbound) mappings for a service.
     * These define how your internal fields map to the external service's JSON.
     */
    public List<FieldMapping> getRequestMappings(String serviceName) {
        return getServiceConfig(serviceName).getRequest();
    }

    /**
     * Get RESPONSE (inbound) mappings for a service.
     * These define how the external service's response keys map to your DTO fields.
     */
    public List<FieldMapping> getResponseMappings(String serviceName) {
        return getServiceConfig(serviceName).getResponse();
    }

    /**
     * Get the full config for a service (both request + response).
     */
    public ServiceMappingConfig getServiceConfig(String serviceName) {
        if (configCache == null) {
            log.warn("PayloadTransformer: config cache not loaded yet for service '{}'", serviceName);
            return new ServiceMappingConfig();
        }
        ServiceMappingConfig config = configCache.get(serviceName);
        if (config == null) {
            log.warn("PayloadTransformer: no mapping config found for service '{}'. Available: {}",
                    serviceName, configCache.keySet());
            return new ServiceMappingConfig();
        }
        return config;
    }

    /**
     * Reload config at runtime without restarting the app.
     * Useful if config is externalised (DB, remote config server, etc.).
     */
    public void reload() {
        log.info("PayloadTransformer: reloading mapping config...");
        load();
    }

    public Map<String, ServiceMappingConfig> getAllMappings() {
        return Collections.unmodifiableMap(configCache);
    }
}
