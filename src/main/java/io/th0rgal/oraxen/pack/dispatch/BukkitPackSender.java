package io.th0rgal.oraxen.pack.dispatch;

import io.th0rgal.oraxen.pack.upload.hosts.HostingProvider;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** Sends the single uploaded pack to every client. */
public class BukkitPackSender extends PackSender {

    private final HostingProvider hostingProvider;

    public BukkitPackSender(HostingProvider hostingProvider) {
        this.hostingProvider = hostingProvider;
    }

    @Override
    @Nullable
    protected SendablePack selectPack(Supplier<Integer> protocolVersion, String target) {
        return SendablePack.of(hostingProvider.getPackUUID(), hostingProvider.getPackURL(),
                hostingProvider.getSHA1(), target);
    }
}
