package io.th0rgal.oraxen.studio;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.api.events.OraxenPackGeneratedEvent;
import io.th0rgal.oraxen.commands.ReloadCommand;
import io.th0rgal.oraxen.configs.MessageStyle;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.studio.StudioApiClient.FileEntry;
import io.th0rgal.oraxen.studio.StudioApiClient.StudioApiException;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.SchedulerUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Oraxen Studio pairing and live sync over the Studio server API v1.
 * <p>
 * Files move directly between this server and Studio storage through signed URLs,
 * and only files whose SHA-256 differs are transferred. Realtime messages are
 * treated as hints only: before pulling or pushing, the service re-reads its
 * connection state over authenticated HTTP, so a forged broadcast cannot trigger
 * a push. Pushes send the hashes of the last sync so Studio can refuse to
 * overwrite files that were edited in Studio in the meantime.
 */
public class StudioSyncService {

    private static final int DOWNLOAD_BATCH = 500;
    private static final int TRANSFER_THREADS = 4;

    private final OraxenPlugin plugin;
    private final AtomicBoolean syncInProgress = new AtomicBoolean(false);
    private final AtomicBoolean checkScheduled = new AtomicBoolean(false);
    // A realtime hint arrived while a sync was running; check again once it finishes.
    private final AtomicBoolean recheckNeeded = new AtomicBoolean(false);
    // Bumped by start()/stop(): work started for an older generation must not install a socket.
    private final AtomicInteger generation = new AtomicInteger();
    // Bumped whenever pairing starts or stops so an in-flight poll from a previous code is ignored.
    private final AtomicInteger pairingGeneration = new AtomicInteger();
    private volatile boolean initialSyncHintShown = false;
    private StudioApiClient client;
    private volatile StudioWebSocketClient activeSocket;
    private volatile SchedulerUtil.ScheduledTask pairingPollTask;
    private volatile String connectedWorkspaceId = "";
    private volatile String connectedWorkspaceName = "";
    private volatile Map<String, FileEntry> pendingWriteBack;
    private volatile long pendingWriteBackDeadlineMillis;

    public StudioSyncService(OraxenPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(new PackGeneratedListener(), plugin);
    }

    public void start() {
        stop();
        if (getSecret().isEmpty() || !isAutoSyncEnabled()) return;
        int gen = generation.get();
        SchedulerUtil.runTaskAsync(plugin, () -> connectWorkspaceSocket(gen, 0));
    }

    public void stop() {
        generation.incrementAndGet();
        cancelPairingWatcher();
        StudioWebSocketClient ws = activeSocket;
        activeSocket = null;
        if (ws != null) ws.close();
    }

    /** Called when the plugin is disabled; unlike stop(), also releases the HTTP client. */
    public void shutdown() {
        stop();
        synchronized (this) {
            if (client != null) client.close();
            client = null;
        }
    }

    private int cancelPairingWatcher() {
        int pairGen = pairingGeneration.incrementAndGet();
        SchedulerUtil.ScheduledTask task = pairingPollTask;
        pairingPollTask = null;
        if (task != null) {
            task.cancel();
        }
        return pairGen;
    }

    public String getStudioBaseUrl() {
        Object val = Settings.STUDIO_URL.getValue();
        return StudioBundleUtils.normalizeStudioUrl(val == null ? "" : val.toString());
    }

    public String getSecret() {
        Object val = Settings.STUDIO_SECRET.getValue();
        return val == null ? "" : val.toString().trim();
    }

    public boolean isAutoSyncEnabled() {
        Object val = Settings.STUDIO_AUTO_SYNC.getValue();
        return val == null || Boolean.parseBoolean(val.toString());
    }

    public boolean isWebSocketConnected() {
        StudioWebSocketClient ws = activeSocket;
        return ws != null && ws.isConnected();
    }

    public String getConnectedWorkspaceId() {
        return connectedWorkspaceId;
    }

    public String getConnectedWorkspaceName() {
        return connectedWorkspaceName;
    }

