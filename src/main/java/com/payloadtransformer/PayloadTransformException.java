package com.payloadtransformer;

/**
 * Thrown when a payload transformation or serialization fails.
 */
public class PayloadTransformException extends RuntimeException {

    public PayloadTransformException(String message) {
        super(message);
    }

    public PayloadTransformException(String message, Throwable cause) {
        super(message, cause);
    }
}
