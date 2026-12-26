package io.th0rgal.oraxen.pack.dispatch;

import com.destroystokyo.paper.event.player.PlayerConnectionCloseEvent;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import io.papermc.paper.event.connection.configuration.PlayerConnectionReconfigureEvent;
import io.th0rgal.oraxen.pack.receive.PackReceiver;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class PackDispatchListener implements Listener {

    private final ConcurrentHashMap<UUID, CompletableFuture<Void>> futures = new ConcurrentHashMap<>();

    @EventHandler
    public void onInitialConfig(@NotNull AsyncPlayerConnectionConfigureEvent event) {
        if (!PackSender.isPreJoinDispatchActive() || !PackSender.isAnyDispatchEnabled()) return;

        UUID uuid = event.getConnection().getProfile().getId();
        if (uuid == null) return;

        try {
            CompletableFuture<Void> previous = futures.remove(uuid);
            if (previous != null) previous.complete(null);
        } catch (Exception ignored) {
        }

        CompletableFuture<Void> future = sendResourcePack(event.getConnection());
        if (future != null) {
            futures.put(uuid, future);
            try {
                future.get(PackSender.getPreJoinTimeoutMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                Logs.logWarning("Timed out while waiting for pre-join resource pack callback for <blue>" + uuid + "</blue>");
                future.cancel(true);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                Logs.logWarning("Interrupted while waiting for pre-join resource pack callback for <blue>" + uuid + "</blue>");
                future.cancel(true);
            } catch (ExecutionException e) {
                Logs.logWarning("Pre-join resource pack dispatch failed for <blue>" + uuid + "</blue> because <blue>" + e.getMessage() + "</blue>");
                future.cancel(true);
            } finally {
                futures.remove(uuid, future);
            }
        }
    }

    @EventHandler
    public void onReconfig(@NotNull PlayerConnectionReconfigureEvent event) {
        if (!PackSender.isPreJoinDispatchActive() || !PackSender.isAnyDispatchEnabled()) {
            event.getConnection().completeReconfiguration();
            return;
        }
        if (event.getConnection().getProfile().getId() == null) {
            event.getConnection().completeReconfiguration();
            return;
        }
        try {
            CompletableFuture<Void> future = sendResourcePack(event.getConnection());
            if (future == null) return;
            try {
                future.get(PackSender.getPreJoinTimeoutMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                Logs.logWarning("Timed out while waiting for reconfiguration pack callback");
                future.cancel(true);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                future.cancel(true);
            } catch (ExecutionException e) {
                Logs.logWarning("Reconfiguration pack dispatch failed because <blue>" + e.getMessage() + "</blue>");
                future.cancel(true);
            }
        } finally {
            event.getConnection().completeReconfiguration();
        }
    }

    @EventHandler
    public void onClose(@NotNull PlayerConnectionCloseEvent event) {
        PackSender.forgetPack(event.getPlayerUniqueId());
        try {
            CompletableFuture<Void> future = futures.remove(event.getPlayerUniqueId());
            if (future != null) future.complete(null);
        } catch (Exception ignored) {
        }
    }

    @Nullable
    private static CompletableFuture<Void> sendResourcePack(PlayerConfigurationConnection connection) {
        PackSender packSender = PackSender.active();
        UUID playerId = connection.getProfile().getId();
        if (packSender == null || playerId == null) return null;

        CompletableFuture<Void> future = new CompletableFuture<>();
        boolean sent = packSender.sendPack(connection, connection.getAudience(), playerId, (requestId, status, audience) -> {
            PackReceiver.handleAdventureStatus(playerId, status);
            if (!status.intermediate()) future.complete(null);
        });
        return sent ? future : null;
    }
}
