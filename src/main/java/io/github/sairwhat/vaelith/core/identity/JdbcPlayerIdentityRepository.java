package io.github.sairwhat.vaelith.core.identity;

import io.github.sairwhat.vaelith.core.storage.StorageTransaction;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

final class JdbcPlayerIdentityRepository {
    Resolution resolve(
            StorageTransaction transaction,
            IdentityEvidence evidence,
            String username,
            long observedAtMicros
    ) throws SQLException {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(evidence, "evidence");
        String checkedUsername = PlayerName.validate(username);
        Connection connection = transaction.connection();
        Optional<IdentityRow> current = findIdentityRow(connection, transaction, evidence);
        if (current.isPresent()) {
            return updateExisting(
                    connection,
                    transaction,
                    current.get(),
                    evidence,
                    checkedUsername,
                    observedAtMicros
            );
        }

        VaelithPlayerId candidateId = VaelithPlayerId.random();
        insertProfile(connection, transaction, candidateId, checkedUsername, observedAtMicros);
        insertUsernameObservation(
                connection,
                transaction,
                candidateId,
                UUID.randomUUID(),
                checkedUsername,
                observedAtMicros
        );
        if (insertIdentity(connection, transaction, candidateId, evidence, observedAtMicros)) {
            return new Resolution(
                    profile(candidateId, checkedUsername, observedAtMicros, observedAtMicros),
                    true,
                    Optional.empty()
            );
        }

        deleteProfile(connection, transaction, candidateId);
        IdentityRow winner = findIdentityRow(connection, transaction, evidence)
                .orElseThrow(() -> new PlayerIdentityException(
                        "Concurrent player identity creation did not produce a resolvable mapping"
                ));
        return updateExisting(
                connection,
                transaction,
                winner,
                evidence,
                checkedUsername,
                observedAtMicros
        );
    }

    Optional<PlayerProfile> findById(StorageTransaction transaction, VaelithPlayerId playerId)
            throws SQLException {
        Objects.requireNonNull(playerId, "playerId");
        return findProfile(transaction.connection(), transaction, playerId);
    }

    Optional<PlayerProfile> findByIdentity(
            StorageTransaction transaction,
            IdentityProvider provider,
            UUID externalId
    ) throws SQLException {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(externalId, "externalId");
        Optional<IdentityRow> identity = findIdentityRow(
                transaction.connection(),
                transaction,
                provider,
                externalId
        );
        if (identity.isEmpty()) {
            return Optional.empty();
        }
        return findProfile(transaction.connection(), transaction, identity.get().playerId());
    }

