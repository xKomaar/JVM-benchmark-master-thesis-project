package thesisbench.migrations;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class DbBenchmarkStateResetRunner {

    private static final String CHECKOUT_RESET_RESOURCE = "db/reset/checkout_benchmark_state.sql";

    private DbBenchmarkStateResetRunner() {
    }

    public static void resetCheckoutDefaults() {
        executeScript(DbConnectionSettingsResolver.defaults(), CHECKOUT_RESET_RESOURCE);
    }

    static void executeScript(DbConnectionSettings settings, String resourcePath) {
        List<String> statements = loadStatements(resourcePath);

        try (Connection connection = DriverManager.getConnection(
                settings.url(),
                settings.username(),
                settings.password()
        )) {
            connection.setAutoCommit(false);
            try {
                for (String statement : statements) {
                    try (Statement jdbcStatement = connection.createStatement()) {
                        jdbcStatement.execute(statement);
                    }
                }
                connection.commit();
            }
            catch (SQLException exception) {
                connection.rollback();
                throw exception;
            }
        }
        catch (SQLException exception) {
            throw new IllegalStateException("Failed to execute reset script: " + resourcePath, exception);
        }
    }

    private static List<String> loadStatements(String resourcePath) {
        try (InputStream inputStream = DbBenchmarkStateResetRunner.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (inputStream == null) {
                throw new IllegalStateException("Reset script not found: " + resourcePath);
            }

            String script = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            List<String> statements = new ArrayList<>();
            for (String statement : script.split(";")) {
                String normalized = statement.trim();
                if (!normalized.isEmpty()) {
                    statements.add(normalized);
                }
            }
            return statements;
        }
        catch (IOException exception) {
            throw new IllegalStateException("Failed to read reset script: " + resourcePath, exception);
        }
    }
}