    public int getLastSyncedRevision() {
        if (connectedWorkspaceId.isEmpty()) return 0;
        return StudioSyncState.load(dataFolder(), connectedWorkspaceId).rev();
    }

    /** One HTTP client per service, recreated if the Studio URL changes and closed in shutdown(). */
    private synchronized StudioApiClient api() {
        String url = getStudioBaseUrl();
        if (client == null || !client.baseUrl().equals(url)) {
            if (client != null) client.close();
            client = new StudioApiClient(url);
        }
        return client;
    }

    /** Ends a pull or push; runs a check that was requested while it was running. */
    private void finishSync() {
        finishSync(syncInProgress, recheckNeeded, this::scheduleCheck);
    }

    static void finishSync(AtomicBoolean syncInProgress, AtomicBoolean recheckNeeded, Runnable onRecheck) {
        syncInProgress.set(false);
        if (recheckNeeded.getAndSet(false)) onRecheck.run();
    }

    /** If a sync is running, defers a recheck to run once it finishes. */
    private boolean deferIfSyncInProgress() {
        return deferIfSyncInProgress(syncInProgress::get, recheckNeeded, this::scheduleCheck);
    }

    static boolean deferIfSyncInProgress(java.util.function.BooleanSupplier isSyncInProgress,
                                         AtomicBoolean recheckNeeded, Runnable onRecheck) {
        if (!isSyncInProgress.getAsBoolean()) return false;
        recheckNeeded.set(true);
        if (!isSyncInProgress.getAsBoolean() && recheckNeeded.compareAndSet(true, false)) {
            onRecheck.run();
        }
        return true;
    }

    private boolean tryBeginSync() {
        return tryBeginSync(syncInProgress, recheckNeeded, this::scheduleCheck);
    }

    static boolean tryBeginSync(AtomicBoolean syncInProgress, AtomicBoolean recheckNeeded, Runnable onRecheck) {
        while (true) {
            if (syncInProgress.compareAndSet(false, true)) {
                return true;
            }
            if (deferIfSyncInProgress(syncInProgress::get, recheckNeeded, onRecheck)) {
                return false;
            }
        }
    }

    static boolean tryCompletePairing(int pairGen, AtomicInteger pairingGeneration, AtomicBoolean completed) {
        return pairGen == pairingGeneration.get()
                && completed.compareAndSet(false, true)
                && pairGen == pairingGeneration.get();
    }

    static boolean shouldDeferWriteBack(boolean generationInProgress, long nowMillis, long deadlineMillis) {
        return generationInProgress && nowMillis < deadlineMillis;
    }

    @FunctionalInterface
    interface ManifestLoader {
        StudioApiClient.Manifest load() throws IOException, InterruptedException;
    }

    static boolean completePushSyncState(StudioSyncState state, Path dataFolder, String workspaceId, int committedRev,
                                         Map<String, FileEntry> local, boolean force,
                                         ManifestLoader manifestLoader) throws IOException, InterruptedException {
        // Record the uploaded base immediately so a retry does not treat our own
        // uploads as conflicts, but keep the previous revision until any Studio-only
        // files preserved by a non-forced push have been reconciled via pullFromStudio.
        Map<String, String> pushedHashes = StudioFileSync.hashes(local);
        state.recordSync(workspaceId, state.rev(), pushedHashes);
        state.save(dataFolder);

        boolean pullAfter = !force && manifestLoader.load().files().keySet().stream()
                .anyMatch(path -> StudioBundleUtils.isTrackableRelativePath(path) && !local.containsKey(path));
        if (!pullAfter) {
            state.recordSync(workspaceId, committedRev, pushedHashes);
            state.save(dataFolder);
        }
        return pullAfter;
    }

    private Path dataFolder() {
        return plugin.getDataFolder().toPath();
    }

