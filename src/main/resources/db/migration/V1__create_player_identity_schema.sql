CREATE TABLE vaelith_player_profiles (
    scope_type VARCHAR(16) NOT NULL,
    tenant_id VARCHAR(128) NOT NULL,
    network_id VARCHAR(128) NOT NULL,
    scope_id VARCHAR(128) NOT NULL,
    player_id VARCHAR(36) NOT NULL,
    current_username VARCHAR(16) NOT NULL,
    first_seen_at BIGINT NOT NULL,
    last_seen_at BIGINT NOT NULL,
    CONSTRAINT pk_vaelith_player_profiles
        PRIMARY KEY (scope_type, tenant_id, network_id, scope_id, player_id),
    CONSTRAINT ck_vaelith_player_profile_scope
        CHECK (scope_type = 'GLOBAL' AND scope_id = 'global'),
    CONSTRAINT ck_vaelith_player_profile_times
        CHECK (first_seen_at > 0 AND last_seen_at >= first_seen_at),
    CONSTRAINT ck_vaelith_player_profile_name_length
        CHECK (length(current_username) BETWEEN 1 AND 16)
);

CREATE TABLE vaelith_player_identities (
    scope_type VARCHAR(16) NOT NULL,
    tenant_id VARCHAR(128) NOT NULL,
    network_id VARCHAR(128) NOT NULL,
    scope_id VARCHAR(128) NOT NULL,
    identity_provider VARCHAR(32) NOT NULL,
    external_id VARCHAR(36) NOT NULL,
    verification_provenance VARCHAR(64) NOT NULL,
    verified SMALLINT NOT NULL,
    player_id VARCHAR(36) NOT NULL,
    first_seen_at BIGINT NOT NULL,
    last_seen_at BIGINT NOT NULL,
    CONSTRAINT pk_vaelith_player_identities
        PRIMARY KEY (scope_type, tenant_id, network_id, scope_id, identity_provider, external_id),
    CONSTRAINT fk_vaelith_player_identity_profile
        FOREIGN KEY (scope_type, tenant_id, network_id, scope_id, player_id)
        REFERENCES vaelith_player_profiles (scope_type, tenant_id, network_id, scope_id, player_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_vaelith_player_identity_scope
        CHECK (scope_type = 'GLOBAL' AND scope_id = 'global'),
    CONSTRAINT ck_vaelith_player_identity_provider
        CHECK (
            (identity_provider = 'MOJANG'
                AND verification_provenance = 'PAPER_ONLINE_MODE_AUTHENTICATED' AND verified = 1)
            OR (identity_provider = 'OFFLINE'
                AND verification_provenance = 'OFFLINE_PROFILE_UNVERIFIED' AND verified = 0)
            OR (identity_provider = 'TRUSTED_PROXY'
                AND verification_provenance = 'TRUSTED_PROXY_VERIFIED' AND verified = 1)
        ),
    CONSTRAINT ck_vaelith_player_identity_times
        CHECK (first_seen_at > 0 AND last_seen_at >= first_seen_at)
);

CREATE INDEX idx_vaelith_player_identities_by_player
    ON vaelith_player_identities (scope_type, tenant_id, network_id, scope_id, player_id);

CREATE TABLE vaelith_player_username_history (
    scope_type VARCHAR(16) NOT NULL,
    tenant_id VARCHAR(128) NOT NULL,
    network_id VARCHAR(128) NOT NULL,
    scope_id VARCHAR(128) NOT NULL,
    observation_id VARCHAR(36) NOT NULL,
    player_id VARCHAR(36) NOT NULL,
    username VARCHAR(16) NOT NULL,
    observed_at BIGINT NOT NULL,
    CONSTRAINT pk_vaelith_player_username_history
        PRIMARY KEY (scope_type, tenant_id, network_id, scope_id, observation_id),
    CONSTRAINT fk_vaelith_player_username_profile
        FOREIGN KEY (scope_type, tenant_id, network_id, scope_id, player_id)
        REFERENCES vaelith_player_profiles (scope_type, tenant_id, network_id, scope_id, player_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_vaelith_player_username_scope
        CHECK (scope_type = 'GLOBAL' AND scope_id = 'global'),
    CONSTRAINT ck_vaelith_player_username_length
        CHECK (length(username) BETWEEN 1 AND 16),
    CONSTRAINT ck_vaelith_player_username_time
        CHECK (observed_at > 0)
);

CREATE INDEX idx_vaelith_player_username_history
    ON vaelith_player_username_history
        (scope_type, tenant_id, network_id, scope_id, player_id, observed_at);

CREATE TABLE vaelith_player_preferences (
    scope_type VARCHAR(16) NOT NULL,
    tenant_id VARCHAR(128) NOT NULL,
    network_id VARCHAR(128) NOT NULL,
    scope_id VARCHAR(128) NOT NULL,
    player_id VARCHAR(36) NOT NULL,
    preference_key VARCHAR(64) NOT NULL,
    preference_value VARCHAR(1024) NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT pk_vaelith_player_preferences
        PRIMARY KEY (scope_type, tenant_id, network_id, scope_id, player_id, preference_key),
    CONSTRAINT fk_vaelith_player_preference_profile
        FOREIGN KEY (scope_type, tenant_id, network_id, scope_id, player_id)
        REFERENCES vaelith_player_profiles (scope_type, tenant_id, network_id, scope_id, player_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_vaelith_player_preference_scope
        CHECK (scope_type = 'GLOBAL' AND scope_id = 'global'),
    CONSTRAINT ck_vaelith_player_preference_key_length
        CHECK (length(preference_key) BETWEEN 1 AND 64),
    CONSTRAINT ck_vaelith_player_preference_value_length
        CHECK (length(preference_value) <= 1024),
    CONSTRAINT ck_vaelith_player_preference_time
        CHECK (updated_at > 0)
);
