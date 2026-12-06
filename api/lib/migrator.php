<?php
// Safe, additive database migrations (adapted from the Load and Loan Recorder).
//
// migrations/NNN_name.sql  — plain SQL, statements separated by ";" at end of line.
// migrations/NNN_name.php  — returns function (PDO $pdo, callable $log): void, for steps that must
//                            look at the database first (e.g. "add this column only if missing").
//
// Each file runs once, in order, and is recorded in schema_migrations. A full backup is written
// before anything is applied. Files containing DROP TABLE / DROP COLUMN / TRUNCATE / DROP DATABASE
// are refused: migrations may only add, so updates never lose data.

require_once __DIR__ . '/backup.php';

const MIGRATION_FORBIDDEN = '/\b(DROP\s+TABLE|DROP\s+COLUMN|TRUNCATE|DROP\s+DATABASE)\b/i';

/** @return list<string> versions applied in this run */
function run_migrations(PDO $pdo, string $dir, string $backupDir, callable $log): array
{
    $pdo->exec(
        'CREATE TABLE IF NOT EXISTS schema_migrations (
            version    VARCHAR(100) NOT NULL PRIMARY KEY,
            applied_at DATETIME(3)  NOT NULL
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci'
    );
    $applied = array_flip($pdo->query('SELECT version FROM schema_migrations')->fetchAll(PDO::FETCH_COLUMN));

    $files = array_merge(glob($dir . '/[0-9][0-9][0-9]_*.sql') ?: [], glob($dir . '/[0-9][0-9][0-9]_*.php') ?: []);
    usort($files, fn($a, $b) => strcmp(basename($a), basename($b)));
    $pending = array_values(array_filter(
        $files,
        fn($f) => !isset($applied[pathinfo($f, PATHINFO_FILENAME)])
    ));

    if ($pending === []) {
        $log('Database is up to date. Nothing to apply.');
        return [];
    }

    // Refuse the whole run before touching anything if any pending file is destructive.
    foreach ($pending as $file) {
        if (preg_match(MIGRATION_FORBIDDEN, migration_strip_comments((string) file_get_contents($file)))) {
            throw new RuntimeException(basename($file) . ' contains a destructive statement. Migrations may only add.');
        }
    }

    $log('Backup written: ' . backup_to_file($pdo, $backupDir));

    $done = [];
    foreach ($pending as $file) {
        $version = pathinfo($file, PATHINFO_FILENAME);
        if (str_ends_with($file, '.php')) {
            $step = require $file;
            if (!is_callable($step)) {
                throw new RuntimeException("$version must return a function (PDO \$pdo, callable \$log).");
            }
            $step($pdo, $log);
        } else {
            foreach (migration_statements((string) file_get_contents($file)) as $statement) {
                $pdo->exec($statement);
            }
        }
        $pdo->prepare('INSERT INTO schema_migrations (version, applied_at) VALUES (?, NOW(3))')->execute([$version]);
        $log("Applied $version");
        $done[] = $version;
    }
    return $done;
}

function migration_strip_comments(string $code): string
{
    // SQL "--" comments and PHP "//" line comments, so prose in comments can mention DROP safely.
    return (string) preg_replace('~^\s*(--|//|\*|/\*).*$~m', '', $code);
}

/** @return list<string> */
function migration_statements(string $sql): array
{
    $parts = preg_split('/;\s*(?:\R|$)/', migration_strip_comments($sql)) ?: [];
    return array_values(array_filter(array_map('trim', $parts), fn($s) => $s !== ''));
}

// ---- helpers for PHP migrations -------------------------------------------------------------

function db_has_table(PDO $pdo, string $table): bool
{
    $s = $pdo->prepare('SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?');
    $s->execute([$table]);
    return (bool) $s->fetchColumn();
}

/** @return array{data_type:string,column_type:string}|null */
function db_column(PDO $pdo, string $table, string $column): ?array
{
    $s = $pdo->prepare(
        'SELECT data_type, column_type FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?'
    );
    $s->execute([$table, $column]);
    $r = $s->fetch(PDO::FETCH_ASSOC);
    return $r === false ? null : ['data_type' => strtolower($r['data_type']), 'column_type' => strtolower($r['column_type'])];
}

function db_has_index(PDO $pdo, string $table, string $index): bool
{
    $s = $pdo->prepare('SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ?');
    $s->execute([$table, $index]);
    return (bool) $s->fetchColumn();
}