    /** Fails with a clear message if this Studio deployment does not speak API v1. */
    private void ensureApiSupported(StudioApiClient api) throws IOException, InterruptedException {
        List<Integer> versions;
        try {
            versions = api.supportedVersions();
        } catch (StudioApiException e) {
            if (e.status() != 404) throw e; // outage or server error: not a version problem
            throw new UnsupportedStudioException("Oraxen Studio at " + api.baseUrl()
                    + " does not support this version of Oraxen yet (no API v" + StudioApiClient.API_VERSION + ")");
        }
        if (!versions.contains(StudioApiClient.API_VERSION)) {
            throw new UnsupportedStudioException("Oraxen Studio no longer supports API v" + StudioApiClient.API_VERSION
                    + " (supported: " + versions + "). Please update Oraxen.");
        }
    }

    private static final class UnsupportedStudioException extends IOException {
        UnsupportedStudioException(String message) {
            super(message);
        }
    }

    // ---------------------------------------------------------------- live sync

    private void connectWorkspaceSocket(int gen, int attempt) {
        String secret = getSecret();
        if (secret.isEmpty() || gen != generation.get()) return;
        try {
            StudioApiClient api = api();
            ensureApiSupported(api);
            StudioApiClient.Connection connection = api.connection(secret);
            if (gen != generation.get()) return; // stopped or restarted meanwhile
            connectedWorkspaceId = connection.workspaceId();
            connectedWorkspaceName = connection.workspaceName();

            StudioWebSocketClient old = activeSocket;
            if (old != null) old.close();
            StudioWebSocketClient wsClient = new StudioWebSocketClient(
                    connection.realtimeUrl(),
                    connection.channel(),
                    (event, payload) -> scheduleCheck(),
                    () -> {
                        Logs.logSuccess("Connected to Oraxen Studio live sync (<blue>" + connection.channel() + "</blue>)");
                        // Catch up on anything that happened while we were offline.
                        scheduleCheck();
                    });
            synchronized (this) {
                if (gen != generation.get()) {
                    wsClient.close();
                    return;
                }
                activeSocket = wsClient;
            }
            wsClient.start();
        } catch (UnsupportedStudioException e) {
            Logs.logWarning(e.getMessage());
        } catch (StudioApiException e) {
            if (e.status() == 401 || e.status() == 403) {
                Logs.logWarning("Oraxen Studio live sync is off because <blue>" + e.getMessage() + "</blue>.");
            } else {
                retryConnect(gen, attempt, e.getMessage());
            }
        } catch (Exception e) {
            retryConnect(gen, attempt, e.getMessage());
        }
    }

    /** Studio may be briefly unreachable (deploys, outages): retry with backoff up to 10 minutes apart. */
    private void retryConnect(int gen, int attempt, String reason) {
        long delaySeconds = Math.min(600, 15L << Math.min(attempt, 6));
        Logs.logWarning("Could not reach Oraxen Studio because <blue>" + reason + "</blue>. Retrying in <blue>" + delaySeconds + "</blue>s.");
        SchedulerUtil.runTaskLaterAsync(plugin, delaySeconds * 20L, () -> connectWorkspaceSocket(gen, attempt + 1));
    }

    /** Coalesces bursts of realtime hints into one authenticated state check. */
    private void scheduleCheck() {
        if (!checkScheduled.compareAndSet(false, true)) return;
        SchedulerUtil.runTaskLaterAsync(plugin, 20L, () -> {
            checkScheduled.set(false);
            checkForChanges();
        });
    }

