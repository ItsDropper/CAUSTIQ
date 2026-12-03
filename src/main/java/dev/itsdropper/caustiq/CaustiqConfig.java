package dev.itsdropper.caustiq;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.Properties;
import java.util.TreeMap;

import dev.itsdropper.caustiq.shaderpack.ShaderPackFavorites;

/** Persistent, bounded local settings for Caustiq. */
public final class CaustiqConfig {
    public static final int MIN_COMPILE_BUDGET = CompileBudget.MIN;
    public static final int MAX_COMPILE_BUDGET = CompileBudget.MAX;
    private static final Path FILE = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("caustiq.properties");
    private static final CaustiqConfig INSTANCE = load();

    private boolean enabled;
    private int compileBudget = 1;
    private String selectedPackId = "";
    private String selectedOptionName = "";
    private final Map<String, String> options = new LinkedHashMap<>();
    private final Set<String> favoritePacks = new LinkedHashSet<>();

    private CaustiqConfig() { }
    public static CaustiqConfig get() { return INSTANCE; }

    public synchronized boolean enabled() { return enabled; }
    public synchronized int compileBudget() { return compileBudget; }
    public synchronized String selectedPackId() { return selectedPackId; }
    public synchronized String selectedOptionName() { return selectedOptionName; }

    public synchronized boolean isFavoritePack(String favoriteKey) {
        return favoritePacks.contains(favoriteKey);
    }

    public synchronized Set<String> favoritePackKeys() {
        return Set.copyOf(favoritePacks);
    }

    public synchronized int favoritePackCount() {
        return favoritePacks.size();
    }

    /** Removes favorites missing from the latest completed scan, rolling back on save failure. */
    public synchronized ShaderPackFavorites.PruneResult removeMissingFavoritePacks(Set<String> installedKeys) {
        try {
            return ShaderPackFavorites.removeMissing(favoritePacks, installedKeys, this::save);
        } catch (RuntimeException failure) {
            CaustiqClient.LOGGER.error("Unable to clean missing Caustiq shader-pack favorites", failure);
            return new ShaderPackFavorites.PruneResult(0, true);
        }
    }

    /** Toggles a saved pack favorite and rolls back the in-memory change if saving fails. */
    public synchronized ShaderPackFavorites.ToggleResult toggleFavoritePack(String favoriteKey) {
        try {
            return ShaderPackFavorites.toggle(favoritePacks, favoriteKey, this::save);
        } catch (RuntimeException failure) {
            CaustiqClient.LOGGER.error("Unable to update Caustiq shader-pack favorites", failure);
            return ShaderPackFavorites.ToggleResult.SAVE_FAILED;
        }
    }

    public synchronized String option(String packId, String name, String fallback) {
        return ShaderPackOptionOverrides.get(options, packId, name, fallback);
    }

    public synchronized Map<String, String> optionsForPack(String packId) {
        return ShaderPackOptionOverrides.forPack(options, packId);
    }

    public synchronized boolean hasOptionOverride(String packId, String name) {
        return ShaderPackOptionOverrides.contains(options, packId, name);
    }

    /** Removes one saved override, restoring it in memory if persistence fails. */
    public synchronized boolean resetOption(String packId, String name) {
        return ShaderPackOptionOverrides.reset(options, packId, name, this::save);
    }

    public synchronized void setEnabled(boolean value) {
        enabled = value;
        save();
    }

    public synchronized void setCompileBudget(int value) {
        compileBudget = Math.clamp(value, MIN_COMPILE_BUDGET, MAX_COMPILE_BUDGET);
        save();
    }

    public synchronized void selectPack(String packId) {
        selectedPackId = packId == null ? "" : packId;
        selectedOptionName = "";
        save();
    }

    public synchronized void selectOption(String optionName) {
        selectedOptionName = optionName != null
                && optionName.matches("[A-Za-z_][A-Za-z0-9_]{0,127}") ? optionName : "";
        save();
    }

    public synchronized void setOption(String packId, String name, String value) {
        ShaderPackOptionOverrides.set(options, packId, name, value);
        save();
    }

    private static CaustiqConfig load() {
        CaustiqConfig config = new CaustiqConfig();
        if (!Files.isRegularFile(FILE)) return config;
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(FILE)) {
            properties.load(input);
            config.enabled = Boolean.parseBoolean(properties.getProperty("enabled", "false"));
            config.compileBudget = Math.clamp(
                    Integer.parseInt(properties.getProperty("compileBudget", "1")),
                    MIN_COMPILE_BUDGET, MAX_COMPILE_BUDGET);
            config.selectedPackId = properties.getProperty("selectedPack", "");
            config.favoritePacks.addAll(ShaderPackFavorites.parse(properties.getProperty("favoritePacks", "")));
            if (config.selectedPackId.length() > 256) config.selectedPackId = "";
            config.selectedOptionName = properties.getProperty("selectedOption", "");
            if (!config.selectedOptionName.matches("[A-Za-z_][A-Za-z0-9_]{0,127}")) {
                config.selectedOptionName = "";
            }
            for (String key : properties.stringPropertyNames()) {
                if (key.startsWith("option.") && key.length() <= 300) {
                    String value = properties.getProperty(key, "");
                    if (value.length() <= 256) config.options.put(key, value);
                }
            }
        } catch (IOException | IllegalArgumentException exception) {
            config.enabled = false;
            config.compileBudget = 1;
            config.selectedPackId = "";
            config.selectedOptionName = "";
            config.options.clear();
            config.favoritePacks.clear();
        }
        return config;
    }

    private synchronized boolean save() {
        Properties properties = new Properties();
        properties.setProperty("enabled", Boolean.toString(enabled));
        properties.setProperty("compileBudget", Integer.toString(compileBudget));
        properties.setProperty("selectedPack", selectedPackId);
        properties.setProperty("selectedOption", selectedOptionName);
        properties.setProperty("favoritePacks", ShaderPackFavorites.serialize(favoritePacks));
        new TreeMap<>(options).forEach(properties::setProperty);
        Path temporary = FILE.resolveSibling(FILE.getFileName() + ".tmp");
        try {
            Files.createDirectories(FILE.getParent());
            try (OutputStream output = Files.newOutputStream(temporary)) {
                properties.store(output, "Caustiq client settings");
            }
            try {
                Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException unsupportedAtomicMove) {
                try {
                    Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException fallbackFailure) {
                    fallbackFailure.addSuppressed(unsupportedAtomicMove);
                    throw fallbackFailure;
                }
            }
            return true;
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            CaustiqClient.LOGGER.error("Unable to save Caustiq settings to {}", FILE, exception);
            return false;
        }
    }
}
