CREATE TABLE phase2_scope_probe (
    scope_type VARCHAR(16) NOT NULL,
    tenant_id VARCHAR(128) NOT NULL,
    network_id VARCHAR(128) NOT NULL,
    scope_id VARCHAR(128) NOT NULL,
    resource_key VARCHAR(128) NOT NULL,
    payload TEXT NOT NULL,
    PRIMARY KEY (scope_type, tenant_id, network_id, scope_id, resource_key)
);
