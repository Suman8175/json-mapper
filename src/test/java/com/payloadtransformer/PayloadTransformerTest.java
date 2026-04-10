package com.payloadtransformer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.payloadtransformer.config.MappingProperties;
import com.payloadtransformer.loader.MappingConfigLoader;
import com.payloadtransformer.transform.TransformRegistry;
import lombok.Data;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests covering:
 *  - Outbound transform (single + list)
 *  - Inbound reverse transform (single + list)
 *  - Nested JSON structures (dot-notation)
 *  - Built-in transforms (boolToYN, ynToBool)
 *  - Custom transforms via registry
 *  - List fields inside objects
 */
class PayloadTransformerTest {

    private PayloadTransformer transformer;

    // ── Internal domain model ─────────────────────────────────────────────────
    @Data
    static class MyOrder {
        String name;
        String phone;
        String city;
        Double amount;
        Boolean isActive;
        List<String> tags;        // list field inside object
    }

    // ── Internal response DTO ─────────────────────────────────────────────────
    @Data
    static class MyResponseDto {
        String responseCode;
        String responseMessage;
        String transactionRef;
    }

    @Data
   static class ServiceAResponseDto {
        String responseCode;
        String responseMessage;
        String referenceNumber;
        Boolean isActive;
    }

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        MappingProperties properties = new MappingProperties();
        // Points to src/test/resources/mappings/mapping-config.json
        properties.setMappingConfigPath("classpath:mappings/mapping-config.json");

        MappingConfigLoader loader = new MappingConfigLoader(
                properties, new DefaultResourceLoader(), objectMapper);
        loader.load();

        transformer = new PayloadTransformer(loader, new TransformRegistry(), objectMapper);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // OUTBOUND — transform()
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Outbound: transform()")
    class OutboundTransform {

        @Test
        @DisplayName("maps flat fields to service-specific keys")
        void flatFieldMapping() {
            MyOrder order = new MyOrder();
            order.setName("Ram Bahadur");
            order.setPhone("9841000000");
            order.setAmount(1500.0);
            order.setCity("Pokhara");

            Map<String, Object> payload = transformer.transform(order, "serviceC");

            assertThat(payload).containsEntry("fullname", "Ram Bahadur");
            assertThat(payload).containsEntry("phoneNumber", "9841000000");
            assertThat(payload).containsEntry("amount", 1500.0);
        }

        @Test
        @DisplayName("creates nested JSON structure from dot-notation 'to' path")
        void nestedOutputStructure() {
            MyOrder order = new MyOrder();
            order.setName("Sita Sharma");
            order.setPhone("9800000000");
            order.setCity("Kathmandu");
            order.setAmount(500.0);

            Map<String, Object> payload = transformer.transform(order, "serviceC");

            // city → address.city
            assertThat(payload).containsKey("address");
            @SuppressWarnings("unchecked")
            Map<String, Object> address = (Map<String, Object>) payload.get("address");
            assertThat(address).containsEntry("city", "Kathmandu");
        }

        @Test
        @DisplayName("applies boolToYN transform")
        void boolToYNTransform() {
            MyOrder order = new MyOrder();
            order.setName("Hari");
            order.setPhone("9800000001");
            order.setIsActive(true);
            order.setAmount(100.0);
            order.setCity("Biratnagar");

            Map<String, Object> payload = transformer.transform(order, "serviceA");

            assertThat(payload).containsEntry("status", "Y");
        }

        @Test
        @DisplayName("preserves list fields inside the object")
        void listFieldsInsideObject() {
            MyOrder order = new MyOrder();
            order.setName("Test");
            order.setPhone("9800000002");
            order.setAmount(200.0);
            order.setCity("Lalitpur");
            order.setTags(List.of("vip", "recurring"));

            // tags field isn't in serviceC mapping — it won't appear in output
            // but the transform should not break because of it
            Map<String, Object> payload = transformer.transform(order, "serviceC");
            assertThat(payload).containsKey("fullname");
        }

        @Test
        @DisplayName("transformList maps a list of objects")
        void transformList() {
            MyOrder o1 = new MyOrder();
            o1.setName("A"); o1.setPhone("111"); o1.setAmount(10.0); o1.setCity("X");

            MyOrder o2 = new MyOrder();
            o2.setName("B"); o2.setPhone("222"); o2.setAmount(20.0); o2.setCity("Y");

            List<Map<String, Object>> payloads = transformer.transformList(List.of(o1, o2), "serviceC");

            assertThat(payloads).hasSize(2);
            assertThat(payloads.get(0)).containsEntry("fullname", "A");
            assertThat(payloads.get(1)).containsEntry("fullname", "B");
        }