    private void checkForChanges() {
        String secret = getSecret();
        if (secret.isEmpty() || deferIfSyncInProgress()) return;
        try {
            StudioApiClient.Connection connection = api().connection(secret);
            StudioSyncState state = StudioSyncState.load(dataFolder(), connection.workspaceId());
            if (connection.pushRequestedAt() != null) {
                Logs.logInfo("Oraxen Studio requested the server files. Pushing them now.");
                pushToStudio(Bukkit.getConsoleSender(), true);
            } else if (state.base() == null) {
                // Never synced with this workspace (just paired, or upgraded from an older
                // Oraxen): replacing local files automatically could destroy the admin's work.
                if (!initialSyncHintShown) {
                    initialSyncHintShown = true;
                    Logs.logWarning("Oraxen Studio is connected but not synced yet. Run /oraxen studio push to upload "
                            + "the server files, or /oraxen studio pull to download the workspace.");
                }
            } else if (connection.rev() != state.rev()) {
                Logs.logInfo("Oraxen Studio revision #<blue>" + connection.rev() + "</blue> is available. Pulling the changes now.");
                pullFromStudio(Bukkit.getConsoleSender());
            }
        } catch (StudioApiException e) {
            Logs.logWarning("Oraxen Studio synchronization failed because <blue>" + e.getMessage() + "</blue>.");
        } catch (Exception e) {
            Logs.logWarning("Could not check Oraxen Studio for changes because <blue>" + e.getMessage() + "</blue>");
        }
    }

    // ------------------------------------------------------------------ pairing

    public void initiatePairing(@Nullable CommandSender sender) {
        int pairGen = cancelPairingWatcher();
        SchedulerUtil.runTaskAsync(plugin, () -> {
            try {
                StudioApiClient api = api();
                ensureApiSupported(api);
                String serverName = Bukkit.getServer().getName();
                StudioApiClient.Pairing pairing = api.startPairing(
                        serverName != null ? serverName : "Oraxen Server", plugin.getPluginMeta().getVersion());
                if (pairGen != pairingGeneration.get()) {
                    return;
                }

                Logs.logInfo("The Oraxen Studio pairing code is <blue>" + pairing.code() + "</blue>. Connect at <blue>" + pairing.connectUrl() + "</blue>.");
                sendMessage(sender,
                        "<prefix><info>Open Oraxen Studio in your browser to connect this server. "
                                + "<click:open_url:'" + pairing.connectUrl() + "'><hover:show_text:'<accent>Open Oraxen Studio in your browser'>"
                                + "<accent><underlined>" + pairing.connectUrl() + "</underlined></accent></hover></click> "
                                + "The pairing code is <accent>" + pairing.code() + "</accent>.");
                watchForPairingCompletion(api, pairing, sender, pairGen);
            } catch (Exception e) {
                if (pairGen == pairingGeneration.get()) {
                    sendExceptionMessage(sender, "Failed to start Studio pairing", e);
                }
            }
        });
    }

    private void watchForPairingCompletion(StudioApiClient api, StudioApiClient.Pairing pairing,
                                           @Nullable CommandSender sender, int pairGen) {
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicBoolean pollInFlight = new AtomicBoolean(false);
        long periodTicks = Math.max(1, pairing.pollIntervalSeconds()) * 20L;
        long deadline = System.currentTimeMillis() + 10 * 60 * 1000L;
        SchedulerUtil.ScheduledTask task = SchedulerUtil.runTaskTimerAsync(plugin, periodTicks, periodTicks, () -> {
            if (completed.get() || pairGen != pairingGeneration.get() || !pollInFlight.compareAndSet(false, true)) {
                return;
            }
            try {
                pollPairingOnce(api, pairing, sender, completed, pairGen, deadline);
            } finally {
                pollInFlight.set(false);
            }
        });
        if (pairGen != pairingGeneration.get()) {
            task.cancel();
            return;
        }
        pairingPollTask = task;
    }

    private void pollPairingOnce(StudioApiClient api, StudioApiClient.Pairing pairing, @Nullable CommandSender sender,
                                 AtomicBoolean completed, int pairGen, long deadline) {
        if (pairGen != pairingGeneration.get()) {
            return;
        }
        if (System.currentTimeMillis() > deadline) {
            if (tryCompletePairing(pairGen, pairingGeneration, completed)) {
                cancelPairingWatcher();
                sendMessage(sender, "<prefix><warning>The Studio pairing code expired. Run <accent>/oraxen studio connect</accent> again.");
            }
            return;
        }
        try {
            StudioApiClient.PairingResult result = api.pollPairing(pairing);
            if (result != null && tryCompletePairing(pairGen, pairingGeneration, completed)) {
                finishPairing(result, sender);
            }
        } catch (StudioApiException e) {
            if (e.status() == 404 && tryCompletePairing(pairGen, pairingGeneration, completed)) {
                cancelPairingWatcher();
                sendExceptionMessage(sender, "Studio pairing failed", e);
            }
        } catch (Exception e) {
            // Transient network error: keep polling until the code expires.
            if (Settings.DEBUG.toBool())
                Logs.logWarning("Failed to check the Oraxen Studio pairing status");
            Logs.debug(e);
        }
    }

