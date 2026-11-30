package io.github.sairwhat.vaelith.phase4b2.backend;

import io.github.sairwhat.vaelith.phase4b2.AssertionProtocol;
import io.github.sairwhat.vaelith.phase4b2.Challenge;
import io.github.sairwhat.vaelith.phase4b2.ChallengeStore;
import io.github.sairwhat.vaelith.phase4b2.Scope;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Isolated observation plugin. A valid assertion is recorded for feasibility only; it does
 * not activate Vaelith authentication or authorize gameplay.
 */
public final class BackendAssertionPlugin extends JavaPlugin implements Listener {
    public static final String CHANNEL = "vaelith:p4b2";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Object sessionLock = new Object();
    private final Map<UUID, PendingSession> sessions = new ConcurrentHashMap<>();
    private final AtomicLong challengeRequestCount = new AtomicLong();
    private final AtomicLong challengeIssuedCount = new AtomicLong();
    private final AtomicLong assertionMessageCount = new AtomicLong();
    private final AtomicLong acceptedCount = new AtomicLong();
    private final AtomicLong observationSkippedCount = new AtomicLong();
    private BackendConfiguration configuration;
    private ChallengeStore challenges;
    private PluginMessageListener messageListener;
    private volatile boolean enabled;

    @Override
    public void onEnable() {
        try {
            configuration = BackendConfiguration.load(getDataFolder().toPath(), getClass().getClassLoader());
        } catch (Exception failure) {
            throw new IllegalStateException("Unable to load the isolated Phase 4B.2 backend config", failure);
        }
        challenges = new ChallengeStore(configuration.maximumPending());
        messageListener = this::onPluginMessage;
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getMessenger().registerOutgoingPluginChannel(this, CHANNEL);
        Bukkit.getMessenger().registerIncomingPluginChannel(this, CHANNEL, messageListener);
        enabled = true;
        getLogger().info("Phase 4B.2 assertion observer initialized; it does not gate gameplay.");
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPlayerJoin(PlayerJoinEvent event) {
        ensurePendingSession(event.getPlayer());
    }

    private PendingSession ensurePendingSession(Player player) {
        synchronized (sessionLock) {
            if (!enabled) {
                return null;
            }
            UUID subject = player.getUniqueId();
            PendingSession current = sessions.get(subject);
            if (current != null && current.player == player) {
                return current;
            }
            if (current != null) {
                sessions.remove(subject, current);
                challenges.remove(current.challenge.challengeId());
            }
            if (sessions.size() >= configuration.maximumPending()) {
                observationSkippedCount.incrementAndGet();
                return null;
            }
            long now = System.currentTimeMillis();
            byte[] nonce = new byte[Challenge.NONCE_LENGTH];
            RANDOM.nextBytes(nonce);
            Challenge challenge = new Challenge(
                    UUID.randomUUID(),
                    nonce,
                    UUID.randomUUID(),
                    subject,
                    configuration.backendId(),
                    configuration.scope(),
                    now,
                    Math.addExact(now, configuration.challengeTtlMillis())
            );
            Arrays.fill(nonce, (byte) 0);
            if (!challenges.register(challenge, now)) {
                observationSkippedCount.incrementAndGet();
                return null;
            }
            PendingSession pending = new PendingSession(player, subject, challenge);
            sessions.put(subject, pending);
            return pending;
        }
    }

    private void requestChallenge(Player player) {
        PendingSession pending = ensurePendingSession(player);
        if (pending == null) {
            return;
        }
        synchronized (sessionLock) {
            if (!enabled || sessions.get(pending.subject) != pending || pending.verified || pending.challengeSent) {
                return;
            }
            pending.challengeSent = true;
        }
        try {
            if (player.getScheduler().runDelayed(
                    this,
                    task -> sendChallenge(pending),
                    () -> retirePending(pending),
                    1L
            ) == null) {
                retirePending(pending);
                observationSkippedCount.incrementAndGet();
            }
        } catch (RuntimeException failure) {
            retirePending(pending);
            observationSkippedCount.incrementAndGet();
            getLogger().warning("Challenge observation could not be scheduled; gameplay was not restricted.");
        }
    }

    private void sendChallenge(PendingSession pending) {
        Player player = pending.player;
        synchronized (sessionLock) {
            if (!enabled || sessions.get(pending.subject) != pending || pending.verified
                    || !pending.challengeSent || !player.isOnline()) {
                return;
            }
        }
        try {
            player.sendPluginMessage(this, CHANNEL, AssertionProtocol.encodeChallenge(pending.challenge));
            challengeIssuedCount.incrementAndGet();
        } catch (RuntimeException failure) {
            retirePending(pending);
            observationSkippedCount.incrementAndGet();
            getLogger().warning("Challenge observation could not be sent; gameplay was not restricted.");
        }
    }

    private void retirePending(PendingSession pending) {
        synchronized (sessionLock) {
            sessions.remove(pending.subject, pending);
            challenges.remove(pending.challenge.challengeId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        synchronized (sessionLock) {
            PendingSession pending = sessions.remove(event.getPlayer().getUniqueId());
            if (pending != null) {
                challenges.remove(pending.challenge.challengeId());
            }
        }
    }

    private void onPluginMessage(String channel, Player player, byte[] payload) {
        if (!CHANNEL.equals(channel) || payload == null || payload.length > AssertionProtocol.MAX_MESSAGE_BYTES) {
            return;
        }
        if (AssertionProtocol.isChallengeRequest(payload)) {
            challengeRequestCount.incrementAndGet();
            requestChallenge(player);
            return;
        }
        synchronized (sessionLock) {
            PendingSession pending = sessions.get(player.getUniqueId());
            if (pending == null || pending.player != player || pending.verified || !pending.challengeSent) {
                return;
            }
            assertionMessageCount.incrementAndGet();
            long now = System.currentTimeMillis();
            AssertionProtocol.VerificationResult result = AssertionProtocol.verifyAssertion(
                    payload,
                    pending.challenge,
                    configuration.proxyId(),
                    configuration.keyRing(),
                    now
            );
            if (result != AssertionProtocol.VerificationResult.ACCEPTED
                    || !challenges.consume(pending.challenge, now)) {
                return;
            }
            pending.verified = true;
            acceptedCount.incrementAndGet();
            getLogger().info("A challenge-bound proxy assertion was accepted (prototype only).");
        }
    }

    @Override
    public void onDisable() {
        enabled = false;
        if (messageListener != null) {
            Bukkit.getMessenger().unregisterIncomingPluginChannel(this, CHANNEL, messageListener);
            Bukkit.getMessenger().unregisterOutgoingPluginChannel(this, CHANNEL);
        }
        synchronized (sessionLock) {
            sessions.clear();
            if (challenges != null) {
                challenges.clear();
            }
        }
        if (configuration != null) {
            configuration.close();
        }
        getLogger().info("Phase 4B.2 observer stopped; challenges-issued=" + challengeIssuedCount.get()
                + ", challenge-requests-received=" + challengeRequestCount.get()
                + ", assertions-received=" + assertionMessageCount.get()
                + ", assertions-accepted=" + acceptedCount.get()
                + ", observations-skipped=" + observationSkippedCount.get() + ".");
    }

    long acceptedCountForTests() {
        return acceptedCount.get();
    }

    private static final class PendingSession {
        private final Player player;
        private final UUID subject;
        private final Challenge challenge;
        private boolean verified;
        private boolean challengeSent;

        private PendingSession(Player player, UUID subject, Challenge challenge) {
            this.player = player;
            this.subject = subject;
            this.challenge = challenge;
        }
    }
}
