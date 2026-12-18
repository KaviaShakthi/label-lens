package com.labellens.label_lens_backend.ai;

/** The AI returned content that could not be turned into a valid analysis. */
public class MalformedAiResponseException extends RuntimeException {

    public MalformedAiResponseException(String message) {
        super(message);
    }
}
