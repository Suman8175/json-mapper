package com.payloadtransformer.transform;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * Built-in transform functions registered automatically.
 *
 * These cover the most common value format differences
 * between internal models and external service APIs.
 *
 * Add your own via TransformRegistry.register(name, fn).
 */
public final class BuiltInTransforms {

    private BuiltInTransforms() {}

    public static final Map<String, TransformFunction> ALL = Map.of(

        // Boolean → "Y" / "N"
        "boolToYN", value -> {
            if (value instanceof Boolean b) return b ? "Y" : "N";
            if (value instanceof String s) return s.equalsIgnoreCase("true") ? "Y" : "N";
            return "N";
        },

        // "Y" / "N" → Boolean
        "ynToBool", value -> {
            if (value instanceof String s) return s.equalsIgnoreCase("Y");
            return false;
        },

        // LocalDateTime / Instant / LocalDate → Unix epoch milliseconds
        "dateToUnix", value -> {
            if (value instanceof LocalDateTime ldt) return ldt.toInstant(ZoneOffset.UTC).toEpochMilli();
            if (value instanceof Instant i) return i.toEpochMilli();
            if (value instanceof LocalDate ld) return ld.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
            return value;
        },

        // Any string → UPPERCASE
        "uppercase", value -> value != null ? value.toString().toUpperCase() : null,

        // Any string → lowercase
        "lowercase", value -> value != null ? value.toString().toLowerCase() : null,

        // Number or any type → String
        "toString", value -> value != null ? value.toString() : null,

        // ISO date string → "dd/MM/yyyy"
        "isoToDDMMYYYY", value -> {
            if (value == null) return null;
            LocalDate date = LocalDate.parse(value.toString(), DateTimeFormatter.ISO_DATE);
            return date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        }
    );
}