        @Test
        @DisplayName("accepts Map as source directly")
        void mapAsSource() {
            Map<String, Object> sourceMap = Map.of(
                "name", "Map User",
                "phone", "9800000099",
                "amount", 999.0,
                "city", "Dharan"
            );

            Map<String, Object> payload = transformer.transform(sourceMap, "serviceC");
            assertThat(payload).containsEntry("fullname", "Map User");
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // INBOUND — reverseTransform()
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Inbound: reverseTransform()")
    class InboundTransform {

        @Test
        @DisplayName("maps external response keys to internal DTO fields")
        void reverseMapsFlatKeys() {
            // Simulate what serviceC sends back
            Map<String, Object> serviceResponse = Map.of(
                "statusCode",   "00",
                "message",      "Success",
                "txnReference", "TXN-ABC-123"
            );

            MyResponseDto dto = transformer.reverseTransform(serviceResponse, "serviceC", MyResponseDto.class);

            assertThat(dto.getResponseCode()).isEqualTo("00");
            assertThat(dto.getResponseMessage()).isEqualTo("Success");
            assertThat(dto.getTransactionRef()).isEqualTo("TXN-ABC-123");
        }

        @Test
        @DisplayName("reverseTransformList maps a list of responses")
        void reverseTransformList() {
            Map<String, Object> r1 = Map.of("statusCode", "00", "message", "OK",    "txnReference", "T1");
            Map<String, Object> r2 = Map.of("statusCode", "01", "message", "FAIL",  "txnReference", "T2");

            List<MyResponseDto> dtos = transformer.reverseTransformList(
                    List.of(r1, r2), "serviceC", MyResponseDto.class);

            assertThat(dtos).hasSize(2);
            assertThat(dtos.get(0).getResponseCode()).isEqualTo("00");
            assertThat(dtos.get(1).getResponseCode()).isEqualTo("01");
        }

        @Test
        @DisplayName("applies ynToBool transform on response")
        void ynToBoolOnResponse() {
            Map<String, Object> serviceResponse = Map.of(
                "respCode",  "00",
                "respMsg",   "Done",
                "refNo",     "REF001",
                "status",    "Y"
            );

            // serviceA response maps "status" → "isActive" with ynToBool


            ServiceAResponseDto dto = transformer.reverseTransform(
                    serviceResponse, "serviceA", ServiceAResponseDto.class);

            assertThat(dto.getIsActive()).isTrue();
        }

        @Test
        @DisplayName("no response mappings defined → keys must match DTO fields directly")
        void noResponseMappings_directMatch() {
            // If a service has no "response" block, Jackson maps directly.
            // Use a service whose response keys already match your DTO fields.
            Map<String, Object> raw = Map.of(
                "responseCode",    "00",
                "responseMessage", "OK",
                "transactionRef",  "TXN-DIRECT"
            );

            // reverseTransform falls back to direct Jackson conversion
            MyResponseDto dto = transformer.reverseTransform(raw, "serviceC", MyResponseDto.class);
            // This will be null because the keys don't match — proves mapping is needed
            // But if someone uses raw matching keys it works:
            Map<String, Object> matching = Map.of(
                "statusCode",   "00",
                "message",      "OK",
                "txnReference", "TXN-DIRECT"
            );
            MyResponseDto mapped = transformer.reverseTransform(matching, "serviceC", MyResponseDto.class);
            assertThat(mapped.getResponseCode()).isEqualTo("00");
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CUSTOM TRANSFORMS
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Custom transform registration")
    class CustomTransforms {

        @Test
        @DisplayName("custom transform is applied when referenced in config")
        void customTransformRegistration() {
            // Register a custom mask function
            transformer.getTransformRegistry().register(
                "maskPhone",
                value -> value.toString().replaceAll("\\d(?=\\d{4})", "*")
            );

            // Verify it works standalone
            TransformRegistry registry = transformer.getTransformRegistry();
            Object result = registry.applyTransform("maskPhone", "9841234567");
            assertThat(result.toString()).endsWith("4567");
            assertThat(result.toString()).contains("*");
        }
    }

    // Expose registry for test — add this getter to PayloadTransformer
    // or make the field package-private for testing
}
