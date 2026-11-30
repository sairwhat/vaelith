package io.github.sairwhat.vaelith.core.identity;

public enum IdentityProvider {
    MOJANG,
    OFFLINE,
    /**
     * Retained only to read pre-Phase 4B.1 mappings. New authenticated Minecraft identities
     * use {@link #MOJANG}; existing rows are never silently promoted.
     */
    @Deprecated
    TRUSTED_PROXY
}
