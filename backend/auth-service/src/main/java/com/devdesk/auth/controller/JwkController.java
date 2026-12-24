package com.devdesk.auth.controller;

import com.nimbusds.jose.jwk.JWKSet;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Publishes the RSA public key set (JWKS) so API Gateway and microservices can validate
 * RS256 JWTs independently without access to the private signing key.
 */
@RestController
@RequiredArgsConstructor
public class JwkController {

    private final JWKSet publicJwkSet;

    @GetMapping(
            value = {"/api/auth/.well-known/jwks.json", "/.well-known/jwks.json"},
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public Map<String, Object> jwks() {
        return publicJwkSet.toJSONObject();
    }
}
