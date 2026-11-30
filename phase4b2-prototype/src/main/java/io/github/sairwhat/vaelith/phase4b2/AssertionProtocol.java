package io.github.sairwhat.vaelith.phase4b2;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Strict binary version-1 challenge and HMAC-SHA-256 assertion codec. */
public final class AssertionProtocol {
    public static final int MAX_MESSAGE_BYTES = 2_048;
    public static final long MAX_CHALLENGE_LIFETIME_MILLIS = 30_000;
    public static final long MAX_ASSERTION_LIFETIME_MILLIS = 10_000;
    private static final int MAGIC = 0x56415032; // "VAP2"
    private static final int VERSION = 1;
    private static final int CHALLENGE_REQUEST_TYPE = 3;
    private static final int CHALLENGE_TYPE = 1;
    private static final int ASSERTION_TYPE = 2;
    private static final int MAC_LENGTH = 32;
    private static final long CLOCK_SKEW_MILLIS = 2_000;

    private AssertionProtocol() {
    }

    public static byte[] encodeChallenge(Challenge challenge) {
        Objects.requireNonNull(challenge, "challenge");
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream output = new DataOutputStream(bytes);
            writeHeader(output, CHALLENGE_TYPE);
            writeUuid(output, challenge.challengeId());
            output.write(challenge.nonce());
            writeUuid(output, challenge.connectionId());
            writeUuid(output, challenge.subject());
            writeIdentifier(output, challenge.backendId());
            writeScope(output, challenge.scope());
            output.writeLong(challenge.issuedAtMillis());
            output.writeLong(challenge.expiresAtMillis());
            output.flush();
            return bounded(bytes.toByteArray());
        } catch (IOException impossible) {
            throw new IllegalStateException("Unable to encode challenge", impossible);
        }
    }

    /** Encodes the proxy's request for a fresh backend challenge. */
    public static byte[] encodeChallengeRequest() {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream output = new DataOutputStream(bytes);
            writeHeader(output, CHALLENGE_REQUEST_TYPE);
            output.flush();
            return bounded(bytes.toByteArray());
        } catch (IOException impossible) {
            throw new IllegalStateException("Unable to encode challenge request", impossible);
        }
    }

    /** Returns true only for the exact versioned, header-only challenge request. */
    public static boolean isChallengeRequest(byte[] payload) {
        if (payload == null || payload.length != 6) {
            return false;
        }
        try {
            DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload));
            readHeader(input, CHALLENGE_REQUEST_TYPE);
            requireEnd(input);
            return true;
        } catch (IOException | ProtocolException invalid) {
            return false;
        }
    }

    public static Challenge decodeChallenge(byte[] payload) throws ProtocolException {
        Objects.requireNonNull(payload, "payload");
        if (payload.length == 0 || payload.length > MAX_MESSAGE_BYTES) {
            throw new ProtocolException("Challenge size is invalid");
        }
        try {
            DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload));
            readHeader(input, CHALLENGE_TYPE);
            UUID challengeId = readUuid(input);
            byte[] nonce = input.readNBytes(Challenge.NONCE_LENGTH);
            if (nonce.length != Challenge.NONCE_LENGTH) {
                throw new ProtocolException("Challenge nonce is truncated");
            }
            UUID connectionId = readUuid(input);
            UUID subject = readUuid(input);
            String backendId = readIdentifier(input);
            Scope scope = readScope(input);
            long issuedAt = input.readLong();
            long expiresAt = input.readLong();
            requireEnd(input);
            if (expiresAt - issuedAt > MAX_CHALLENGE_LIFETIME_MILLIS) {
                throw new ProtocolException("Challenge lifetime exceeds the protocol bound");
            }
            return new Challenge(
                    challengeId, nonce, connectionId, subject, backendId, scope, issuedAt, expiresAt
            );
        } catch (IOException | IllegalArgumentException failure) {
            throw new ProtocolException("Challenge encoding is invalid", failure);
        }
    }

    public static byte[] issueAssertion(
            Challenge challenge,
            String keyId,
            String issuer,
            UUID proxySessionId,
            byte[] key,
            long issuedAtMillis,
            long requestedLifetimeMillis
    ) {
        Objects.requireNonNull(challenge, "challenge");
        Challenge.identifier(keyId, "keyId");
        Challenge.identifier(issuer, "issuer");
        Objects.requireNonNull(proxySessionId, "proxySessionId");
        Objects.requireNonNull(key, "key");
        if (key.length != 32 || requestedLifetimeMillis < 1
                || requestedLifetimeMillis > MAX_ASSERTION_LIFETIME_MILLIS
                || issuedAtMillis < challenge.issuedAtMillis() - CLOCK_SKEW_MILLIS
                || issuedAtMillis >= challenge.expiresAtMillis()) {
            throw new IllegalArgumentException("Assertion issue parameters are invalid");
        }
        long expiresAtMillis = Math.min(
                Math.addExact(issuedAtMillis, requestedLifetimeMillis),
                challenge.expiresAtMillis()
        );
        if (expiresAtMillis <= issuedAtMillis) {
            throw new IllegalArgumentException("Assertion would already be expired");
        }
        Assertion assertion = new Assertion(
                keyId,
                issuer,
                proxySessionId,
                challenge.backendId(),
                challenge.subject(),
                challenge.connectionId(),
                challenge.backendId(),
                challenge.scope(),
                challenge.challengeId(),
                challenge.nonce(),
                challenge.issuedAtMillis(),
                challenge.expiresAtMillis(),
                issuedAtMillis,
                expiresAtMillis
        );
        byte[] body = encodeAssertionBody(assertion);
        byte[] mac;
        try {
            mac = hmac(key, body);
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("HMAC-SHA-256 is unavailable", failure);
        }
        byte[] payload = Arrays.copyOf(body, body.length + mac.length);
        System.arraycopy(mac, 0, payload, body.length, mac.length);
        return bounded(payload);
    }

    public static VerificationResult verifyAssertion(
            byte[] payload,
            Challenge expectedChallenge,
            String expectedIssuer,
            AssertionKeyRing keyRing,
            long nowMillis
    ) {
        Objects.requireNonNull(expectedChallenge, "expectedChallenge");
        Objects.requireNonNull(keyRing, "keyRing");
        try {
            if (payload == null || payload.length <= MAC_LENGTH || payload.length > MAX_MESSAGE_BYTES) {
                return VerificationResult.MALFORMED;
            }
            DecodedAssertion decoded = decodeAssertion(payload);
            Optional<byte[]> verificationKey = keyRing.keyForVerification(decoded.assertion.keyId, nowMillis);
            if (verificationKey.isEmpty()) {
                return VerificationResult.UNKNOWN_OR_REVOKED_KEY;
            }
            byte[] body = Arrays.copyOf(payload, payload.length - MAC_LENGTH);
            byte[] key = verificationKey.get();
            byte[] expectedMac;
            try {
                expectedMac = hmac(key, body);
            } finally {
                Arrays.fill(key, (byte) 0);
            }
            boolean validMac = MessageDigest.isEqual(expectedMac, decoded.mac);
            Arrays.fill(expectedMac, (byte) 0);
            if (!validMac) {
                return VerificationResult.BAD_MAC;
            }
            Assertion assertion = decoded.assertion;
            if (!assertion.issuer.equals(expectedIssuer)
                    || !assertion.audience.equals(expectedChallenge.backendId())
                    || !assertion.backendId.equals(expectedChallenge.backendId())
                    || !assertion.subject.equals(expectedChallenge.subject())
                    || !assertion.connectionId.equals(expectedChallenge.connectionId())
                    || !assertion.scope.equals(expectedChallenge.scope())
                    || !assertion.challengeId.equals(expectedChallenge.challengeId())
                    || !MessageDigest.isEqual(assertion.nonce, expectedChallenge.nonce())
                    || assertion.challengeIssuedAtMillis != expectedChallenge.issuedAtMillis()
                    || assertion.challengeExpiresAtMillis != expectedChallenge.expiresAtMillis()) {
                return VerificationResult.CONTEXT_MISMATCH;
            }
            if (nowMillis > expectedChallenge.expiresAtMillis()
                    || assertion.issuedAtMillis < expectedChallenge.issuedAtMillis() - CLOCK_SKEW_MILLIS
                    || assertion.issuedAtMillis > nowMillis + CLOCK_SKEW_MILLIS
                    || assertion.expiresAtMillis <= nowMillis
                    || assertion.expiresAtMillis <= assertion.issuedAtMillis
                    || assertion.expiresAtMillis > expectedChallenge.expiresAtMillis()
                    || assertion.expiresAtMillis - assertion.issuedAtMillis > MAX_ASSERTION_LIFETIME_MILLIS) {
                return VerificationResult.EXPIRED_OR_INVALID_TIME;
            }
            return VerificationResult.ACCEPTED;
        } catch (ProtocolException | IOException | GeneralSecurityException | ArithmeticException failure) {
            return VerificationResult.MALFORMED;
        } catch (RuntimeException failure) {
            return VerificationResult.MALFORMED;
        }
    }

    private static byte[] encodeAssertionBody(Assertion assertion) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream output = new DataOutputStream(bytes);
            writeHeader(output, ASSERTION_TYPE);
            writeIdentifier(output, assertion.keyId);
            writeIdentifier(output, assertion.issuer);
            writeUuid(output, assertion.proxySessionId);
            writeIdentifier(output, assertion.audience);
            writeUuid(output, assertion.subject);
            writeUuid(output, assertion.connectionId);
            writeIdentifier(output, assertion.backendId);
            writeScope(output, assertion.scope);
            writeUuid(output, assertion.challengeId);
            output.write(assertion.nonce);
            output.writeLong(assertion.challengeIssuedAtMillis);
            output.writeLong(assertion.challengeExpiresAtMillis);
            output.writeLong(assertion.issuedAtMillis);
            output.writeLong(assertion.expiresAtMillis);
            output.flush();
            return bounded(bytes.toByteArray());
        } catch (IOException impossible) {
            throw new IllegalStateException("Unable to encode assertion", impossible);
        }
    }

    private static DecodedAssertion decodeAssertion(byte[] payload) throws ProtocolException, IOException {
        int bodyLength = payload.length - MAC_LENGTH;
        byte[] mac = Arrays.copyOfRange(payload, bodyLength, payload.length);
        DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload, 0, bodyLength));
        readHeader(input, ASSERTION_TYPE);
        String keyId = readIdentifier(input);
        String issuer = readIdentifier(input);
        UUID proxySessionId = readUuid(input);
        String audience = readIdentifier(input);
        UUID subject = readUuid(input);
        UUID connectionId = readUuid(input);
        String backendId = readIdentifier(input);
        Scope scope = readScope(input);
        UUID challengeId = readUuid(input);
        byte[] nonce = input.readNBytes(Challenge.NONCE_LENGTH);
        if (nonce.length != Challenge.NONCE_LENGTH) {
            throw new ProtocolException("Assertion nonce is truncated");
        }
        long challengeIssuedAtMillis = input.readLong();
        long challengeExpiresAtMillis = input.readLong();
        long issuedAtMillis = input.readLong();
        long expiresAtMillis = input.readLong();
        requireEnd(input);
        if (challengeIssuedAtMillis < 0
                || challengeExpiresAtMillis <= challengeIssuedAtMillis
                || challengeExpiresAtMillis - challengeIssuedAtMillis > MAX_CHALLENGE_LIFETIME_MILLIS) {
            throw new ProtocolException("Assertion challenge time range is invalid");
        }
        Assertion assertion = new Assertion(
                keyId, issuer, proxySessionId, audience, subject, connectionId, backendId, scope, challengeId, nonce,
                challengeIssuedAtMillis, challengeExpiresAtMillis, issuedAtMillis, expiresAtMillis
        );
        return new DecodedAssertion(assertion, mac);
    }

    private static void writeHeader(DataOutputStream output, int type) throws IOException {
        output.writeInt(MAGIC);
        output.writeByte(VERSION);
        output.writeByte(type);
    }

    private static void readHeader(DataInputStream input, int expectedType) throws IOException, ProtocolException {
        if (input.readInt() != MAGIC || input.readUnsignedByte() != VERSION
                || input.readUnsignedByte() != expectedType) {
            throw new ProtocolException("Protocol header is invalid");
        }
    }

    private static void writeUuid(DataOutputStream output, UUID uuid) throws IOException {
        output.writeLong(uuid.getMostSignificantBits());
        output.writeLong(uuid.getLeastSignificantBits());
    }

    private static UUID readUuid(DataInputStream input) throws IOException {
        return new UUID(input.readLong(), input.readLong());
    }

    private static void writeScope(DataOutputStream output, Scope scope) throws IOException {
        writeIdentifier(output, scope.tenantId());
        writeIdentifier(output, scope.networkId());
        writeIdentifier(output, scope.kind());
        writeIdentifier(output, scope.scopeId());
    }

    private static Scope readScope(DataInputStream input) throws IOException {
        return new Scope(
                readIdentifier(input), readIdentifier(input), readIdentifier(input), readIdentifier(input)
        );
    }

    private static void writeIdentifier(DataOutputStream output, String value) throws IOException {
        byte[] bytes = Challenge.identifier(value, "identifier").getBytes(StandardCharsets.US_ASCII);
        if (bytes.length > 128) {
            throw new IllegalArgumentException("Protocol identifier exceeds the size bound");
        }
        output.writeShort(bytes.length);
        output.write(bytes);
    }

    private static String readIdentifier(DataInputStream input) throws IOException {
        int length = input.readUnsignedShort();
        if (length < 1 || length > 128) {
            throw new IOException("Protocol identifier length is invalid");
        }
        byte[] bytes = input.readNBytes(length);
        if (bytes.length != length) {
            throw new IOException("Protocol identifier is truncated");
        }
        String value = new String(bytes, StandardCharsets.US_ASCII);
        if (!Arrays.equals(bytes, value.getBytes(StandardCharsets.US_ASCII))) {
            throw new IOException("Protocol identifier is not ASCII");
        }
        try {
            return Challenge.identifier(value, "identifier");
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Protocol identifier is invalid", invalid);
        }
    }

    private static void requireEnd(DataInputStream input) throws IOException {
        if (input.read() != -1) {
            throw new IOException("Unexpected trailing protocol bytes");
        }
    }

    private static byte[] hmac(byte[] key, byte[] body) throws GeneralSecurityException {
        if (key.length != 32) {
            throw new GeneralSecurityException("Invalid HMAC key size");
        }
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(body);
    }

    private static byte[] bounded(byte[] bytes) {
        if (bytes.length > MAX_MESSAGE_BYTES) {
            throw new IllegalArgumentException("Protocol message exceeds the size bound");
        }
        return bytes;
    }

    private record Assertion(
            String keyId,
            String issuer,
            UUID proxySessionId,
            String audience,
            UUID subject,
            UUID connectionId,
            String backendId,
            Scope scope,
            UUID challengeId,
            byte[] nonce,
            long challengeIssuedAtMillis,
            long challengeExpiresAtMillis,
            long issuedAtMillis,
            long expiresAtMillis
    ) {
        private Assertion {
            Objects.requireNonNull(proxySessionId, "proxySessionId");
            nonce = nonce.clone();
        }
    }

    private record DecodedAssertion(Assertion assertion, byte[] mac) {
    }

    public enum VerificationResult {
        ACCEPTED,
        MALFORMED,
        UNKNOWN_OR_REVOKED_KEY,
        BAD_MAC,
        CONTEXT_MISMATCH,
        EXPIRED_OR_INVALID_TIME
    }

    public static final class ProtocolException extends Exception {
        public ProtocolException(String message) {
            super(message);
        }

        public ProtocolException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
