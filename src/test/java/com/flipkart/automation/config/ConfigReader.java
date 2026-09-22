package com.flipkart.automation.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Central config accessor. Reads src/test/resources/config.properties
 * (gitignored, per-developer file - see config.properties.example for the
 * template) and lets any value be overridden by an environment variable of
 * the same name with dots replaced by underscores and upper-cased
 * (e.g. "gmail.account" -> "GMAIL_ACCOUNT"). This is how secrets such as
 * the ChatGPT API key are kept out of the repo entirely: config.properties
 * only needs to reference where to find them (an env var name), not the
 * secret value itself.
 */
public final class ConfigReader {

    private static final Logger log = LoggerFactory.getLogger(ConfigReader.class);
    private static final String CONFIG_FILE = "config.properties";
    private static final Properties properties = new Properties();

    static {
        try (InputStream in = ConfigReader.class.getClassLoader().getResourceAsStream(CONFIG_FILE)) {
            if (in == null) {
                throw new IllegalStateException(
                        "src/test/resources/config.properties not found. Copy config.properties.example to " +
                                "config.properties and fill in real values (it is gitignored and must never be committed).");
            }
            properties.load(in);
            log.info("Loaded configuration from {}", CONFIG_FILE);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load " + CONFIG_FILE, e);
        }
    }

    private ConfigReader() {
    }

    public static String get(String key) {
        String envOverride = System.getenv(toEnvVarName(key));
        if (envOverride != null && !envOverride.isBlank()) {
            return envOverride;
        }
        String value = properties.getProperty(key);
        if (value == null) {
            throw new IllegalArgumentException("Missing required config key: " + key);
        }
        return value;
    }

    public static String get(String key, String defaultValue) {
        try {
            return get(key);
        } catch (IllegalArgumentException e) {
            return defaultValue;
        }
    }

    public static int getInt(String key) {
        return Integer.parseInt(get(key));
    }

    public static boolean getBoolean(String key) {
        return Boolean.parseBoolean(get(key));
    }

    /**
     * Resolves a secret that must never live in config.properties directly -
     * only the *name* of the environment variable holding it does (see
     * chatbot.api.key.env.var in config.properties.example). Fails loudly
     * rather than silently proceeding with no credential.
     */
    public static String getSecretFromEnv(String envVarNameConfigKey) {
        String envVarName = get(envVarNameConfigKey);
        String secret = System.getenv(envVarName);
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("Environment variable '" + envVarName + "' (referenced by config key '" +
                    envVarNameConfigKey + "') is not set.");
        }
        return secret;
    }

    private static String toEnvVarName(String key) {
        return key.replace('.', '_').toUpperCase();
    }
}
