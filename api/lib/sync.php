<?php
// Sync between the website and the Android app.
//
// The website keeps its integer ids. Every synced table also has:
//   uuid       CHAR(36)    — identity on the phone; filled by DEFAULT (UUID()) for web-created rows
//   updated_at DATETIME(3) — stamped by the database on every insert/update
// (added by migrations/001_sync_foundation.php).
//
// Pull = rows with updated_at >= cursor, plus the full list of uuids that still exist per table,
// so the phone also learns about deletions (including FK cascades and bulk deletes) without any
// change to the website's delete handlers.

/**
 * Synced tables, in parent-before-child order.
 * 'refs' maps a foreign-key column to the table it points at; pull sends the parent's uuid
 * as "<column minus _id>_uuid" (e.g. project_id -> project_uuid).
 */
const SYNC_TABLES = [
    'clients'         => ['refs' => []],
    'projects'        => ['refs' => ['client_id' => 'clients']],
    'workers'         => ['refs' => []],
    'project_workers' => ['refs' => ['project_id' => 'projects', 'worker_id' => 'workers']],
    'expenses'        => ['refs' => ['project_id' => 'projects']],
    'material_items'  => ['refs' => ['project_id' => 'projects']],
    'incomes'         => ['refs' => ['project_id' => 'projects']],
    'payroll_entries' => ['refs' => ['project_id' => 'projects', 'worker_id' => 'workers']],
    'cash_advances'   => ['refs' => ['project_id' => 'projects', 'worker_id' => 'workers']],
    'worker_loans'    => ['refs' => ['worker_id' => 'workers', 'project_id' => 'projects']],
    'loan_payments'   => ['refs' => ['loan_id' => 'worker_loans']],
];

/** Seconds of overlap between pulls, so a row committed just after a pull's snapshot is never missed. */
const SYNC_OVERLAP_SECONDS = 5;

/**
 * Build a pull response.
 * $since: cursor from the previous pull ('YYYY-MM-DD HH:MM:SS.mmm' in the DB's clock), or null for a full download.
 */
function sync_pull(PDO $pdo, ?string $since): array
{
    if ($since !== null && !preg_match('/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}(\.\d{1,6})?$/', $since)) {
        throw new InvalidArgumentException('Bad cursor.');
    }
    // Take the cursor from the database clock (updated_at is stamped by the database), minus an overlap.
    $now = (string) $pdo->query('SELECT NOW(3)')->fetchColumn();
    $cursor = (string) $pdo->query('SELECT DATE_SUB(NOW(3), INTERVAL ' . SYNC_OVERLAP_SECONDS . ' SECOND)')->fetchColumn();

    $tables = [];
    foreach (SYNC_TABLES as $table => $def) {
        $select = ['t.*'];
        $joins = [];
        $i = 0;
        foreach ($def['refs'] as $col => $parent) {
            $alias = 'r' . $i++;
            $select[] = "$alias.uuid AS `" . substr($col, 0, -3) . "_uuid`";
            $joins[] = "LEFT JOIN `$parent` $alias ON $alias.id = t.`$col`";
        }
        $sql = 'SELECT ' . implode(', ', $select) . " FROM `$table` t " . implode(' ', $joins);
        $args = [];
        if ($since !== null) {
            $sql .= ' WHERE t.updated_at >= ?';
            $args[] = $since;
        }
        $sql .= ' ORDER BY t.id';
        $stmt = $pdo->prepare($sql);
        $stmt->execute($args);
        $rows = $stmt->fetchAll(PDO::FETCH_ASSOC);

        $live = $pdo->query("SELECT uuid FROM `$table` ORDER BY uuid")->fetchAll(PDO::FETCH_COLUMN);

        $tables[$table] = ['rows' => $rows, 'live' => $live];
    }

    $company = $pdo->query('SELECT company_name, legal_name, address, phone, email, currency, tagline FROM company_settings WHERE id = 1')
        ->fetch(PDO::FETCH_ASSOC) ?: null;

    return [
        'server_time' => $now,
        'cursor'      => $cursor,
        'full'        => $since === null,
        'tables'      => $tables,
        'company'     => $company,
    ];
}
