package io.github.sairwhat.vaelith.core.identity;

import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class AuthStateMachine {
    private static final Map<AuthState, Set<AuthState>> TRANSITIONS = Map.of(
            AuthState.CONNECTED_UNTRUSTED, EnumSet.of(AuthState.EVIDENCE_VERIFIED, AuthState.DENIED),
            AuthState.EVIDENCE_VERIFIED, EnumSet.of(AuthState.IDENTITY_RESOLVING, AuthState.DENIED),
            AuthState.IDENTITY_RESOLVING, EnumSet.of(AuthState.AUTHENTICATED, AuthState.DENIED),
            AuthState.AUTHENTICATED, EnumSet.of(AuthState.ACTIVE, AuthState.DENIED),
            AuthState.ACTIVE, EnumSet.of(AuthState.ENDED, AuthState.REVOKED, AuthState.EXPIRED),
            AuthState.DENIED, EnumSet.noneOf(AuthState.class),
            AuthState.ENDED, EnumSet.noneOf(AuthState.class),
            AuthState.REVOKED, EnumSet.noneOf(AuthState.class),
            AuthState.EXPIRED, EnumSet.noneOf(AuthState.class)
    );

    private AuthState state = AuthState.CONNECTED_UNTRUSTED;

    synchronized AuthState state() {
        return state;
    }

    synchronized void transition(AuthState next) {
        Objects.requireNonNull(next, "next");
        if (!TRANSITIONS.get(state).contains(next)) {
            throw new IllegalStateException("Illegal authentication state transition: " + state + " -> " + next);
        }
        state = next;
    }
}
