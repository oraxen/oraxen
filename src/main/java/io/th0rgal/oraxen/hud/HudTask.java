package io.th0rgal.oraxen.hud;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.EntityUtils;
import io.th0rgal.oraxen.utils.SchedulerUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

public class HudTask implements Runnable {

    private final HudManager manager = OraxenPlugin.get().getHudManager();
    private SchedulerUtil.ScheduledTask scheduledTask;

    public void start(long delay, long period) {
        scheduledTask = SchedulerUtil.runTaskTimer(delay, period, this);
    }

    public void cancel() {
        if (scheduledTask != null) {
            scheduledTask.cancel();
            scheduledTask = null;
        }
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            // Run player operations on the player's region thread for Folia compatibility
            SchedulerUtil.runForEntity(player, () -> {
                if (manager.getHudState(player)) updatePlayerHud(player);
            });
        }
    }

    private void updatePlayerHud(Player player) {
        Hud hud = manager.getActiveHud(player);
        if (hud == null) hud = manager.getDefaultEnabledHuds().stream().findFirst().orElse(null);

        if (hud == null) {
            if (Settings.DEBUG.toBool()) {
                Logs.logWarning("[HUD] No HUD found for player <blue>" + player.getName() + "</blue>");
            }
            return;
        }
        if (manager.getHudID(hud) == null) {
            if (Settings.DEBUG.toBool()) {
                Logs.logWarning("[HUD] HUD ID is null for player <blue>" + player.getName() + "</blue>");
            }
            return;
        }
        if (player.getGameMode() == GameMode.SPECTATOR && !hud.enableInSpectatorMode()) {
            return;
        }
        if (hud.disableWhilstInWater() && EntityUtils.isUnderWater(player)) {
            return;
        }
        if (!hud.hasPermission(player)) {
            if (Settings.DEBUG.toBool()) {
                Logs.logWarning("The player <blue>" + player.getName() + "</blue> does not have the permission <blue>" + hud.getPerm() + "</blue>.");
            }
            return;
        }

        manager.enableHud(player, hud);
    }
}
