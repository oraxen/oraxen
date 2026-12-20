package io.th0rgal.oraxen.pack.dispatch;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.configs.MessageStyle;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.SchedulerUtil;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.resource.ResourcePackCallback;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public abstract class PackSender implements Listener {

    private static final long DEFAULT_PRE_JOIN_TIMEOUT_MILLIS = 30_000L;
    private static final Pattern DURATION_PATTERN = Pattern.compile("^([0-9]+(?:\\.[0-9]+)?)\\s*(ms|s|m|ticks?|t)?$", Pattern.CASE_INSENSITIVE);
    private static final ConcurrentHashMap<UUID, UUID> lastSentPackIds = new ConcurrentHashMap<>();
    private static final DurationSetting preJoinTimeout = new DurationSetting(Settings.SEND_PACK_TIMEOUT, DEFAULT_PRE_JOIN_TIMEOUT_MILLIS);
    private static final DurationSetting sendDelay = new DurationSetting(Settings.SEND_PACK_DELAY, 0L);

    private static final Object dispatchNormalizationLock = new Object();
    private static volatile boolean dispatchModeNormalized = false;

    private Listener preJoinListener;
    private boolean registered;

    /**
     * Selects the pack to send to a client.
     *
     * @param protocolVersion Supplies the client's protocol version, or null when it is unknown
     * @param target Player name or id used in log messages
     * @return The validated pack, or null when no pack can be sent
     */
    @Nullable
    protected abstract SendablePack selectPack(Supplier<Integer> protocolVersion, String target);

    /** Returns the sender of the active pack mode, or null before the pack is uploaded. */
    @Nullable
    public static PackSender active() {
        var multiVersionManager = OraxenPlugin.get().getMultiVersionUploadManager();
        if (multiVersionManager != null) return multiVersionManager.getPackSender();
        var uploadManager = OraxenPlugin.get().getUploadManager();
        return uploadManager != null ? uploadManager.getSender() : null;
    }

    public void register() {
        if (registered) return;
        registered = true;
        Bukkit.getPluginManager().registerEvents(this, OraxenPlugin.get());
        if (preJoinListener == null && isPreJoinDispatchActive()) {
            preJoinListener = new PaperPreJoinPackSender(this);
            Bukkit.getPluginManager().registerEvents(preJoinListener, OraxenPlugin.get());
        }
    }

    public void unregister() {
        registered = false;
        HandlerList.unregisterAll(this);
        if (preJoinListener != null) {
            HandlerList.unregisterAll(preJoinListener);
            preJoinListener = null;
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPlayerConnect(PlayerJoinEvent event) {
        // Pre-join dispatch already sent the pack. When pre-join is configured but unsupported, send on join instead.
        if (!isAnyDispatchEnabled() || isPreJoinDispatchActive()) return;

        Player player = event.getPlayer();
        long delay = getSendDelayTicks();
        if (delay <= 0) sendPack(player);
        else SchedulerUtil.runForEntityLater(player, delay, () -> sendPack(player), null);
    }

    /** Sends the pack to a joined player unless pack.dispatch.exclude excludes their client. */
    public void sendPack(Player player) {
        if (!PackDispatchFilter.canSendPack(player)) return;
        SendablePack pack = selectPack(() -> PlayerVersionDetector.getPlayerProtocolVersion(player), player.getName());
        if (pack == null) return;

        // The Adventure ResourcePackRequest API (and its MonkeyBars helper) is only available on the
        // Adventure version bundled with 1.20.3+. On older servers (e.g. 1.20.1), use Paper's
        // component-based setResourcePack API instead.
        if (VersionUtil.atOrAbove("1.20.3")) {
            sendResourcePack(player, player.getUniqueId(), pack.id(), createResourcePackRequest(pack, null));
        } else {
            lastSentPackIds.compute(player.getUniqueId(), (id, previousPackId) -> {
                player.setResourcePack(pack.uri().toString(), pack.sha1(), prompt(), Settings.SEND_PACK_MANDATORY.toBool());
                return pack.id();
            });
        }
    }

    /**
     * Sends the pack to a pre-join configuration connection unless pack.dispatch.exclude excludes its client.
     *
     * @param connection Paper configuration connection
     * @param audience Audience of the connection
     * @param playerId Id of the connecting player, or null when unknown
     * @param callback Callback for pack status updates, or null
     * @return Whether a pack was sent
     */
    public boolean sendPack(Object connection, Audience audience, @Nullable UUID playerId,
                            @Nullable ResourcePackCallback callback) {
        if (!PackDispatchFilter.canSendPackForConnection(connection)) return false;
        String target = playerId != null ? playerId.toString() : "pre-join connection";
        SendablePack pack = selectPack(() -> PackDispatchFilter.resolveProtocolVersion(connection), target);
        if (pack == null) return false;

        sendResourcePack(audience, playerId, pack.id(), createResourcePackRequest(pack, callback));
        return true;
    }

    /** Sends a prepared request after removing this player's previous Oraxen pack, if present. */
    public static void sendResourcePack(Audience audience, UUID playerId, UUID packId, ResourcePackRequest request) {
        if (playerId == null) {
            audience.sendResourcePacks(request);
            return;
        }

        lastSentPackIds.compute(playerId, (id, previousPackId) -> {
            if (previousPackId != null && !previousPackId.equals(packId)) {
                // The new pack has a content-derived UUID. Remove Oraxen's previous pack first,
                // or its translations remain active alongside keys omitted from the new pack.
                audience.removeResourcePacks(previousPackId);
            }

            audience.sendResourcePacks(request);
            return packId;
        });
    }

    public static void forgetPack(UUID playerId) {
        if (playerId != null) lastSentPackIds.remove(playerId);
    }

    /**
     * Whether a status event is about the pack Oraxen last sent to the player.
     * Servers before 1.20.3 do not report pack ids, so every status counts there.
     */
    public static boolean isOraxenPackStatus(PlayerResourcePackStatusEvent event) {
        return !VersionUtil.atOrAbove("1.20.3")
                || event.getID().equals(lastSentPackIds.get(event.getPlayer().getUniqueId()));
    }

    private static Component prompt() {
        String prompt = Settings.SEND_PACK_PROMPT.toString();
        String path = Settings.SEND_PACK_PROMPT.getPath();
        boolean currentDefault = OraxenPlugin.get().getConfigsManager().isDefaultSetting(path, prompt);
        boolean legacyDefault = !currentDefault
                && OraxenPlugin.get().getConfigsManager().isDefaultSetting(path, prompt + ".");
        if (!currentDefault && !legacyDefault) return AdventureUtils.MINI_MESSAGE.deserialize(prompt);
        String content = legacyDefault ? prompt + "." : prompt;
        return MessageStyle.parse(content.replace("<#fa4943>", "<info>"));
    }

    private static ResourcePackRequest createResourcePackRequest(SendablePack pack, @Nullable ResourcePackCallback callback) {
        ResourcePackRequest.Builder request = ResourcePackRequest.resourcePackRequest()
                .required(Settings.SEND_PACK_MANDATORY.toBool())
                .replace(false)
                .prompt(prompt())
                .packs(ResourcePackInfo.resourcePackInfo(pack.id(), pack.uri(), pack.hash()));
        if (callback != null) request.callback(callback);
        return request.build();
    }

    public static boolean isSendPreJoinConfigured() {
        normalizeDispatchModeForServerSupport();
        return isDispatchSendEnabled() && getDispatchMode() == DispatchMode.PRE_JOIN;
    }

    public static boolean isSendOnJoinConfigured() {
        normalizeDispatchModeForServerSupport();
        return isDispatchSendEnabled() && getDispatchMode() == DispatchMode.JOIN;
    }

    public static boolean isPreJoinDispatchActive() {
        return isSendPreJoinConfigured() && isPreJoinSupported();
    }

    public static boolean isAnyDispatchEnabled() {
        normalizeDispatchModeForServerSupport();
        return isDispatchSendEnabled();
    }

    public static long getPreJoinTimeoutMillis() {
        return preJoinTimeout.millis();
    }

    /** Delay before sending the pack on join, in ticks. Plain numbers are seconds. */
    public static long getSendDelayTicks() {
        return sendDelay.millis() / 50L;
    }

    private static long parseDuration(Settings setting, Object value, long fallbackMillis) {
        if (value == null) return fallbackMillis;

        if (value instanceof Number number) {
            return Math.max(0L, Math.round(number.doubleValue() * 1000D));
        }

        if (value instanceof String rawDuration) {
            Matcher matcher = DURATION_PATTERN.matcher(rawDuration.trim());
            if (matcher.matches()) {
                double amount = Double.parseDouble(matcher.group(1));
                String unit = matcher.group(2) != null ? matcher.group(2).toLowerCase(Locale.ROOT) : "s";
                double multiplier = switch (unit) {
                    case "ms" -> 1D;
                    case "m" -> 60_000D;
                    case "tick", "ticks", "t" -> 50D;
                    default -> 1_000D;
                };
                return Math.max(0L, Math.round(amount * multiplier));
            }
        }

        Logs.logWarning("Invalid <blue>" + setting.getPath() + "</blue> '<blue>" + value + "</blue>'. Falling back to <blue>" + fallbackMillis / 1000L + "</blue>s.");
        return fallbackMillis;
    }

    /** Parses a duration setting once per distinct config value. */
    private static final class DurationSetting {
        private final Settings setting;
        private final long fallbackMillis;
        private volatile CachedDuration cached;

        private DurationSetting(Settings setting, long fallbackMillis) {
            this.setting = setting;
            this.fallbackMillis = fallbackMillis;
        }

        private long millis() {
            Object value = setting.getValue();
            CachedDuration current = cached;
            if (current != null && Objects.equals(current.source(), value)) return current.millis();

            long millis = parseDuration(setting, value, fallbackMillis);
            cached = new CachedDuration(value, millis);
            return millis;
        }
    }

    private record CachedDuration(Object source, long millis) {}

    private static boolean isDispatchSendEnabled() {
        Object send = Settings.SEND_PACK.getValue();
        return send instanceof Boolean bool && bool;
    }

    private static DispatchMode getDispatchMode() {
        Object value = Settings.SEND_PACK_MODE.getValue();
        if (!(value instanceof String mode)) return DispatchMode.JOIN;

        return switch (mode.trim().toUpperCase(Locale.ROOT).replace('_', '-')) {
            case "PRE-JOIN", "PREJOIN" -> DispatchMode.PRE_JOIN;
            case "JOIN" -> DispatchMode.JOIN;
            default -> {
                Logs.logWarning("Invalid pack.dispatch.mode '<blue>" + mode + "</blue>'. Falling back to JOIN.");
                yield DispatchMode.JOIN;
            }
        };
    }

    private static boolean isPreJoinSupported() {
        return isPreJoinSupported(VersionUtil.atOrAbove("1.21.7"));
    }

    static boolean isPreJoinSupported(boolean isAtLeast1_21_7) {
        return isAtLeast1_21_7;
    }

    private static void normalizeDispatchModeForServerSupport() {
        if (dispatchModeNormalized) return;

        synchronized (dispatchNormalizationLock) {
            if (dispatchModeNormalized) return;

            if (isDispatchSendEnabled() && getDispatchMode() == DispatchMode.PRE_JOIN && !isPreJoinSupported()) {
                Logs.logInfo("pack.dispatch.mode is set to PRE-JOIN, but pre-join dispatch is not available on this server. Falling back to JOIN.");
            }

            dispatchModeNormalized = true;
        }
    }

    /**
     * Resets the dispatch mode normalization flag so it is re-evaluated on next access.
     * Should be called on plugin reload to pick up changed settings.
     */
    public static void resetDispatchNormalization() {
        dispatchModeNormalized = false;
    }

    private enum DispatchMode {
        JOIN,
        PRE_JOIN
    }

}
