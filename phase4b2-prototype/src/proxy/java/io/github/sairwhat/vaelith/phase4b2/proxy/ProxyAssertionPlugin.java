package io.github.sairwhat.vaelith.phase4b2.proxy;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import io.github.sairwhat.vaelith.phase4b2.AssertionProtocol;
import io.github.sairwhat.vaelith.phase4b2.Challenge;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

@Plugin(
        id = "vaelith-p4b2-proxy",
        name = "Vaelith Phase 4B.2 Proxy Assertion Prototype",
        version = "0.1.0"
)
public final class ProxyAssertionPlugin {
    public static final MinecraftChannelIdentifier CHANNEL =
            MinecraftChannelIdentifier.from("vaelith:p4b2");
    private static final int MAX_PROXY_SESSIONS = 16_384;
    private static final int MAX_PENDING_CONNECTION_CHECKS = 1_024;
    private static final long ASSERTION_LIFETIME_MILLIS = 5_000;

    private final ProxyServer proxy;
    private final Logger logger;
    private final ProxyConfiguration configuration;
    private final Object sessionLock = new Object();
    private final Map<UUID, ProxySession> sessions = new ConcurrentHashMap<>();
    private final Set<ScheduledTask> pendingConnectionChecks = ConcurrentHashMap.newKeySet();
    private final AtomicLong channelHandledAtTail = new AtomicLong();
    private final AtomicLong postLoginCount = new AtomicLong();
    private final AtomicLong preConnectDeniedCount = new AtomicLong();
    private final AtomicLong preConnectAllowedCount = new AtomicLong();
    private final AtomicLong channelMessageCount = new AtomicLong();
    private final AtomicLong clientSourceMessageCount = new AtomicLong();
    private final AtomicLong backendSourceMessageCount = new AtomicLong();
    private final AtomicLong otherSourceMessageCount = new AtomicLong();
    private final AtomicLong establishedConnectionCount = new AtomicLong();
    private final AtomicLong challengeRequestCount = new AtomicLong();
    private final AtomicLong challengeRequestFailureCount = new AtomicLong();
    private volatile boolean initialized;

    @Inject
    public ProxyAssertionPlugin(ProxyServer proxy, Logger logger, @DataDirectory Path dataDirectory) {
        this.proxy = proxy;
        this.logger = logger;
        try {
            configuration = ProxyConfiguration.load(dataDirectory, getClass().getClassLoader());
        } catch (Exception failure) {
            throw new IllegalStateException("Unable to load the isolated Phase 4B.2 proxy config", failure);
        }
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        proxy.getChannelRegistrar().register(CHANNEL);
        initialized = true;
        logger.info("Phase 4B.2 assertion prototype initialized; production authentication is not enabled.");
    }

    @Subscribe(priority = Short.MAX_VALUE)
    public void onPostLogin(PostLoginEvent event) {
        if (!initialized) {
            return;
        }
        postLoginCount.incrementAndGet();
        Player player = event.getPlayer();
        synchronized (sessionLock) {
            UUID playerId = player.getUniqueId();
            ProxySession previous = sessions.remove(playerId);
            if (previous != null) {
                previous.active = false;
            }
            if (sessions.size() >= MAX_PROXY_SESSIONS) {
                return;
            }
            sessions.put(playerId, new ProxySession(player, UUID.randomUUID(), player.isOnlineMode()));
        }
    }

    @Subscribe(priority = Short.MAX_VALUE)
    public void onDisconnect(DisconnectEvent event) {
        synchronized (sessionLock) {
            ProxySession session = sessions.remove(event.getPlayer().getUniqueId());
            if (session != null) {
                session.active = false;
            }
        }
    }

    @Subscribe(priority = Short.MAX_VALUE)
    public void onServerPreConnect(ServerPreConnectEvent event) {
        String serverName = event.getOriginalServer().getServerInfo().getName();
        ProxyConfiguration.BackendProfile profile = configuration.byServerName().get(serverName);
        if (profile == null || !profile.premiumOnly()) {
            return;
        }
        boolean allowed = true;
        Player player = event.getPlayer();
        ProxySession session = sessions.get(player.getUniqueId());
        if (session == null || !session.active || session.player != player
                || !session.onlineMode || !player.isOnlineMode()) {
            allowed = false;
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
        }
        if (allowed) {
            preConnectAllowedCount.incrementAndGet();
        } else {
            preConnectDeniedCount.incrementAndGet();
        }
    }

    @Subscribe(priority = Short.MAX_VALUE)
    public void onServerConnected(ServerConnectedEvent event) {
        if (!initialized) {
            return;
        }
        Player player = event.getPlayer();
        String serverName = event.getServer().getServerInfo().getName();
        ProxyConfiguration.BackendProfile profile = configuration.byServerName().get(serverName);
        if (profile == null) {
            return;
        }
        establishedConnectionCount.incrementAndGet();
        if (pendingConnectionChecks.size() >= MAX_PENDING_CONNECTION_CHECKS) {
            challengeRequestFailureCount.incrementAndGet();
            return;
        }
        UUID subject = player.getUniqueId();
        RegisteredServer target = event.getServer();
        AtomicReference<ScheduledTask> taskReference = new AtomicReference<>();
        try {
            ScheduledTask task = proxy.getScheduler().buildTask(this, () -> {
                ScheduledTask currentTask = taskReference.get();
                if (currentTask != null) {
                    pendingConnectionChecks.remove(currentTask);
                }
                sendChallengeRequest(subject, target);
            }).delay(Duration.ofMillis(50)).schedule();
            taskReference.set(task);
            pendingConnectionChecks.add(task);
            if (!initialized) {
                task.cancel();
                pendingConnectionChecks.remove(task);
            }
        } catch (RuntimeException failure) {
            challengeRequestFailureCount.incrementAndGet();
        }
    }

