package io.github.sairwhat.vaelith.phase4b2;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssertionProtocolTest {
    private static final long NOW = 1_000_000;
    private static final byte[] KEY = key(11);
    private static final String ISSUER = "proxy-test";
    private static final Scope SCOPE = new Scope("tenant-a", "network-a", "LOCAL", "leaf-a");

    @Test
    void challengeRoundTripsAndRejectsMalformedOrOversizedInput() throws Exception {
        Challenge challenge = challenge();
        byte[] encoded = AssertionProtocol.encodeChallenge(challenge);
        assertTrue(challenge.hasSameBinding(AssertionProtocol.decodeChallenge(encoded)));

        assertThrows(
                AssertionProtocol.ProtocolException.class,
                () -> AssertionProtocol.decodeChallenge(Arrays.copyOf(encoded, encoded.length - 1))
        );
        assertThrows(
                AssertionProtocol.ProtocolException.class,
                () -> AssertionProtocol.decodeChallenge(new byte[AssertionProtocol.MAX_MESSAGE_BYTES + 1])
        );
        byte[] trailing = Arrays.copyOf(encoded, encoded.length + 1);
        assertThrows(
                AssertionProtocol.ProtocolException.class,
                () -> AssertionProtocol.decodeChallenge(trailing)
        );
    }

    @Test
    void challengeRequestHasStrictVersionedEncoding() {
        byte[] request = AssertionProtocol.encodeChallengeRequest();
        assertTrue(AssertionProtocol.isChallengeRequest(request));
        assertFalse(AssertionProtocol.isChallengeRequest(null));
        assertFalse(AssertionProtocol.isChallengeRequest(Arrays.copyOf(request, request.length - 1)));
        assertFalse(AssertionProtocol.isChallengeRequest(Arrays.copyOf(request, request.length + 1)));

        byte[] wrongVersion = request.clone();
        wrongVersion[4] = 2;
        assertFalse(AssertionProtocol.isChallengeRequest(wrongVersion));
        byte[] wrongType = request.clone();
        wrongType[5] = 1;
        assertFalse(AssertionProtocol.isChallengeRequest(wrongType));
    }

    @Test
    void validAssertionBindsBackendChallengeAndProxySession() {
        Challenge challenge = challenge();
        UUID proxySessionId = UUID.randomUUID();
        byte[] assertion = issue(challenge, "key-1", KEY, proxySessionId, NOW + 100);
        AssertionKeyRing keys = new AssertionKeyRing("key-1", KEY);

        assertEquals(
                AssertionProtocol.VerificationResult.ACCEPTED,
                AssertionProtocol.verifyAssertion(assertion, challenge, ISSUER, keys, NOW + 200)
        );

        byte[] otherSession = issue(challenge, "key-1", KEY, UUID.randomUUID(), NOW + 100);
        assertFalse(Arrays.equals(assertion, otherSession));
    }

    @Test
    void tamperedTruncatedTrailingAndWrongVersionAssertionsFailClosed() {
        Challenge challenge = challenge();
        AssertionKeyRing keys = new AssertionKeyRing("key-1", KEY);
        byte[] valid = issue(challenge, "key-1", KEY, UUID.randomUUID(), NOW + 100);

        byte[] tampered = valid.clone();
        tampered[tampered.length - 1] ^= 0x01;
        assertEquals(
                AssertionProtocol.VerificationResult.BAD_MAC,
                AssertionProtocol.verifyAssertion(tampered, challenge, ISSUER, keys, NOW + 200)
        );
        assertEquals(
                AssertionProtocol.VerificationResult.MALFORMED,
                AssertionProtocol.verifyAssertion(Arrays.copyOf(valid, valid.length - 1), challenge, ISSUER, keys, NOW + 200)
        );
        byte[] trailing = Arrays.copyOf(valid, valid.length + 1);
        assertEquals(
                AssertionProtocol.VerificationResult.MALFORMED,
                AssertionProtocol.verifyAssertion(trailing, challenge, ISSUER, keys, NOW + 200)
        );
        byte[] wrongVersion = valid.clone();
        wrongVersion[4] = 2;
        assertEquals(
                AssertionProtocol.VerificationResult.MALFORMED,
                AssertionProtocol.verifyAssertion(wrongVersion, challenge, ISSUER, keys, NOW + 200)
        );
        assertEquals(
                AssertionProtocol.VerificationResult.MALFORMED,
                AssertionProtocol.verifyAssertion(new byte[AssertionProtocol.MAX_MESSAGE_BYTES + 1],
                        challenge, ISSUER, keys, NOW + 200)
        );
    }

    @Test
    void wrongIssuerAudienceSubjectConnectionAndExactScopeAreRejected() {
        Challenge challenge = challenge();
        byte[] assertion = issue(challenge, "key-1", KEY, UUID.randomUUID(), NOW + 100);
        AssertionKeyRing keys = new AssertionKeyRing("key-1", KEY);
        assertEquals(
                AssertionProtocol.VerificationResult.CONTEXT_MISMATCH,
                AssertionProtocol.verifyAssertion(assertion, challenge, "other-proxy", keys, NOW + 200)
        );

        assertContextMismatch(assertion, new Challenge(
                challenge.challengeId(), challenge.nonce(), challenge.connectionId(), UUID.randomUUID(),
                challenge.backendId(), challenge.scope(), challenge.issuedAtMillis(), challenge.expiresAtMillis()
        ), keys);
        assertContextMismatch(assertion, new Challenge(
                challenge.challengeId(), challenge.nonce(), UUID.randomUUID(), challenge.subject(),
                challenge.backendId(), challenge.scope(), challenge.issuedAtMillis(), challenge.expiresAtMillis()
        ), keys);
        assertContextMismatch(assertion, new Challenge(
                challenge.challengeId(), challenge.nonce(), challenge.connectionId(), challenge.subject(),
                "another-backend", challenge.scope(), challenge.issuedAtMillis(), challenge.expiresAtMillis()
        ), keys);
        assertContextMismatch(assertion, new Challenge(
                challenge.challengeId(), challenge.nonce(), challenge.connectionId(), challenge.subject(),
                challenge.backendId(), new Scope("tenant-a", "network-a", "LOCAL", "other-backend"),
                challenge.issuedAtMillis(), challenge.expiresAtMillis()
        ), keys);
        assertContextMismatch(assertion, new Challenge(
                UUID.randomUUID(), challenge.nonce(), challenge.connectionId(), challenge.subject(),
                challenge.backendId(), challenge.scope(), challenge.issuedAtMillis(), challenge.expiresAtMillis()
        ), keys);
    }

    @Test
    void backendSpecificKeysAndKeyRotationAndRevocationAreEnforced() {
        Challenge challenge = challenge();
        byte[] oldKey = key(31);
        byte[] newKey = key(71);
        AssertionKeyRing ring = new AssertionKeyRing("key-old", oldKey);
        byte[] oldAssertion = issue(challenge, "key-old", oldKey, UUID.randomUUID(), NOW + 100);

        ring.rotate("key-new", newKey, NOW + 500);
        assertEquals(
                AssertionProtocol.VerificationResult.ACCEPTED,
                AssertionProtocol.verifyAssertion(oldAssertion, challenge, ISSUER, ring, NOW + 499)
        );
        assertEquals(
                AssertionProtocol.VerificationResult.UNKNOWN_OR_REVOKED_KEY,
                AssertionProtocol.verifyAssertion(oldAssertion, challenge, ISSUER, ring, NOW + 501)
        );

        byte[] newAssertion = issue(challenge, "key-new", newKey, UUID.randomUUID(), NOW + 100);
        assertEquals(
                AssertionProtocol.VerificationResult.ACCEPTED,
                AssertionProtocol.verifyAssertion(newAssertion, challenge, ISSUER, ring, NOW + 200)
        );
        ring.revoke("key-new");
        assertEquals(
                AssertionProtocol.VerificationResult.UNKNOWN_OR_REVOKED_KEY,
                AssertionProtocol.verifyAssertion(newAssertion, challenge, ISSUER, ring, NOW + 200)
        );

        AssertionKeyRing anotherBackend = new AssertionKeyRing("key-old", key(32));
        assertEquals(
                AssertionProtocol.VerificationResult.BAD_MAC,
                AssertionProtocol.verifyAssertion(oldAssertion, challenge, ISSUER, anotherBackend, NOW + 200)
        );
    }

    @Test
    void expiryAndLifetimeBoundsAreEnforced() {
        Challenge challenge = challenge();
        AssertionKeyRing keys = new AssertionKeyRing("key-1", KEY);
        byte[] assertion = issue(challenge, "key-1", KEY, UUID.randomUUID(), NOW + 100);
        assertEquals(
                AssertionProtocol.VerificationResult.EXPIRED_OR_INVALID_TIME,
                AssertionProtocol.verifyAssertion(assertion, challenge, ISSUER, keys, NOW + 5_101)
        );
        assertEquals(
                AssertionProtocol.VerificationResult.EXPIRED_OR_INVALID_TIME,
                AssertionProtocol.verifyAssertion(assertion, challenge, ISSUER, keys, challenge.expiresAtMillis() + 1)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> AssertionProtocol.issueAssertion(
                        challenge, "key-1", ISSUER, UUID.randomUUID(), KEY, NOW, 10_001
                )
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new Challenge(
                        UUID.randomUUID(), new byte[31], UUID.randomUUID(), UUID.randomUUID(),
                        "leaf-a", SCOPE, NOW, NOW + 1
                )
        );
    }

    @Test
    void keyAndNonceArraysAreDefensivelyCopied() {
        byte[] inputKey = key(7);
        AssertionKeyRing keys = new AssertionKeyRing("key-1", inputKey);
        Arrays.fill(inputKey, (byte) 0);
        byte[] copied = keys.activeKey();
        Arrays.fill(copied, (byte) 0);

        Challenge challenge = challenge();
        byte[] nonce = challenge.nonce();
        Arrays.fill(nonce, (byte) 0);
        assertFalse(Arrays.equals(new byte[Challenge.NONCE_LENGTH], challenge.nonce()));
        byte[] assertion = issue(challenge, "key-1", key(7), UUID.randomUUID(), NOW + 100);
        assertEquals(
                AssertionProtocol.VerificationResult.ACCEPTED,
                AssertionProtocol.verifyAssertion(assertion, challenge, ISSUER, keys, NOW + 200)
        );
    }

    private static void assertContextMismatch(byte[] assertion, Challenge expected, AssertionKeyRing keys) {
        assertEquals(
                AssertionProtocol.VerificationResult.CONTEXT_MISMATCH,
                AssertionProtocol.verifyAssertion(assertion, expected, ISSUER, keys, NOW + 200)
        );
    }

    private static byte[] issue(Challenge challenge, String keyId, byte[] key, UUID session, long issuedAt) {
        return AssertionProtocol.issueAssertion(
                challenge, keyId, ISSUER, session, key, issuedAt, 5_000
        );
    }

    private static Challenge challenge() {
        return new Challenge(
                UUID.randomUUID(),
                key(89),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "leaf-a",
                SCOPE,
                NOW,
                NOW + 15_000
        );
    }

    private static byte[] key(int value) {
        byte[] key = new byte[32];
        Arrays.fill(key, (byte) value);
        return key;
    }
}
