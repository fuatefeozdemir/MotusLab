package com.motuslab.config;

import com.motuslab.exception.DataAccessException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

public final class DatabaseConnection {

    private static final String CONFIG_FILE = "config.properties";

    private static volatile boolean loaded = false;
    private static String url;
    private static String user;
    private static String password;

    private DatabaseConnection() {
    }

    private static void ensureLoaded() {
        if (loaded) {
            return;
        }
        synchronized (DatabaseConnection.class) {
            if (loaded) {
                return;
            }
            Properties props = loadProperties();
            url = requireNonBlank(props, "db.url");
            user = requireNonBlank(props, "db.user");
            password = requirePresent(props, "db.password");
            loaded = true;
        }
    }

    private static Properties loadProperties() {
        Properties props = new Properties();
        Path externalPath = Path.of(CONFIG_FILE);

        if (Files.isRegularFile(externalPath)) {
            try (InputStream input = Files.newInputStream(externalPath)) {
                props.load(input);
                return props;
            } catch (IOException e) {
                throw new DataAccessException("Harici " + CONFIG_FILE + " okunurken hata oluştu.", e);
            }
        }

        try (InputStream input = DatabaseConnection.class.getClassLoader().getResourceAsStream(CONFIG_FILE)) {
            if (input == null) {
                throw new DataAccessException(
                        CONFIG_FILE + " bulunamadı. config.properties.example dosyasını kopyalayıp ayarlarını yapmalısın."
                );
            }
            props.load(input);
            return props;
        } catch (IOException e) {
            throw new DataAccessException(CONFIG_FILE + " okunurken hata oluştu.", e);
        }
    }

    private static String requireNonBlank(Properties props, String key) {
        String value = props.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new DataAccessException(CONFIG_FILE + " içinde '" + key + "' değeri eksik veya boş.");
        }
        return value.trim();
    }

    private static String requirePresent(Properties props, String key) {
        String value = props.getProperty(key);
        if (value == null) {
            throw new DataAccessException(CONFIG_FILE + " içinde '" + key + "' anahtarı eksik.");
        }
        return value.trim();
    }

    public static Connection getConnection() {
        ensureLoaded();
        try {
            return DriverManager.getConnection(url, user, password);
        } catch (SQLException e) {
            throw new DataAccessException("PostgreSQL veritabanına bağlanılamadı.", e);
        }
    }

    public static boolean testConnection() {
        try (Connection conn = getConnection()) {
            return conn != null && conn.isValid(3);
        } catch (DataAccessException | SQLException e) {
            System.err.println("Veritabanı bağlantı hatası: " + e.getMessage());
            return false;
        }
    }
}