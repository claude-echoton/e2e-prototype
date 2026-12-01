package com.echoton.basis.status;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class BasisStatus {

    public static final String PLACEHOLDER = "platzhalter";

    public StatusResponse current() {
        return new StatusResponse(PLACEHOLDER);
    }

    public record StatusResponse(String status) {
    }
}
