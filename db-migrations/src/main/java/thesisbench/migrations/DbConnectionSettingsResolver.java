package thesisbench.migrations;

final class DbConnectionSettingsResolver {

    private DbConnectionSettingsResolver() {
    }

    static DbConnectionSettings defaults() {
        return new DbConnectionSettings(
                readSetting("db.migrations.url", "DB_MIGRATIONS_URL", DbMigrationRunner.DEFAULT_URL),
                readSetting("db.migrations.username", "DB_MIGRATIONS_USERNAME", DbMigrationRunner.DEFAULT_USERNAME),
                readSetting("db.migrations.password", "DB_MIGRATIONS_PASSWORD", DbMigrationRunner.DEFAULT_PASSWORD)
        );
    }

    private static String readSetting(String propertyName, String environmentName, String defaultValue) {
        String propertyValue = System.getProperty(propertyName);
        if (propertyValue != null && !propertyValue.isBlank()) {
            return propertyValue;
        }

        String environmentValue = System.getenv(environmentName);
        if (environmentValue != null && !environmentValue.isBlank()) {
            return environmentValue;
        }

        return defaultValue;
    }
}