    private void finishPairing(StudioApiClient.PairingResult result, @Nullable CommandSender sender) {
        cancelPairingWatcher();
        connectedWorkspaceId = result.workspaceId();
        connectedWorkspaceName = result.workspaceName();
        initialSyncHintShown = true; // the success message below already asks for push or pull
        SchedulerUtil.runTask(plugin, () -> {
            Settings.STUDIO_SECRET.setValue(result.token(), true);
            try {
                StudioSyncState.clear(dataFolder());
            } catch (IOException e) {
                Logs.debug(e);
            }
            sendMessage(sender,
                    "<prefix><success>The server is connected to the Oraxen Studio workspace <accent>"
                            + result.workspaceName() + "</accent>. Run <accent>/oraxen studio push</accent> "
                            + "to upload the server files, or <accent>/oraxen studio pull</accent> to download the workspace.");
            start();
        });
    }

    public void disconnect(@Nullable CommandSender sender) {
        String secret = getSecret();
        stop();
        connectedWorkspaceId = "";
        connectedWorkspaceName = "";
        Settings.STUDIO_SECRET.setValue("", true);
        try {
            StudioSyncState.clear(dataFolder());
        } catch (IOException e) {
            Logs.debug(e);
        }
        if (!secret.isEmpty()) {
            // Revoke the token in Studio too, so a leaked copy of settings.yml is useless.
            SchedulerUtil.runTaskAsync(plugin, () -> {
                try {
                    api().disconnect(secret);
                } catch (Exception e) {
                    Logs.debug(e);
                }
            });
        }
        sendMessage(sender, "<prefix><success>The server was disconnected from Oraxen Studio.");
    }

    // --------------------------------------------------------------------- push

    public void pushToStudio(@Nullable CommandSender sender) {
        pushToStudio(sender, false);
    }

    public void pushToStudio(@Nullable CommandSender sender, boolean force) {
        String secret = getSecret();
        if (secret.isEmpty()) {
            sendMessage(sender, "<prefix><error>The server is not connected to Oraxen Studio. Run <accent>/oraxen studio connect</accent> first.");
            return;
        }
        if (!tryBeginSync()) {
            sendMessage(sender, "<prefix><warning>A Studio sync operation is already in progress.");
            return;
        }
        sendMessage(sender, "<prefix><info>The Oraxen configuration and pack assets are being pushed to Oraxen Studio.");
        SchedulerUtil.runTaskAsync(plugin, () -> {
            String pushId = null;
            boolean pullAfter = false;
            StudioApiClient api = api();
            try {
                StudioApiClient.Connection connection = api.connection(secret);
                StudioSyncState state = StudioSyncState.load(dataFolder(), connection.workspaceId());
                List<String> unsupported = new ArrayList<>();
                Map<String, FileEntry> local = StudioFileSync.localManifest(dataFolder(), unsupported);
                if (!unsupported.isEmpty()) {
                    Logs.logWarning("Oraxen Studio skips <blue>" + unsupported.size() + "</blue> file(s) because their names contain %, ? or #. Affected files include <blue>" + String.join(", ", unsupported.subList(0, Math.min(5, unsupported.size()))) + "</blue>.");
                }

                StudioApiClient.PushPlan plan = api.beginPush(secret, local, state.base(), force);
                pushId = plan.pushId();
                runParallel(plan.uploads(), upload -> {
                    try {
                        api.upload(upload.url(), dataFolder().resolve(upload.path()), connection.storageApiKey());
                    } catch (IOException e) {
                        api.upload(upload.url(), dataFolder().resolve(upload.path()), connection.storageApiKey());
                    }
                });
                StudioApiClient.PushResult result = api.commitPush(secret, plan.pushId());
                pushId = null;

                pullAfter = completePushSyncState(state, dataFolder(), connection.workspaceId(), result.rev(),
                        local, force, () -> api.manifest(secret));
                sendMessage(sender, "<prefix><success>The push uploaded <accent>" + result.uploaded()
                        + "</accent> file(s) to Oraxen Studio. Revision <accent>#" + result.rev() + "</accent> has <accent>"
                        + plan.unchanged() + "</accent> unchanged file(s) and <accent>" + result.deleted() + "</accent> deletion(s).");
            } catch (StudioApiException e) {
                if ("conflict".equals(e.code())) {
                    sendMessage(sender, conflictMessage(e.details()));
                } else {
                    sendExceptionMessage(sender, "Studio push failed", e);
                }
            } catch (Exception e) {
                sendExceptionMessage(sender, "Failed to push to Oraxen Studio", e);
                Logs.debug(e);
            } finally {
                if (pushId != null) {
                    // Release the workspace lock instead of leaving it held until it expires.
                    try {
                        api.abortPush(secret, pushId);
                    } catch (Exception abortError) {
                        Logs.debug(abortError);
                    }
                }
                finishSync();
            }
            if (pullAfter) pullFromStudio(sender);
        });
    }

