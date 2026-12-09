package io.th0rgal.oraxen.pack.dispatch;

import io.papermc.paper.event.connection.configuration.PlayerConnectionInitialConfigureEvent;
import io.th0rgal.oraxen.nms.NMSHandlers;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.identity.Identity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

final class PaperPreJoinPackSender implements Listener {

    private final PackSender packSender;

    PaperPreJoinPackSender(PackSender packSender) {
        this.packSender = packSender;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPlayerConfigure(PlayerConnectionInitialConfigureEvent event) {
        // The shared listener owns callback-aware pre-join dispatch when available.
        // Keep this listener only as a fallback for servers where guarded NMS setup failed.
        if (NMSHandlers.hasPackDispatchListener()) return;
        if (!PackSender.isPreJoinDispatchActive()) return;

        Audience audience = event.getConnection().getAudience();
        packSender.sendPack(event.getConnection(), audience, audience.get(Identity.UUID).orElse(null), null);
    }
}
