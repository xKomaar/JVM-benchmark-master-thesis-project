package thesisbench.migrations;

public class DbMigrationsApplication {

    public static void main(String[] args) {
        if (args.length == 0 || "migrate".equals(args[0])) {
            DbMigrationRunner.migrateDefaults();
            return;
        }

        if (args.length == 1 && "reset-checkout".equals(args[0])) {
            DbBenchmarkStateResetRunner.resetCheckoutDefaults();
            return;
        }

        throw new IllegalArgumentException("""
                Unsupported command. Use one of:
                - migrate
                - reset-checkout
                """);
    }
}
