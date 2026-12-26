package io.th0rgal.oraxen.mechanics.provided.misc.music_disc;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.mechanics.ConfigProperty;
import io.th0rgal.oraxen.mechanics.Mechanic;
import io.th0rgal.oraxen.mechanics.MechanicFactory;
import io.th0rgal.oraxen.mechanics.MechanicInfo;
import io.th0rgal.oraxen.mechanics.MechanicsManager;
import io.th0rgal.oraxen.mechanics.PropertyType;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.configuration.ConfigurationSection;

@Deprecated(forRemoval = true, since = "1.21")
@MechanicInfo(
        category = "misc",
        description = "Custom music disc with custom sounds (deprecated on 1.21+, use jukeboxPlayable component)"
)
public class MusicDiscMechanicFactory extends MechanicFactory {

    @ConfigProperty(type = PropertyType.STRING, description = "Sound resource location for the music")
    public static final String PROP_SONG = "song";

    public MusicDiscMechanicFactory(ConfigurationSection section) {
        super(section);
        MechanicsManager.registerListeners(OraxenPlugin.get(), getMechanicID(), new MusicDiscListener(this));
    }

    @Override
    public Mechanic parse(ConfigurationSection section) {
        Mechanic mechanic = new MusicDiscMechanic(this, section);
        if (VersionUtil.atOrAbove("1.21")) {
            Logs.logWarning("The item <blue>" + mechanic.getItemID() + "</blue> uses the deprecated music disc mechanic.");
            Logs.logWarning("Use the new `jukeboxPlayable` property on 1.21+ servers.");
            Logs.logWarning("This mechanic requires a datapack, which Oraxen does not currently handle.");
        }
        addToImplemented(mechanic);
        return mechanic;
    }
}