    List<PlayerIdentityMapping> identityMappings(StorageTransaction transaction, VaelithPlayerId playerId)
            throws SQLException {
        Objects.requireNonNull(playerId, "playerId");
        String sql = """
                SELECT identity_provider, authentication_method, assurance_source, external_id, verified,
                        first_seen_at, last_seen_at
                FROM vaelith_player_identity_evidence
                WHERE %s AND player_id = ?
                ORDER BY identity_provider, external_id
                """.formatted(transaction.scopePredicate().sql());
        List<PlayerIdentityMapping> mappings = new ArrayList<>();
        try (PreparedStatement statement = transaction.connection().prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter, playerId.value().toString());
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    mappings.add(readIdentityMapping(results));
                }
            }
        }
        String legacyProxySql = """
                SELECT external_id, verified, first_seen_at, last_seen_at
                FROM vaelith_player_identities
                WHERE %s AND player_id = ? AND identity_provider = 'TRUSTED_PROXY'
                ORDER BY external_id
                """.formatted(transaction.scopePredicate().sql());
        try (PreparedStatement statement = transaction.connection().prepareStatement(legacyProxySql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter, playerId.value().toString());
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    mappings.add(new PlayerIdentityMapping(
                            IdentityProvider.TRUSTED_PROXY,
                            AuthenticationMethod.NONE,
                            AssuranceSource.LEGACY_TRUSTED_PROXY,
                            UUID.fromString(results.getString("external_id")),
                            false,
                            fromEpochMicros(results.getLong("first_seen_at")),
                            fromEpochMicros(results.getLong("last_seen_at"))
                    ));
                }
            }
        }
        mappings.sort(Comparator.comparing((PlayerIdentityMapping mapping) -> mapping.provider().name())
                .thenComparing(mapping -> mapping.externalId().toString()));
        return List.copyOf(mappings);
    }

    List<UsernameHistoryEntry> usernameHistory(
            StorageTransaction transaction,
            VaelithPlayerId playerId,
            int limit
    ) throws SQLException {
        Objects.requireNonNull(playerId, "playerId");
        String sql = """
                SELECT observation_id, username, observed_at
                FROM vaelith_player_username_history
                WHERE %s AND player_id = ?
                ORDER BY observed_at DESC, observation_id DESC
                LIMIT ?
                """.formatted(transaction.scopePredicate().sql());
        List<UsernameHistoryEntry> history = new ArrayList<>();
        try (PreparedStatement statement = transaction.connection().prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter++, playerId.value().toString());
            statement.setInt(parameter, limit);
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    history.add(new UsernameHistoryEntry(
                            UUID.fromString(results.getString("observation_id")),
                            results.getString("username"),
                            fromEpochMicros(results.getLong("observed_at"))
                    ));
                }
            }
        }
        return List.copyOf(history);
    }

    Optional<String> preference(StorageTransaction transaction, VaelithPlayerId playerId, String key)
            throws SQLException {
        Objects.requireNonNull(playerId, "playerId");
        String sql = """
                SELECT preference_value
                FROM vaelith_player_preferences
                WHERE %s AND player_id = ? AND preference_key = ?
                """.formatted(transaction.scopePredicate().sql());
        try (PreparedStatement statement = transaction.connection().prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter++, playerId.value().toString());
            statement.setString(parameter, key);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(results.getString(1)) : Optional.empty();
            }
        }
    }

    void setPreference(
            StorageTransaction transaction,
            VaelithPlayerId playerId,
            String key,
            String value,
            long updatedAtMicros
    ) throws SQLException {
        Objects.requireNonNull(playerId, "playerId");
        if (findProfile(transaction.connection(), transaction, playerId).isEmpty()) {
            throw new PlayerIdentityException("Cannot set a preference for an unknown Vaelith player ID");
        }
        String sql = """
                INSERT INTO vaelith_player_preferences
                    (scope_type, tenant_id, network_id, scope_id, player_id,
                     preference_key, preference_value, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (scope_type, tenant_id, network_id, scope_id, player_id, preference_key)
                DO UPDATE SET preference_value = excluded.preference_value, updated_at = excluded.updated_at
                WHERE excluded.updated_at > vaelith_player_preferences.updated_at
                """;
        try (PreparedStatement statement = transaction.connection().prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter++, playerId.value().toString());
            statement.setString(parameter++, key);
            statement.setString(parameter++, value);
            statement.setLong(parameter, updatedAtMicros);
            statement.executeUpdate();
        }
    }

    void removePreference(StorageTransaction transaction, VaelithPlayerId playerId, String key)
            throws SQLException {
        Objects.requireNonNull(playerId, "playerId");
        String sql = """
                DELETE FROM vaelith_player_preferences
                WHERE %s AND player_id = ? AND preference_key = ?
                """.formatted(transaction.scopePredicate().sql());
        try (PreparedStatement statement = transaction.connection().prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter++, playerId.value().toString());
            statement.setString(parameter, key);
            statement.executeUpdate();
        }
    }

    private Resolution updateExisting(
            Connection connection,
            StorageTransaction transaction,
            IdentityRow identity,
            IdentityEvidence evidence,
            String username,
            long observedAtMicros
    ) throws SQLException {
        if (identity.authenticationMethod() != evidence.authenticationMethod()
                || identity.verified() != evidence.verified()) {
            throw new PlayerIdentityException(
                    "Identity authentication method changed; explicit review is required"
            );
        }
        PlayerProfile previous = findProfile(connection, transaction, identity.playerId())
                .orElseThrow(() -> new PlayerIdentityException("Identity mapping references a missing profile"));
        Optional<String> previousUsername = Optional.empty();
        if (observedAtMicros > toEpochMicros(previous.lastSeenAt())) {
            String update = """
                    UPDATE vaelith_player_profiles
                    SET current_username = ?, last_seen_at = ?
                    WHERE %s AND player_id = ? AND last_seen_at < ?
                    """.formatted(transaction.scopePredicate().sql());
            int updated;
            try (PreparedStatement statement = connection.prepareStatement(update)) {
                statement.setString(1, username);
                statement.setLong(2, observedAtMicros);
                int parameter = transaction.scopePredicate().bind(statement, 3);
                statement.setString(parameter++, identity.playerId().value().toString());
                statement.setLong(parameter, observedAtMicros);
                updated = statement.executeUpdate();
            }
            if (updated == 1 && !previous.currentUsername().equals(username)) {
                insertUsernameObservation(
                        connection,
                        transaction,
                        identity.playerId(),
                        UUID.randomUUID(),
                        username,
                        observedAtMicros
                );
                previousUsername = Optional.of(previous.currentUsername());
            }
        }
        updateIdentityEvidence(connection, transaction, evidence, observedAtMicros);
        PlayerProfile latest = findProfile(connection, transaction, identity.playerId())
                .orElseThrow(() -> new PlayerIdentityException("Player profile disappeared during resolution"));
        return new Resolution(latest, false, previousUsername);
    }

    private Optional<IdentityRow> findIdentityRow(
            Connection connection,
            StorageTransaction transaction,
            IdentityEvidence evidence
    ) throws SQLException {
        return findIdentityRow(connection, transaction, evidence.provider(), evidence.externalId());
    }

    private Optional<IdentityRow> findIdentityRow(
            Connection connection,
            StorageTransaction transaction,
            IdentityProvider provider,
            UUID externalId
    ) throws SQLException {
        if (provider == IdentityProvider.TRUSTED_PROXY) {
            return findLegacyProxyIdentityRow(connection, transaction, externalId);
        }
        String sql = """
                SELECT player_id, authentication_method, assurance_source, verified
                FROM vaelith_player_identity_evidence
                WHERE %s AND identity_provider = ? AND external_id = ?
                """.formatted(transaction.scopePredicate().sql());
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter++, provider.name());
            statement.setString(parameter, externalId.toString());
            try (ResultSet results = statement.executeQuery()) {
                if (!results.next()) {
                    return Optional.empty();
                }
                return Optional.of(new IdentityRow(
                        new VaelithPlayerId(UUID.fromString(results.getString("player_id"))),
                        AuthenticationMethod.valueOf(results.getString("authentication_method")),
                        AssuranceSource.valueOf(results.getString("assurance_source")),
                        results.getInt("verified") == 1
                ));
            }
        }
    }

    private Optional<IdentityRow> findLegacyProxyIdentityRow(
            Connection connection,
            StorageTransaction transaction,
            UUID externalId
    ) throws SQLException {
        String sql = """
                SELECT player_id, verified
                FROM vaelith_player_identities
                WHERE %s AND identity_provider = 'TRUSTED_PROXY' AND external_id = ?
                """.formatted(transaction.scopePredicate().sql());
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter, externalId.toString());
            try (ResultSet results = statement.executeQuery()) {
                if (!results.next()) {
                    return Optional.empty();
                }
                return Optional.of(new IdentityRow(
                        new VaelithPlayerId(UUID.fromString(results.getString("player_id"))),
                        AuthenticationMethod.NONE,
                        AssuranceSource.LEGACY_TRUSTED_PROXY,
                        false
                ));
            }
        }
    }

    private Optional<PlayerProfile> findProfile(
            Connection connection,
            StorageTransaction transaction,
            VaelithPlayerId playerId
    ) throws SQLException {
        String sql = """
                SELECT current_username, first_seen_at, last_seen_at
                FROM vaelith_player_profiles
                WHERE %s AND player_id = ?
                """.formatted(transaction.scopePredicate().sql());
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter, playerId.value().toString());
            try (ResultSet results = statement.executeQuery()) {
                if (!results.next()) {
                    return Optional.empty();
                }
                return Optional.of(profile(
                        playerId,
                        results.getString("current_username"),
                        results.getLong("first_seen_at"),
                        results.getLong("last_seen_at")
                ));
            }
        }
    }

    private void insertProfile(
            Connection connection,
            StorageTransaction transaction,
            VaelithPlayerId playerId,
            String username,
            long observedAtMicros
    ) throws SQLException {
        String sql = """
                INSERT INTO vaelith_player_profiles
                    (scope_type, tenant_id, network_id, scope_id, player_id,
                     current_username, first_seen_at, last_seen_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter++, playerId.value().toString());
            statement.setString(parameter++, username);
            statement.setLong(parameter++, observedAtMicros);
            statement.setLong(parameter, observedAtMicros);
            statement.executeUpdate();
        }
    }

    private boolean insertIdentity(
            Connection connection,
            StorageTransaction transaction,
            VaelithPlayerId playerId,
            IdentityEvidence evidence,
            long observedAtMicros
    ) throws SQLException {
        String sql = """
                INSERT INTO vaelith_player_identity_evidence
                    (scope_type, tenant_id, network_id, scope_id, identity_provider,
                     external_id, authentication_method, assurance_source, verified, player_id,
                     first_seen_at, last_seen_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (scope_type, tenant_id, network_id, scope_id, identity_provider, external_id)
                DO NOTHING
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter++, evidence.provider().name());
            statement.setString(parameter++, evidence.externalId().toString());
            statement.setString(parameter++, evidence.authenticationMethod().name());
            statement.setString(parameter++, evidence.assuranceSource().name());
            statement.setInt(parameter++, evidence.verified() ? 1 : 0);
            statement.setString(parameter++, playerId.value().toString());
            statement.setLong(parameter++, observedAtMicros);
            statement.setLong(parameter, observedAtMicros);
            return statement.executeUpdate() == 1;
        }
    }

    private void insertUsernameObservation(
            Connection connection,
            StorageTransaction transaction,
            VaelithPlayerId playerId,
            UUID observationId,
            String username,
            long observedAtMicros
    ) throws SQLException {
        String sql = """
                INSERT INTO vaelith_player_username_history
                    (scope_type, tenant_id, network_id, scope_id, observation_id,
                     player_id, username, observed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter++, observationId.toString());
            statement.setString(parameter++, playerId.value().toString());
            statement.setString(parameter++, username);
            statement.setLong(parameter, observedAtMicros);
            statement.executeUpdate();
        }
    }

    private void updateIdentityEvidence(
            Connection connection,
            StorageTransaction transaction,
            IdentityEvidence evidence,
            long observedAtMicros
    ) throws SQLException {
        String sql = """
                UPDATE vaelith_player_identity_evidence
                SET authentication_method = ?, assurance_source = ?, last_seen_at = ?
                WHERE %s AND identity_provider = ? AND external_id = ? AND last_seen_at < ?
                """.formatted(transaction.scopePredicate().sql());
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, evidence.authenticationMethod().name());
            statement.setString(2, evidence.assuranceSource().name());
            statement.setLong(3, observedAtMicros);
            int parameter = transaction.scopePredicate().bind(statement, 4);
            statement.setString(parameter++, evidence.provider().name());
            statement.setString(parameter++, evidence.externalId().toString());
            statement.setLong(parameter, observedAtMicros);
            statement.executeUpdate();
        }
    }

    private void deleteProfile(
            Connection connection,
            StorageTransaction transaction,
            VaelithPlayerId playerId
    ) throws SQLException {
        String sql = "DELETE FROM vaelith_player_profiles WHERE %s AND player_id = ?"
                .formatted(transaction.scopePredicate().sql());
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int parameter = transaction.scopePredicate().bind(statement, 1);
            statement.setString(parameter, playerId.value().toString());
            statement.executeUpdate();
        }
    }

    private PlayerIdentityMapping readIdentityMapping(ResultSet results) throws SQLException {
        return new PlayerIdentityMapping(
                IdentityProvider.valueOf(results.getString("identity_provider")),
                AuthenticationMethod.valueOf(results.getString("authentication_method")),
                AssuranceSource.valueOf(results.getString("assurance_source")),
                UUID.fromString(results.getString("external_id")),
                results.getInt("verified") == 1,
                fromEpochMicros(results.getLong("first_seen_at")),
                fromEpochMicros(results.getLong("last_seen_at"))
        );
    }

    private static PlayerProfile profile(
            VaelithPlayerId playerId,
            String username,
            long firstSeenAtMicros,
            long lastSeenAtMicros
    ) {
        return new PlayerProfile(
                playerId,
                username,
                fromEpochMicros(firstSeenAtMicros),
                fromEpochMicros(lastSeenAtMicros)
        );
    }

    static long toEpochMicros(Instant instant) {
        return Math.addExact(
                Math.multiplyExact(instant.getEpochSecond(), 1_000_000L),
                instant.getNano() / 1_000
        );
    }

    static Instant fromEpochMicros(long micros) {
        long seconds = Math.floorDiv(micros, 1_000_000L);
        long microAdjustment = Math.floorMod(micros, 1_000_000L);
        return Instant.ofEpochSecond(seconds, microAdjustment * 1_000L);
    }

    record Resolution(PlayerProfile profile, boolean created, Optional<String> previousUsername) {
        Resolution {
            Objects.requireNonNull(profile, "profile");
            previousUsername = Objects.requireNonNull(previousUsername, "previousUsername")
                    .map(PlayerName::validate);
        }
    }

    private record IdentityRow(
            VaelithPlayerId playerId,
            AuthenticationMethod authenticationMethod,
            AssuranceSource assuranceSource,
            boolean verified
    ) {
    }
}
