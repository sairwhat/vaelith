CREATE TABLE vaelith_player_identity_evidence (
    scope_type VARCHAR(16) NOT NULL,
    tenant_id VARCHAR(128) NOT NULL,
    network_id VARCHAR(128) NOT NULL,
    scope_id VARCHAR(128) NOT NULL,
    identity_provider VARCHAR(32) NOT NULL,
    external_id VARCHAR(36) NOT NULL,
    authentication_method VARCHAR(32) NOT NULL,
    assurance_source VARCHAR(32) NOT NULL,
    verified SMALLINT NOT NULL,
    player_id VARCHAR(36) NOT NULL,
    first_seen_at BIGINT NOT NULL,
    last_seen_at BIGINT NOT NULL,
    CONSTRAINT pk_vaelith_player_identity_evidence
        PRIMARY KEY (scope_type, tenant_id, network_id, scope_id, identity_provider, external_id),
    CONSTRAINT fk_vaelith_player_identity_evidence_profile
        FOREIGN KEY (scope_type, tenant_id, network_id, scope_id, player_id)
        REFERENCES vaelith_player_profiles (scope_type, tenant_id, network_id, scope_id, player_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_vaelith_player_identity_evidence_scope
        CHECK (scope_type = 'GLOBAL' AND scope_id = 'global'),
    CONSTRAINT ck_vaelith_player_identity_evidence_provider
        CHECK (
            (identity_provider = 'MOJANG'
                AND authentication_method = 'MOJANG_SESSION'
                AND assurance_source IN ('NATIVE_SERVER', 'TRUSTED_VELOCITY')
                AND verified = 1)
            OR (identity_provider = 'OFFLINE'
                AND authentication_method = 'NONE'
                AND assurance_source = 'UNVERIFIED_OFFLINE'
                AND verified = 0)
        ),
    CONSTRAINT ck_vaelith_player_identity_evidence_times
        CHECK (first_seen_at > 0 AND last_seen_at >= first_seen_at)
);

INSERT INTO vaelith_player_identity_evidence (
    scope_type, tenant_id, network_id, scope_id, identity_provider, external_id,
    authentication_method, assurance_source, verified, player_id, first_seen_at, last_seen_at
)
SELECT
    scope_type, tenant_id, network_id, scope_id, identity_provider, external_id,
    CASE identity_provider
        WHEN 'MOJANG' THEN 'MOJANG_SESSION'
        WHEN 'OFFLINE' THEN 'NONE'
    END,
    CASE identity_provider
        WHEN 'MOJANG' THEN 'NATIVE_SERVER'
        WHEN 'OFFLINE' THEN 'UNVERIFIED_OFFLINE'
    END,
    verified, player_id, first_seen_at, last_seen_at
FROM vaelith_player_identities
WHERE identity_provider IN ('MOJANG', 'OFFLINE');

CREATE INDEX idx_vaelith_player_identity_evidence_by_player
    ON vaelith_player_identity_evidence (scope_type, tenant_id, network_id, scope_id, player_id);
