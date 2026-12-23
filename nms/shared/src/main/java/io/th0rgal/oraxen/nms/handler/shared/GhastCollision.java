package io.th0rgal.oraxen.nms.handler.shared;

import io.th0rgal.oraxen.utils.logs.Logs;
import net.minecraft.network.syncher.EntityDataAccessor;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.Entity;

import java.lang.reflect.Field;

final class GhastCollision {

    private static final Class<?> ghastClass = resolveGhastClass();
    private static final Field stillTimeout = field("serverStillTimeout");
    private static final EntityDataAccessor<Boolean> staysStill = stillFlag();

    private GhastCollision() {}

    static boolean keepStationary(Entity entity) {
        if (ghastClass == null || stillTimeout == null || staysStill == null) return false;
        net.minecraft.world.entity.Entity handle = ((CraftEntity) entity).getHandle();
        if (!ghastClass.isInstance(handle)) return false;
        try {
            // Vanilla refreshes the timer when a player stands on top, then counts it back down.
            // Keep it active and synchronize the flag that the client uses for collision.
            stillTimeout.setInt(handle, 20);
            handle.getEntityData().set(staysStill, true);
            return true;
        } catch (IllegalAccessException exception) {
            Logs.logError("Could not keep a furniture ghast stationary");
            Logs.debug(exception);
            return false;
        }
    }

    private static Class<?> resolveGhastClass() {
        // 1.21.11 moved HappyGhast into the animal.happyghast subpackage.
        try {
            return Class.forName("net.minecraft.world.entity.animal.happyghast.HappyGhast");
        } catch (ClassNotFoundException ignored) {
            try {
                return Class.forName("net.minecraft.world.entity.animal.HappyGhast");
            } catch (ClassNotFoundException exception) {
                Logs.logError("Could not resolve Happy Ghast entity class");
                Logs.debug(exception);
                return null;
            }
        }
    }

    private static Field field(String name) {
        if (ghastClass == null) return null;
        try {
            Field field = ghastClass.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException exception) {
            Logs.logError("Could not access Happy Ghast collision state");
            Logs.debug(exception);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static EntityDataAccessor<Boolean> stillFlag() {
        Field field = field("STAYS_STILL");
        if (field == null) return null;
        try {
            return (EntityDataAccessor<Boolean>) field.get(null);
        } catch (IllegalAccessException exception) {
            Logs.logError("Could not access the Happy Ghast stationary flag");
            Logs.debug(exception);
            return null;
        }
    }
}
