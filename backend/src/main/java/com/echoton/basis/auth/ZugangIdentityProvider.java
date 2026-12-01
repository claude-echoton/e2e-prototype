package com.echoton.basis.auth;

import com.echoton.basis.konfiguration.Konfiguration;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.IdentityProvider;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.UsernamePasswordAuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@ApplicationScoped
public class ZugangIdentityProvider implements IdentityProvider<UsernamePasswordAuthenticationRequest> {

    @Inject
    Konfiguration konfiguration;

    @Override
    public Class<UsernamePasswordAuthenticationRequest> getRequestType() {
        return UsernamePasswordAuthenticationRequest.class;
    }

    @Override
    public Uni<SecurityIdentity> authenticate(UsernamePasswordAuthenticationRequest request,
            AuthenticationRequestContext context) {
        boolean userOk = gleich(konfiguration.basicAuth().benutzer(), request.getUsername());
        boolean passwortOk = gleich(konfiguration.basicAuth().passwort(), new String(request.getPassword().getPassword()));
        if (!(userOk & passwortOk)) {
            return Uni.createFrom().failure(new AuthenticationFailedException());
        }
        return Uni.createFrom().item(QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(request.getUsername()))
                .build());
    }

    private static boolean gleich(String erwartet, String gegeben) {
        return MessageDigest.isEqual(erwartet.getBytes(StandardCharsets.UTF_8),
                gegeben.getBytes(StandardCharsets.UTF_8));
    }
}
