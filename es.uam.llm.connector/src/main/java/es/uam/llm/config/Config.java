package es.uam.llm.config;

import java.io.InputStream;
import java.util.Properties;

public class Config {

    private static final Config INSTANCE = new Config();

    private final Properties properties = new Properties();

    private Config() {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("config.properties")) {
            if (input == null) {
                throw new IllegalStateException("config.properties not found in the classpath");
            }
            properties.load(input);
        } catch (Exception e) {
            throw new IllegalStateException("Error loading config.properties", e);
        }
    }

    public static Config getInstance() {
        return INSTANCE;
    }

    public String getApiKey(String keyName) {
        return getProperty(keyName);
    }

	private String getProperty(String propertyName) {
		String key = properties.getProperty(propertyName);
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("Property " + propertyName + " not found in config.properties");
        }
        return key;
	}
}