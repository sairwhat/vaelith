package io.github.sairwhat.vaelith.core.identity;

import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import io.github.sairwhat.vaelith.core.scheduler.VaelithScheduler;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

final class PlayerIdentityListener implements Listener, AutoCloseable {
    private final JavaPlugin plugin;
    private final PlayerIdentityService identities;
    private final VaelithScheduler scheduler;
    private final VaelithLogger logger;
    private final Semaphore pendingJoinCapacity;
    private final ConcurrentHashMap<UUID, UUID> pendingJoins = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();

    PlayerIdentityListener(
            JavaPlugin plugin,
            PlayerIdentityService identities,
            VaelithScheduler scheduler,
            VaelithLogger logger,
            int maximumPendingJoins
    ) {
        this.plugin = plugin;
        this.identities = identities;
        this.scheduler = scheduler;
        this.logger = logger;
        this.pendingJoinCapacity = new Semaphore(maximumPendingJoins);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (closed.get()) {
            return;
        }
        Player player = event.getPlayer();
        UUID platformPlayerId = player.getUniqueId();
        String username = player.getName();
        IdentityEvidence evidence = IdentityEvidence.fromPaperSession(
                platformPlayerId,
                plugin.getServer().getOnlineMode()
        );

        Optional<PlayerSession> active = identities.onlineSession(platformPlayerId);
        if (active.isPresent()
                && active.get().provider() == evidence.provider()
                && active.get().username().equals(username)) {
            return;
        }
        active.ifPresent(session -> identities.disconnect(session).ifPresent(ended ->
                fire(ended, PlayerIdentityLifecycleEvent.Type.SESSION_ENDED, Optional.empty())
        ));

        UUID requestId = UUID.randomUUID();
        if (!pendingJoinCapacity.tryAcquire()) {
            logger.warning("Player identity profile queue is full; the session was not activated.");
            return;
        }
        if (pendingJoins.putIfAbsent(platformPlayerId, requestId) != null) {
            pendingJoinCapacity.release();
            return;
        }
        if (closed.get()) {
            removePending(platformPlayerId, requestId);
            return;
        }

        try {
            identities.openSession(platformPlayerId, evidence, username).whenComplete((session, failure) -> {
                if (failure != null) {
                    removePending(platformPlayerId, requestId);
                    Throwable cause = unwrap(failure);
                    if (!(cause instanceof PlayerSessionSupersededException)
                            && !(cause instanceof PlayerIdentityException
                            && closed.get())) {
                        logger.warning("Player identity profile loading failed ("
                                + cause.getClass().getSimpleName() + ").");
                    }
                    return;
                }
                if (closed.get()) {
                    identities.disconnect(session);
                    removePending(platformPlayerId, requestId);
                    return;
                }
                scheduleSessionReady(player, session, requestId);
            });
        } catch (RuntimeException failure) {
            removePending(platformPlayerId, requestId);
            logger.warning("Player identity session could not be scheduled ("
                    + failure.getClass().getSimpleName() + ").");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID platformPlayerId = event.getPlayer().getUniqueId();
        boolean profileLoading = removePending(platformPlayerId);
        identities.disconnect(platformPlayerId).ifPresent(session -> {
            if (!profileLoading) {
                fire(session, PlayerIdentityLifecycleEvent.Type.SESSION_ENDED, Optional.empty());
            }
        });
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        HandlerList.unregisterAll(this);
        pendingJoins.forEach(this::removePending);
    }

    private void scheduleSessionReady(Player player, PlayerSession session, UUID requestId) {
        try {
            scheduler.scheduleEntity(
                    player,
                    0,
                    entity -> {
                        if (closed.get() || !identities.isCurrent(session)) {
                            removePending(session.platformPlayerId(), requestId);
                            return;
                        }
                        if (!(entity instanceof Player onlinePlayer)
                                || !onlinePlayer.isOnline()
                                || !onlinePlayer.getUniqueId().equals(session.platformPlayerId())) {
                            identities.disconnect(session);
                            removePending(session.platformPlayerId(), requestId);
                            return;
                        }
                        try {
                            if (session.profileCreated()) {
                                fire(session, PlayerIdentityLifecycleEvent.Type.PROFILE_CREATED, Optional.empty());
                            }
                            session.previousUsername().ifPresent(previous ->
                                    fire(session, PlayerIdentityLifecycleEvent.Type.USERNAME_CHANGED, Optional.of(previous))
                            );
                            fire(session, PlayerIdentityLifecycleEvent.Type.SESSION_STARTED, Optional.empty());
                        } finally {
                            removePending(session.platformPlayerId(), requestId);
                        }
                    },
                    () -> {
                        identities.disconnect(session);
                        removePending(session.platformPlayerId(), requestId);
                    }
            );
        } catch (RuntimeException rejected) {
            identities.disconnect(session);
            removePending(session.platformPlayerId(), requestId);
            if (!closed.get()) {
                logger.warning("Player identity owner-thread handoff failed ("
                        + rejected.getClass().getSimpleName() + ").");
            }
        }
    }

    private void fire(
            PlayerSession session,
            PlayerIdentityLifecycleEvent.Type type,
            Optional<String> previousUsername
    ) {
        if (closed.get()) {
            return;
        }
        plugin.getServer().getPluginManager().callEvent(new PlayerIdentityLifecycleEvent(
                type,
                session.playerId(),
                session.sessionId(),
                session.provider(),
                session.authenticationMethod(),
                session.assuranceSource(),
                session.username(),
                previousUsername
        ));
    }

    private boolean removePending(UUID platformPlayerId, UUID requestId) {
        if (requestId != null && pendingJoins.remove(platformPlayerId, requestId)) {
            pendingJoinCapacity.release();
            return true;
        }
        return false;
    }

    private boolean removePending(UUID platformPlayerId) {
        UUID requestId = pendingJoins.get(platformPlayerId);
        return removePending(platformPlayerId, requestId);
    }

    private static Throwable unwrap(Throwable failure) {
        Throwable cause = failure;
        while ((cause instanceof java.util.concurrent.CompletionException
                || cause instanceof java.util.concurrent.ExecutionException)
                && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }
}
