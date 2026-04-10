package com.payloadtransformer.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.payloadtransformer.PayloadTransformer;
import com.payloadtransformer.loader.MappingConfigLoader;
import com.payloadtransformer.transform.TransformRegistry;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.core.io.ResourceLoader;

/**
 * Spring Boot auto-configuration for the PayloadTransformer library.
 *
 * Registered via:
 *   META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
 *
 * Consumer apps get all beans injected automatically — no @Enable* annotation needed.
 * Any bean can be overridden with your own @Bean using @ConditionalOnMissingBean.
 */
@AutoConfiguration
@EnableConfigurationProperties(MappingProperties.class)
@ComponentScan(basePackages = "com.payloadtransformer")
public class PayloadTransformerAutoConfiguration {

    /**
     * Jackson ObjectMapper with Java 8 time support.
     * Skipped if consumer app already defines one — theirs wins.
     */
    @Bean
    @ConditionalOnMissingBean(ObjectMapper.class)
    public ObjectMapper payloadTransformerObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }

    @Bean
    @ConditionalOnMissingBean
    public TransformRegistry transformRegistry() {
        return new TransformRegistry();
    }

    @Bean
    @ConditionalOnMissingBean
    public MappingConfigLoader mappingConfigLoader(
            MappingProperties properties,
            ResourceLoader resourceLoader,
            ObjectMapper objectMapper) {
        return new MappingConfigLoader(properties, resourceLoader, objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public PayloadTransformer payloadTransformer(
            MappingConfigLoader loader,
            TransformRegistry registry,
            ObjectMapper objectMapper) {
        return new PayloadTransformer(loader, registry, objectMapper);
    }
}