    private static String conflictMessage(JsonObject details) {
        List<String> paths = new ArrayList<>();
        JsonArray conflicts = details.has("conflicts") ? details.getAsJsonArray("conflicts") : new JsonArray();
        for (JsonElement c : conflicts) {
            if (paths.size() == 5) break;
            paths.add(c.getAsJsonObject().get("path").getAsString());
        }
        int count = details.has("conflict_count") ? details.get("conflict_count").getAsInt() : conflicts.size();
        return "<prefix><warning>The Studio push stopped because <accent>" + count + "</accent> file(s) changed in Studio since this "
                + "server last synced (<accent>" + String.join(", ", paths) + (count > paths.size() ? ", and more" : "") + "</accent>). "
                + "Run <accent>/oraxen studio pull</accent> first, or <accent>/oraxen studio push force</accent> "
                + "to overwrite Studio. Previous versions are kept in the Studio history.";
    }

    // --------------------------------------------------------------------- pull

    public void pullFromStudio(@Nullable CommandSender sender) {
        String secret = getSecret();
        if (secret.isEmpty()) {
            sendMessage(sender, "<prefix><error>The server is not connected to Oraxen Studio. Run <accent>/oraxen studio connect</accent> first.");
            return;
        }
        if (!tryBeginSync()) {
            sendMessage(sender, "<prefix><warning>A Studio sync operation is already in progress.");
            return;
        }
        sendMessage(sender, "<prefix><info>The latest changes are being pulled from Oraxen Studio.");
        SchedulerUtil.runTaskAsync(plugin, () -> {
            boolean reloadScheduled = false;
            try {
                StudioApiClient api = api();
                if (connectedWorkspaceId.isEmpty()) initialSyncHintShown = true;
                StudioApiClient.Connection connection = api.connection(secret);
                StudioSyncState state = StudioSyncState.load(dataFolder(), connection.workspaceId());
                StudioApiClient.Manifest remote = api.manifest(secret);
                Map<String, FileEntry> local = StudioFileSync.localManifest(dataFolder());
                StudioFileSync.PullPlan plan = StudioFileSync.planPull(remote.files(), local, state.base());

                Map<String, String> urls = new HashMap<>();
                List<String> downloads = plan.download();
                for (int i = 0; i < downloads.size(); i += DOWNLOAD_BATCH) {
                    urls.putAll(api.downloadUrls(secret, downloads.subList(i, Math.min(downloads.size(), i + DOWNLOAD_BATCH))));
                }
                List<String> changed = StudioFileSync.applyPull(dataFolder(), plan, remote.files(), (path, target) -> {
                    String url = urls.get(path);
                    if (url == null) throw new IOException("Studio did not provide a download for " + path);
                    api.download(url, target);
                });

                state.recordSync(connection.workspaceId(), remote.rev(), StudioFileSync.hashes(remote.files()));
                state.save(dataFolder());
                if (!plan.localChanges().isEmpty()) {
                    Logs.logWarning("Oraxen Studio replaced <blue>" + plan.localChanges().size() + "</blue> file(s) that were also edited on this server; the server versions are in plugins/Oraxen/.studio-backup/");
                }
                if (changed.isEmpty()) {
                    sendMessage(sender, "<prefix><success>Oraxen Studio is already up to date at revision <accent>#" + remote.rev() + "</accent>.");
                } else {
                    reloadScheduled = true;
                    scheduleReloadAfterPull(sender, changed.size(), remote.rev(), remote.files());
                }
            } catch (StudioApiException e) {
                sendExceptionMessage(sender, "Studio pull failed", e);
            } catch (Exception e) {
                sendExceptionMessage(sender, "Failed to pull from Oraxen Studio", e);
                Logs.debug(e);
            } finally {
                if (!reloadScheduled) finishSync();
            }
        });
    }

