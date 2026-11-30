package io.github.sairwhat.vaelith.core.identity;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable internal lifecycle notification. The event contains no Bukkit Player reference.
 * It is fired on the associated player's owning region thread.
 */
public final class PlayerIdentityLifecycleEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Type type;
    private final VaelithPlayerId playerId;
    private final UUID sessionId;
    private final IdentityProvider provider;
    private final AuthenticationMethod authenticationMethod;
    private final AssuranceSource assuranceSource;
    private final String username;
    private final Optional<String> previousUsername;

    public PlayerIdentityLifecycleEvent(
            Type type,
            VaelithPlayerId playerId,
            UUID sessionId,
            IdentityProvider provider,
            AuthenticationMethod authenticationMethod,
            AssuranceSource assuranceSource,
            String username,
            Optional<String> previousUsername
    ) {
        this.type = Objects.requireNonNull(type, "type");
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.authenticationMethod = Objects.requireNonNull(authenticationMethod, "authenticationMethod");
        this.assuranceSource = Objects.requireNonNull(assuranceSource, "assuranceSource");
        this.username = PlayerName.validate(username);
        this.previousUsername = Objects.requireNonNull(previousUsername, "previousUsername")
                .map(PlayerName::validate);
    }

    public Type type() {
        return type;
    }

    public VaelithPlayerId playerId() {
        return playerId;
    }

    public UUID sessionId() {
        return sessionId;
    }

    public IdentityProvider provider() {
        return provider;
    }

    public AuthenticationMethod authenticationMethod() {
        return authenticationMethod;
    }

    public AssuranceSource assuranceSource() {
        return assuranceSource;
    }

    public String username() {
        return username;
    }

    public Optional<String> previousUsername() {
        return previousUsername;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    public enum Type {
        PROFILE_CREATED,
        USERNAME_CHANGED,
        SESSION_STARTED,
        SESSION_ENDED
    }
}
