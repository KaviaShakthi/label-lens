package com.labellens.label_lens_backend.ai.llm;

import java.util.Base64;

/** An image attached to a request. Only ever sent to providers with a configured vision model. */
public record LlmImage(String mimeType, byte[] data) {

    public String toDataUrl() {
        return "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(data);
    }
}
