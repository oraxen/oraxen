package io.th0rgal.oraxen.utils;

import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

public class VectorUtils {

    private VectorUtils() {}

    public static double[] parseCoordinates(String value) {
        if (value == null) return null;
        String[] parts = value.split(",", -1);
        if (parts.length != 3) return null;
        try {
            double x = Double.parseDouble(parts[0]);
            double y = Double.parseDouble(parts[1]);
            double z = Double.parseDouble(parts[2]);
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
            return new double[]{x, y, z};
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @Nullable
    public static Vector readConfigVector(ConfigurationSection section, String key, boolean allowUniformScale) {
        Object value = section.get(key);
        if (value == null) return null;

        if (value instanceof String string) {
            double[] coordinates = parseCoordinates(string);
            if (coordinates != null && Float.isFinite((float) coordinates[0])
                    && Float.isFinite((float) coordinates[1]) && Float.isFinite((float) coordinates[2]))
                return new Vector(coordinates[0], coordinates[1], coordinates[2]);
        } else if (allowUniformScale && value instanceof Number number && Float.isFinite(number.floatValue())) {
            double scale = number.doubleValue();
            return new Vector(scale, scale, scale);
        }

        String path = section.getCurrentPath();
        if (path == null || path.isEmpty()) path = key;
        else path += "." + key;
        Logs.logWarning("The furniture vector at <blue>" + path + "</blue> is invalid. Expected X,Y,Z" + (allowUniformScale ? " or a number for uniform scale" : "") + ". Using the default.");
        return null;
    }

    public static void rotateAroundAxisX(Vector v, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double y = v.getY() * cos - v.getZ() * sin;
        double z = v.getY() * sin + v.getZ() * cos;
        v.setY(y).setZ(z);
    }

    public static void rotateAroundAxisY(Vector v, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double x = v.getX() * cos + v.getZ() * sin;
        double z = v.getX() * -sin + v.getZ() * cos;
        v.setX(x).setZ(z);
    }

}
