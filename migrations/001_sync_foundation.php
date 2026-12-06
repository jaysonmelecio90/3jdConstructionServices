<?php
// Sync foundation for the Android app (see docs/APK-PLAN.md).
// For every synced table: add uuid (back-filled for existing rows) and a millisecond updated_at
// that the database stamps on every insert/update. Also creates api_tokens for phone logins.
// Safe to run on the live database: it only adds columns/indexes/tables and widens an existing
// updated_at to millisecond precision; no data is removed.

require_once __DIR__ . '/../api/lib/migrator.php';
require_once __DIR__ . '/../api/lib/sync.php';

return function (PDO $pdo, callable $log): void {
    foreach (array_keys(SYNC_TABLES) as $table) {
        if (!db_has_table($pdo, $table)) {
            $log("  skip $table (table not found)");
            continue;
        }

        // uuid: add nullable, back-fill, then make it NOT NULL with a UUID() default + unique key.
        if (db_column($pdo, $table, 'uuid') === null) {
            $pdo->exec("ALTER TABLE `$table` ADD COLUMN uuid CHAR(36) NULL AFTER id");
        }
        $filled = $pdo->exec("UPDATE `$table` SET uuid = UUID() WHERE uuid IS NULL OR uuid = ''");
        $pdo->exec("ALTER TABLE `$table` MODIFY uuid CHAR(36) NOT NULL DEFAULT (UUID())");
        if (!db_has_index($pdo, $table, "uq_{$table}_uuid")) {
            $pdo->exec("ALTER TABLE `$table` ADD UNIQUE KEY `uq_{$table}_uuid` (uuid)");
        }

        // updated_at: millisecond precision, stamped by the database.
        $col = db_column($pdo, $table, 'updated_at');
        $def = 'DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)';
        if ($col === null) {
            $pdo->exec("ALTER TABLE `$table` ADD COLUMN updated_at $def");
            // Existing rows: use created_at where there is one, so the first pull orders sensibly.
            if (db_column($pdo, $table, 'created_at') !== null) {
                $pdo->exec("UPDATE `$table` SET updated_at = created_at WHERE created_at IS NOT NULL");
            }
        } elseif ($col['column_type'] !== 'datetime(3)') {
            $pdo->exec("ALTER TABLE `$table` MODIFY updated_at $def");
        }
        if (!db_has_index($pdo, $table, "ix_{$table}_updated")) {
            $pdo->exec("ALTER TABLE `$table` ADD KEY `ix_{$table}_updated` (updated_at)");
        }
        $log("  $table: uuid + updated_at ready ($filled uuid(s) back-filled)");
    }

    // Phone logins. Only the SHA-256 of a token is stored.
    $pdo->exec(
        'CREATE TABLE IF NOT EXISTS api_tokens (
            id            INT          NOT NULL AUTO_INCREMENT PRIMARY KEY,
            user_id       INT          NOT NULL,
            token_hash    CHAR(64)     NOT NULL,
            device_id     VARCHAR(64)  NULL,
            device_name   VARCHAR(100) NULL,
            created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
            expires_at    DATETIME(3)  NOT NULL,
            last_used_at  DATETIME(3)  NULL,
            revoked_at    DATETIME(3)  NULL,
            UNIQUE KEY uq_api_tokens_hash (token_hash),
            KEY ix_api_tokens_user (user_id),
            CONSTRAINT fk_api_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci'
    );
    $log('  api_tokens ready');
};
