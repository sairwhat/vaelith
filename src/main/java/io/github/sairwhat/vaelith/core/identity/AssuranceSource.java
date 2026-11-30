package io.github.sairwhat.vaelith.core.identity;

/** The trusted platform boundary that supplied an authentication or identity observation. */
public enum AssuranceSource {
    NATIVE_SERVER,
    TRUSTED_VELOCITY,
    UNVERIFIED_OFFLINE,
    LEGACY_TRUSTED_PROXY
}
