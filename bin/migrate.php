<?php
// Usage (from the site folder):  php bin/migrate.php
// Backs up the database, then applies only the migrations that have not run yet.
// Running it again when nothing is new changes nothing.

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

require dirname(__DIR__) . '/api/db.php';
require dirname(__DIR__) . '/api/lib/migrator.php';

try {
    $root = dirname(__DIR__);
    run_migrations(db(), $root . '/migrations', $root . '/storage/backups', function (string $line): void {
        echo $line, PHP_EOL;
    });
    exit(0);
} catch (Throwable $e) {
    fwrite(STDERR, 'Migration failed: ' . $e->getMessage() . PHP_EOL);
    exit(1);
}
