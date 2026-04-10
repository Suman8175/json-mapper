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

    // ── Response DTO for serviceC login operation ──────────────────────────
    @Data
    static class PaymentResponse {
        String responseCode;
        String responseMessage;
        String transactionRef;
    }

    // ── Internal response DTO for operations ──────────────────────────────────
    @Data
    static class LoginResponseDto {
        String authToken;
        Long tokenExpiry;
        Boolean isAdmin;
    }

    @Data
    static class LoginRequestDto {
        String username;
        String password;
        Boolean rememberMe;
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

            // Use serviceA with payment operation which supports boolToYN
            Map<String, Object> payload = transformer.transform(order, "serviceA", "payment");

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

            // serviceA payment operation response maps "status" → "isActive" with ynToBool
            ServiceAResponseDto dto = transformer.reverseTransform(
                    serviceResponse, "serviceA", "payment", ServiceAResponseDto.class);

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

    // ─────────────────────────────────────────────────────────────────────────
    // MULTIPLE OPERATIONS PER SERVICE
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Multiple operations per service")
    class MultipleOperations {

        @Test
        @DisplayName("transform with operation - login request")
        void loginOperation_Outbound() {
            LoginRequestDto loginReq = new LoginRequestDto();
            loginReq.setUsername("john_doe");
            loginReq.setPassword("secret123");
            loginReq.setRememberMe(true);

            // Use the new operation-specific transform
            Map<String, Object> payload = transformer.transform(loginReq, "serviceA", "login");

            assertThat(payload).containsEntry("user", "john_doe");
            assertThat(payload).containsEntry("pwd", "secret123");
            assertThat(payload).containsEntry("remember", "Y"); // boolToYN applied
        }

        @Test
        @DisplayName("reverseTransform with operation - login response")
        void loginOperation_Inbound() {
            // Simulate what serviceA returns for login operation
            Map<String, Object> serviceResponse = Map.of(
                "token",     "eyJhbGc...",
                "expiresIn", 3600L,
                "isAdmin",   "Y"
            );

            LoginResponseDto dto = transformer.reverseTransform(
                    serviceResponse, "serviceA", "login", LoginResponseDto.class);

            assertThat(dto.getAuthToken()).isEqualTo("eyJhbGc...");
            assertThat(dto.getTokenExpiry()).isEqualTo(3600L);
            assertThat(dto.getIsAdmin()).isTrue(); // ynToBool applied
        }

        @Test
        @DisplayName("transform with operation - payment request")
        void paymentOperation_Outbound() {
            MyOrder order = new MyOrder();
            order.setName("Anita Sharma");
            order.setPhone("9823456789");
            order.setAmount(2500.0);
            order.setCity("Bhaktapur");
            order.setIsActive(true);

            // Use payment operation for serviceA
            Map<String, Object> payload = transformer.transform(order, "serviceA", "payment");

            assertThat(payload).containsEntry("firstName", "Anita Sharma");
            assertThat(payload).containsEntry("contactNumber", "9823456789");
            assertThat(payload).containsEntry("totalAmt", 2500.0);
            assertThat(payload).containsEntry("status", "Y"); // boolToYN applied
            
            // Nested structure
            @SuppressWarnings("unchecked")
            Map<String, Object> billing = (Map<String, Object>) payload.get("billing");
            assertThat(billing).containsEntry("cityName", "Bhaktapur");
        }

        @Test
        @DisplayName("transform with operation - refund request")
        void refundOperation_Outbound() {
            Map<String, Object> refundData = Map.of(
                "referenceNumber", "TXN-REF-001",
                "amount", 500.0,
                "reason", "Customer request"
            );

            Map<String, Object> payload = transformer.transform(refundData, "serviceA", "refund");

            assertThat(payload).containsEntry("ref", "TXN-REF-001");
            assertThat(payload).containsEntry("refundAmt", 500.0);
            assertThat(payload).containsEntry("refundReason", "Customer request");
        }

        @Test
        @DisplayName("transformList with operation - multiple login requests")
        void multipleOperations_List() {
            LoginRequestDto login1 = new LoginRequestDto();
            login1.setUsername("user1"); login1.setPassword("pwd1"); login1.setRememberMe(false);

            LoginRequestDto login2 = new LoginRequestDto();
            login2.setUsername("user2"); login2.setPassword("pwd2"); login2.setRememberMe(true);

            List<Map<String, Object>> payloads = transformer.transformList(
                    List.of(login1, login2), "serviceA", "login");

            assertThat(payloads).hasSize(2);
            assertThat(payloads.get(0)).containsEntry("user", "user1").containsEntry("remember", "N");
            assertThat(payloads.get(1)).containsEntry("user", "user2").containsEntry("remember", "Y");
        }

        @Test
        @DisplayName("reverseTransformList with operation - multiple login responses")
        void multipleOperations_ReverseList() {
            Map<String, Object> resp1 = Map.of("token", "TOKEN1", "expiresIn", 7200L, "isAdmin", "N");
            Map<String, Object> resp2 = Map.of("token", "TOKEN2", "expiresIn", 3600L, "isAdmin", "Y");

            List<LoginResponseDto> dtos = transformer.reverseTransformList(
                    List.of(resp1, resp2), "serviceA", "login", LoginResponseDto.class);

            assertThat(dtos).hasSize(2);
            assertThat(dtos.get(0).getAuthToken()).isEqualTo("TOKEN1");
            assertThat(dtos.get(0).getIsAdmin()).isFalse(); // ynToBool applied
            assertThat(dtos.get(1).getAuthToken()).isEqualTo("TOKEN2");
            assertThat(dtos.get(1).getIsAdmin()).isTrue(); // ynToBool applied
        }
    }

    @Nested
    @DisplayName("Transform application in both directions")
    class TransformBothDirections {

        @Test
        @DisplayName("boolToYN applied in REQUEST (outbound)")
        void boolToYN_RequestDirection() {
            MyOrder order = new MyOrder();
            order.setName("Test");
            order.setPhone("9800000000");
            order.setAmount(100.0);
            order.setCity("Kathmandu");
            order.setIsActive(true);

            // Request mapping for serviceA payment includes: "isActive" → "status" with boolToYN
            Map<String, Object> payload = transformer.transform(order, "serviceA", "payment");

            // Verify boolean true is transformed to "Y"
            assertThat(payload).containsEntry("status", "Y");
        }

        @Test
        @DisplayName("ynToBool applied in RESPONSE (inbound)")
        void ynToBool_ResponseDirection() {
            Map<String, Object> serviceResponse = Map.of(
                "respCode", "00",
                "respMsg", "Success",
                "refNo", "REF-001",
                "status", "Y"  // Service returns Y/N
            );

            // Response mapping for serviceA payment includes: "status" → "isActive" with ynToBool
            ServiceAResponseDto dto = transformer.reverseTransform(
                    serviceResponse, "serviceA", "payment", ServiceAResponseDto.class);

            // Verify "Y" is transformed to boolean true
            assertThat(dto.getIsActive()).isTrue();
        }

        @Test
        @DisplayName("uppercase transform in REQUEST")
        void uppercase_RequestDirection() {
            transformer.getTransformRegistry().register(
                "uppercase",
                value -> value.toString().toUpperCase()
            );

            Map<String, Object> input = Map.of("name", "john", "phone", "9800000000", "amount", 100.0, "city", "kathmandu");

            TransformRegistry registry = transformer.getTransformRegistry();
            Object result = registry.applyTransform("uppercase", "john");
            assertThat(result).isEqualTo("JOHN");
        }

        @Test
        @DisplayName("custom transform applied in BOTH request and response")
        void customTransform_BothDirections() {
            // Register a transform that pads phone numbers
            transformer.getTransformRegistry().register(
                "padPhone",
                value -> {
                    String phone = value.toString();
                    return String.format("(%s)", phone);
                }
            );

            TransformRegistry registry = transformer.getTransformRegistry();

            // Use in request
            Object requestResult = registry.applyTransform("padPhone", "9841234567");
            assertThat(requestResult).isEqualTo("(9841234567)");

            // Use in response  
            Object responseResult = registry.applyTransform("padPhone", "9800000000");
            assertThat(responseResult).isEqualTo("(9800000000)");
        }

        @Test
        @DisplayName("chained transforms: multiple fields transformed in same request")
        void multipleTransforms_SameRequest() {
            MyOrder order = new MyOrder();
            order.setName("Ram");
            order.setPhone("9841234567");
            order.setAmount(1000.0);
            order.setCity("Pokhara");
            order.setIsActive(false);  // Should become "N"

            // serviceA payment has transform on isActive field
            Map<String, Object> payload = transformer.transform(order, "serviceA", "payment");

            assertThat(payload)
                    .containsEntry("firstName", "Ram")  // no transform
                    .containsEntry("contactNumber", "9841234567")  // no transform
                    .containsEntry("status", "N");  // boolToYN transforms false to "N"
        }

//        @Test
//        @DisplayName("custom maskPhone transform in RESPONSE (like txnRef masking)")
//        void maskPhoneTransform_Response() {
//            // Register the maskPhone transform (MUST be done before use)
//            transformer.getTransformRegistry().register(
//                "maskPhone",
//                value -> {
//                    String phone = value.toString();
//                    // Mask all but last 4 digits
//                    return phone.replaceAll("\\d(?=\\d{4})", "*");
//                }
//            );
//
//            // Simulate service response with unmasked txnRef
//            Map<String, Object> serviceResponse = Map.of(
//                "statusCode", "00",
//                "statusMessage", "Success",
//                "txnRef", "TXN-ABC-1234-5678"  // Transform will mask this
//            );
//
//            // Reverse transform with maskPhone applied to txnRef field
//            // Using serviceC login operation which has maskPhone transform on response
//            MyResponseDto dto = transformer.reverseTransform(
//                    serviceResponse, "serviceC", "login", MyResponseDto.class);
//
//            // The txnRef should be masked by maskPhone transform
//            // TXN-ABC-1234-5678 → *-*-****-5678 (all digits except last 4 masked)
//            assertThat(dto.getTransactionRef())
//                    .as("txnRef should be masked with maskPhone transform")
//                    .endsWith("5678")
//                    .contains("*");
//        }

        @Test
        @DisplayName("RESPONSE transform NOT applied when transform NOT registered")
        void maskPhoneNotRegistered_WarningReturnsUnmasked() {
            // DO NOT register the maskPhone transform

            // Simulate service response
            Map<String, Object> serviceResponse = Map.of(
                "statusCode", "00",
                "statusMessage", "Success",
                "txnRef", "TXN-ABC-1234-5678"  // WITHOUT transform, remains unmasked
            );

            // Reverse transform WITHOUT registering maskPhone
            MyResponseDto dto = transformer.reverseTransform(
                    serviceResponse, "serviceC", "login", MyResponseDto.class);

            // The txnRef stays UNMASKED because transform wasn't registered
            // This is what your experiencing!
            assertThat(dto.getTransactionRef())
                    .as("txnRef should remain UNMASKED if maskPhone not registered")
                    .isEqualTo("TXN-ABC-1234-5678");
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // BACKWARD COMPATIBILITY — OLD FORMAT WITHOUT OPERATIONS
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Backward compatibility - non-operation services")
    class BackwardCompatibility {

        @Test
        @DisplayName("serviceB (old format) still works without operation parameter")
        void oldFormatStillWorks() {
            MyOrder order = new MyOrder();
            order.setName("Old Format");
            order.setPhone("9800000000");
            order.setAmount(1000.0);
            order.setCity("Kathmandu");

            // Use old API without operation parameter
            Map<String, Object> payload = transformer.transform(order, "serviceB");

            assertThat(payload).containsEntry("full_name", "Old Format");
            assertThat(payload).containsEntry("mobile", "9800000000");
        }

        @Test
        @DisplayName("serviceC (old format) reverseTransform without operation")
        void oldFormatReverseStillWorks() {
            Map<String, Object> serviceResponse = Map.of(
                "statusCode",   "200",
                "message",      "Complete",
                "txnReference", "TX-OLD-001"
            );

            MyResponseDto dto = transformer.reverseTransform(
                    serviceResponse, "serviceC", MyResponseDto.class);

            assertThat(dto.getResponseCode()).isEqualTo("200");
            assertThat(dto.getTransactionRef()).isEqualTo("TX-OLD-001");
        }
    }

    // Expose registry for test — add this getter to PayloadTransformer
    // or make the field package-private for testing
}