    private void scheduleReloadAfterPull(@Nullable CommandSender sender, int changedCount, int rev,
                                         Map<String, FileEntry> pulled) {
        SchedulerUtil.runTask(plugin, () -> {
            try {
                plugin.reloadConfigs();
                ReloadCommand.reloadRecipes(Bukkit.getConsoleSender());
                ReloadCommand.reloadHud(Bukkit.getConsoleSender());
                ReloadCommand.reloadPaintings(Bukkit.getConsoleSender());
                ReloadCommand.reloadDiscs(Bukkit.getConsoleSender());
                ReloadCommand.reloadItems(Bukkit.getConsoleSender());
                ReloadCommand.reloadPack(Bukkit.getConsoleSender());
                for (Player player : Bukkit.getOnlinePlayers()) {
                    SchedulerUtil.runForEntity(player,
                            () -> plugin.getFontManager().sendGlyphTabCompletion(player));
                }
                sendMessage(sender,
                        "<prefix><success><accent>" + changedCount
                                + "</accent> changed file(s) were synced from Oraxen Studio at revision <accent>#"
                                + rev + "</accent>, and the resource pack was refreshed.");
            } finally {
                finishSync();
            }
            scheduleWriteBack(pulled);
        });
    }

    /**
     * Pack generation rewrites pack/pack.mcmeta in several steps on a worker thread, so
     * the comparison waits for {@link OraxenPackGeneratedEvent} and for the pack worker
     * to finish writing (or a timeout, in case generation fails) before looking at the files.
     */
    private void scheduleWriteBack(Map<String, FileEntry> pulled) {
        if (!Settings.GENERATE.toBool()) {
            SchedulerUtil.runTaskAsync(plugin, () -> writeBackLoaderChanges(pulled));
            return;
        }
        long deadlineMillis = System.currentTimeMillis() + 60_000L;
        synchronized (this) {
            pendingWriteBack = pulled;
            pendingWriteBackDeadlineMillis = deadlineMillis;
        }
        SchedulerUtil.runTaskLaterAsync(plugin, 20L * 60, () -> runPendingWriteBack(pulled, false));
    }

    private boolean isPackGenerationInProgress() {
        var pack = plugin.getResourcePack();
        return pack != null && pack.isGenerationInProgress();
    }

    private void runPendingWriteBack(Map<String, FileEntry> expected, boolean waitWhileGenerating) {
        synchronized (this) {
            if (pendingWriteBack != expected) {
                return;
            }
            if (waitWhileGenerating && shouldDeferWriteBack(
                    isPackGenerationInProgress(), System.currentTimeMillis(), pendingWriteBackDeadlineMillis)) {
                SchedulerUtil.runTaskLaterAsync(plugin, 20L, () -> runPendingWriteBack(expected, true));
                return;
            }
            pendingWriteBack = null;
        }
        writeBackLoaderChanges(expected);
    }

