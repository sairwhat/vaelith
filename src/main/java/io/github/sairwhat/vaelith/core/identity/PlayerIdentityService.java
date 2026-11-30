package io.github.sairwhat.vaelith.core.identity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

public interface PlayerIdentityService extends AutoCloseable {
    CompletionStage<PlayerSession> openSession(
            UUID platformPlayerId,
            IdentityEvidence evidence,
            String username
    );

    Optional<PlayerSession> disconnect(UUID platformPlayerId);

    Optional<PlayerSession> disconnect(PlayerSession session);

    boolean isCurrent(PlayerSession session);

    Optional<PlayerSession> onlineSession(UUID platformPlayerId);

    Optional<PlayerSession> onlineSession(VaelithPlayerId playerId);

    CompletionStage<Optional<PlayerProfile>> findById(VaelithPlayerId playerId);

    CompletionStage<Optional<PlayerProfile>> findByIdentity(IdentityProvider provider, UUID externalId);

    default CompletionStage<Optional<PlayerProfile>> findOfflineProfile(UUID offlineProfileId) {
        return findByIdentity(IdentityProvider.OFFLINE, offlineProfileId);
    }

    CompletionStage<List<UsernameHistoryEntry>> usernameHistory(VaelithPlayerId playerId, int limit);

    CompletionStage<List<PlayerIdentityMapping>> identityMappings(VaelithPlayerId playerId);

    CompletionStage<Optional<String>> preference(VaelithPlayerId playerId, String key);

    CompletionStage<Void> setPreference(VaelithPlayerId playerId, String key, String value);

    CompletionStage<Void> removePreference(VaelithPlayerId playerId, String key);

    @Override
    void close();
}
