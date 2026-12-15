package thesisbench.migrations;

import org.flywaydb.core.Flyway;

public final class DbMigrationRunner {

    public static final String DEFAULT_URL = "jdbc:postgresql://localhost:5432/thesisbench";
    public static final String DEFAULT_USERNAME = "thesis";
    public static final String DEFAULT_PASSWORD = "thesis";

    private DbMigrationRunner() {
    }

    public static void migrate(String url, String username, String password) {
        Flyway.configure()
                .dataSource(url, username, password)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load()
                .migrate();
    }

    public static void migrateDefaults() {
        DbConnectionSettings settings = DbConnectionSettingsResolver.defaults();
        migrate(settings.url(), settings.username(), settings.password());
    }
}
