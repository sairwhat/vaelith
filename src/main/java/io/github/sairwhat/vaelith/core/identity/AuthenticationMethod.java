package io.github.sairwhat.vaelith.core.identity;

/**
 * How a connection proved control of an identity. This is deliberately distinct from the
 * identity provider and from the source that attested to the authentication result.
 */
public enum AuthenticationMethod {
    NONE,
    MOJANG_SESSION
}