    private void sendChallengeRequest(UUID subject, RegisteredServer target) {
        if (!initialized) {
            return;
        }
        ProxySession session = sessions.get(subject);
        if (session == null || !session.active || !session.player.getUniqueId().equals(subject)) {
            return;
        }
        Player player = session.player;
        String serverName = target.getServerInfo().getName();
        ProxyConfiguration.BackendProfile profile = configuration.byServerName().get(serverName);
        if (profile == null || (profile.premiumOnly() && (!session.onlineMode || !player.isOnlineMode()))) {
            return;
        }
        ServerConnection backend = player.getCurrentServer().orElse(null);
        if (backend == null || backend.getPlayer() != player || !backend.getServer().equals(target)
                || player.getCurrentServer().filter(current -> current == backend).isEmpty()) {
            return;
        }
        if (backend.sendPluginMessage(CHANNEL, AssertionProtocol.encodeChallengeRequest())) {
            challengeRequestCount.incrementAndGet();
        } else {
            challengeRequestFailureCount.incrementAndGet();
        }
    }

    @Subscribe(priority = Short.MAX_VALUE)
    public void onPluginMessage(PluginMessageEvent event) {
        if (!CHANNEL.equals(event.getIdentifier())) {
            return;
        }
        channelMessageCount.incrementAndGet();
        // All messages on the reserved channel are consumed before source or payload checks.
        event.setResult(PluginMessageEvent.ForwardResult.handled());
        if (event.getSource() instanceof Player) {
            clientSourceMessageCount.incrementAndGet();
        } else if (event.getSource() instanceof ServerConnection) {
            backendSourceMessageCount.incrementAndGet();
        } else {
            otherSourceMessageCount.incrementAndGet();
        }
        if (!(event.getSource() instanceof ServerConnection backend)
                || !(event.getTarget() instanceof Player player)) {
            return;
        }
        ProxyConfiguration.BackendProfile profile =
                configuration.byServerName().get(backend.getServerInfo().getName());
        if (profile == null) {
            return;
        }
        ProxySession session = sessions.get(player.getUniqueId());
        if (session == null || !session.active || session.player != player || !session.onlineMode
                || !player.isOnlineMode() || backend.getPlayer() != player
                || player.getCurrentServer().filter(current -> current == backend).isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Challenge challenge;
        try {
            challenge = AssertionProtocol.decodeChallenge(event.getData());
        } catch (AssertionProtocol.ProtocolException invalid) {
            return;
        }
        if (!challenge.subject().equals(player.getUniqueId())
                || !challenge.backendId().equals(profile.backendId())
                || !challenge.scope().equals(profile.scope())
                || challenge.issuedAtMillis() > now + 2_000
                || challenge.expiresAtMillis() <= now) {
            return;
        }
        byte[] key = profile.keyCopy();
        byte[] assertion;
        try {
            assertion = AssertionProtocol.issueAssertion(
                    challenge,
                    profile.keyId(),
                    configuration.issuer(),
                    session.id,
                    key,
                    now,
                    ASSERTION_LIFETIME_MILLIS
            );
        } catch (RuntimeException invalid) {
            return;
        } finally {
            java.util.Arrays.fill(key, (byte) 0);
        }
        if (session.active && sessions.get(player.getUniqueId()) == session
                && player.getCurrentServer().filter(current -> current == backend).isPresent()) {
            backend.sendPluginMessage(CHANNEL, assertion);
        }
    }

    @Subscribe(priority = Short.MIN_VALUE)
    public void observeChannelOrdering(PluginMessageEvent event) {
        if (CHANNEL.equals(event.getIdentifier()) && !event.getResult().isAllowed()) {
            channelHandledAtTail.incrementAndGet();
        }
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        initialized = false;
        synchronized (sessionLock) {
            sessions.values().forEach(session -> session.active = false);
            sessions.clear();
        }
        pendingConnectionChecks.forEach(ScheduledTask::cancel);
        pendingConnectionChecks.clear();
        proxy.getChannelRegistrar().unregister(CHANNEL);
        configuration.close();
        logger.log(Level.INFO, "Phase 4B.2 prototype stopped; post-login=" + postLoginCount.get()
                + ", premium-target connects allowed=" + preConnectAllowedCount.get()
                + ", denied=" + preConnectDeniedCount.get()
                + ", reserved-channel messages=" + channelMessageCount.get()
                + " [client=" + clientSourceMessageCount.get()
                + ", backend=" + backendSourceMessageCount.get()
                + ", other=" + otherSourceMessageCount.get() + "]"
                + ", established-backend-connections=" + establishedConnectionCount.get()
                + ", challenge-requests-sent=" + challengeRequestCount.get()
                + ", challenge-request-send-failures=" + challengeRequestFailureCount.get()
                + ", handled-at-tail=" + channelHandledAtTail.get() + ".");
    }

    private static final class ProxySession {
        private final Player player;
        private final UUID id;
        private final boolean onlineMode;
        private volatile boolean active = true;

        private ProxySession(Player player, UUID id, boolean onlineMode) {
            this.player = player;
            this.id = id;
            this.onlineMode = onlineMode;
        }
    }
}