    private final class PackGeneratedListener implements Listener {
        @EventHandler(priority = EventPriority.MONITOR)
        public void onPackGenerated(OraxenPackGeneratedEvent event) {
            Map<String, FileEntry> pulled = pendingWriteBack;
            // The event fires before the zip is written; poll until async writing finishes.
            if (pulled != null) {
                SchedulerUtil.runTaskLaterAsync(plugin, 20L, () -> runPendingWriteBack(pulled, true));
            }
        }
    }

    /**
     * Oraxen rewrites some configs while loading them (for example it stores the
     * characters it assigns to glyphs). Without sending those rewrites back, the next
     * pull would download the Studio version again and Oraxen would rewrite it again.
     * Pushing with the just-pulled hashes as base keeps a Studio edit made meanwhile
     * safe: it shows up as a conflict instead of being overwritten.
     */
    private void writeBackLoaderChanges(Map<String, FileEntry> pulled) {
        try {
            Map<String, FileEntry> local = StudioFileSync.localManifest(dataFolder());
            List<String> rewritten = new ArrayList<>();
            pulled.forEach((path, entry) -> {
                FileEntry now = local.get(path);
                if (now != null && !now.sha256().equalsIgnoreCase(entry.sha256())) rewritten.add(path);
            });
            if (rewritten.isEmpty()) return;
            Logs.logInfo("Oraxen updated <blue>" + rewritten.size() + "</blue> synced file(s) while loading them (<blue>" + String.join(", ", rewritten.subList(0, Math.min(3, rewritten.size()))) + "</blue>); sending them back to Oraxen Studio.");
            pushToStudio(null, false);
        } catch (IOException e) {
            Logs.debug(e);
        }
    }

    // ------------------------------------------------------------------ helpers

    @FunctionalInterface
    private interface Transfer<T> {
        void run(T item) throws IOException, InterruptedException;
    }

    private static <T> void runParallel(List<T> items, Transfer<T> transfer) throws IOException, InterruptedException {
        if (items.isEmpty()) return;
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(TRANSFER_THREADS, items.size()), r -> {
            Thread t = new Thread(r, "Oraxen-Studio-Transfer");
            t.setDaemon(true);
            return t;
        });
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (T item : items) {
                futures.add(pool.submit(() -> {
                    transfer.run(item);
                    return null;
                }));
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (java.util.concurrent.ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof IOException io) throw io;
                    if (cause instanceof InterruptedException ie) throw ie;
                    throw new IOException(cause);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private void sendExceptionMessage(@Nullable CommandSender sender, String message, Exception exception) {
        sendMessage(sender, "<prefix><error>" + message + ".");
        String detail = exception.getMessage();
        if (detail != null && !detail.isBlank())
            sendMessage(sender, "<error>" + AdventureUtils.MINI_MESSAGE_EMPTY.escapeTags(detail), false);
    }

    private void sendMessage(@Nullable CommandSender sender, String miniMessage) {
        sendMessage(sender, miniMessage, true);
    }

    private void sendMessage(@Nullable CommandSender sender, String miniMessage, boolean enforceCopy) {
        Runnable sendTask = () -> {
            var component = enforceCopy ? MessageStyle.parse(miniMessage) : MessageStyle.parseRaw(miniMessage);
            AdventureUtils.sendMessage(Bukkit.getConsoleSender(), component);
            if (sender != null && sender != Bukkit.getConsoleSender()) {
                AdventureUtils.sendMessage(sender, component);
            }
        };
        if (sender instanceof Player player) {
            SchedulerUtil.runForEntity(player, sendTask);
        } else if (SchedulerUtil.isGlobalThread()) {
            sendTask.run();
        } else {
            SchedulerUtil.runTask(plugin, sendTask);
        }
    }
}
