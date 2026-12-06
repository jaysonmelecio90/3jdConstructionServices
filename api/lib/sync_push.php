<?php
// Push: records made or changed on the phone, uploaded to the website.
//
// Request : { items: [ { seq, type, op, uuid, data } ] }
//           type "expense" | "income"; op "upsert" (add or edit, keyed by uuid) or "delete".
// Response: { results: [ { seq, uuid, ok:true, id } | { seq, uuid, ok:false, error } ] }
//
// Keyed by the phone's uuid, so sending the same item twice (a retry after a lost answer) never
// adds a second row. Each item is checked with the same rules as the website's own form
// (api/expenses.php); a rejected item is reported back and the rest still go through.

const PUSH_MAX_ITEMS = 200;
const EXPENSE_CATEGORIES = ['material', 'labor', 'other', 'family', 'health'];

class PushRejected extends RuntimeException
{
}

/** @return array{results: list<array>} */
function sync_push(PDO $pdo, array $items): array
{
    if (count($items) > PUSH_MAX_ITEMS) {
        throw new InvalidArgumentException('Too many items in one upload (max ' . PUSH_MAX_ITEMS . ').');
    }
    $results = [];
    foreach ($items as $it) {
        $seq = is_array($it) && isset($it['seq']) ? $it['seq'] : null;
        $uuid = is_array($it) ? strtolower(trim((string) ($it['uuid'] ?? ''))) : '';
        try {
            if (!is_array($it)) {
                throw new PushRejected('Bad item.');
            }
            if (!preg_match('/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/', $uuid)) {
                throw new PushRejected('Bad record id.');
            }
            $type = (string) ($it['type'] ?? '');
            $op = (string) ($it['op'] ?? '');
            $data = is_array($it['data'] ?? null) ? $it['data'] : [];
            $pdo->beginTransaction();
            if ($type === 'expense' && $op === 'upsert') {
                $id = push_expense_upsert($pdo, $uuid, $data);
            } elseif ($type === 'expense' && $op === 'delete') {
                $id = push_delete($pdo, 'expenses', $uuid);
            } elseif ($type === 'income' && $op === 'upsert') {
                $id = push_income_upsert($pdo, $uuid, $data);
            } elseif ($type === 'income' && $op === 'delete') {
                $id = push_delete($pdo, 'incomes', $uuid);
            } else {
                throw new PushRejected('This app version sent something the website does not know.');
            }
            $pdo->commit();
            $results[] = ['seq' => $seq, 'uuid' => $uuid, 'ok' => true, 'id' => $id];
        } catch (PushRejected $e) {
            if ($pdo->inTransaction()) {
                $pdo->rollBack();
            }
            $results[] = ['seq' => $seq, 'uuid' => $uuid, 'ok' => false, 'error' => $e->getMessage()];
        } catch (Throwable $e) {
            if ($pdo->inTransaction()) {
                $pdo->rollBack();
            }
            throw $e; // server fault: the whole upload is retried later
        }
    }
    return ['results' => $results];
}

function push_str($v, int $max = 255): ?string
{
    if ($v === null) {
        return null;
    }
    $s = trim((string) $v);
    if ($s === '') {
        return null;
    }
    return mb_substr($s, 0, $max);
}

function push_num($v, int $places, string $what): ?string
{
    if ($v === null || $v === '') {
        return null;
    }
    if (!is_numeric($v)) {
        throw new PushRejected("$what must be a number.");
    }
    return number_format((float) $v, $places, '.', '');
}

function push_date($v): ?string
{
    $s = push_str($v, 10);
    if ($s === null) {
        return null;
    }
    $d = DateTime::createFromFormat('!Y-m-d', $s);
    if (!$d || $d->format('Y-m-d') !== $s) {
        throw new PushRejected('Bad date.');
    }
    return $s;
}

function push_project_id(PDO $pdo, $projectUuid): int
{
    $s = $pdo->prepare('SELECT id FROM projects WHERE uuid = ? LIMIT 1');
    $s->execute([strtolower(trim((string) $projectUuid))]);
    $id = $s->fetchColumn();
    if ($id === false) {
        throw new PushRejected('The project no longer exists on the website.');
    }
    return (int) $id;
}

/** Add or edit one expense, same rules as api/expenses.php. Returns the website id. */
function push_expense_upsert(PDO $pdo, string $uuid, array $b): int
{
    $projectId = push_project_id($pdo, $b['project_uuid'] ?? '');
    $category = (string) ($b['category'] ?? '');
    if (!in_array($category, EXPENSE_CATEGORIES, true)) {
        throw new PushRejected('Category must be material, labor, other, family, or health.');
    }
    $entryDate = push_date($b['entry_date'] ?? null);
    $itemName = push_str($b['item_name'] ?? null);
    $payee = push_str($b['payee'] ?? null);
    $quantity = push_num($b['quantity'] ?? null, 3, 'Quantity');
    $unitPrice = push_num($b['unit_price'] ?? null, 2, 'Unit price');
    $note = push_str($b['note'] ?? null, 255);
    if (!isset($b['amount']) || $b['amount'] === '' || !is_numeric($b['amount'])) {
        throw new PushRejected('Amount is required.');
    }
    $amount = round((float) $b['amount'], 2);
    if ($amount < 0) {
        throw new PushRejected('Amount cannot be negative.');
    }
    $amount = number_format($amount, 2, '.', '');

    $s = $pdo->prepare('SELECT id FROM expenses WHERE uuid = ? LIMIT 1 FOR UPDATE');
    $s->execute([$uuid]);
    $id = $s->fetchColumn();

    if ($id !== false) {
        $pdo->prepare(
            // An imported row whose date text was never readable keeps that text when edited without a date.
            'UPDATE expenses SET project_id = ?, category = ?, entry_date_raw = COALESCE(?, entry_date_raw), entry_date = ?,
                    item_name = ?, payee = ?, quantity = ?, unit_price = ?, amount = ?, note = ?
              WHERE id = ?'
        )->execute([$projectId, $category, $entryDate, $entryDate, $itemName, $payee, $quantity, $unitPrice, $amount, $note, $id]);
        return (int) $id;
    }

    $pdo->prepare(
        "INSERT INTO expenses (uuid, project_id, category, entry_date_raw, entry_date, item_name, payee,
                               quantity, unit_price, amount, note, source_sheet, source_row)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'manual', NULL)"
    )->execute([$uuid, $projectId, $category, $entryDate, $entryDate, $itemName, $payee, $quantity, $unitPrice, $amount, $note]);
    $id = (int) $pdo->lastInsertId();

    // Same as the website: a new material bought from a new supplier joins the project's Material List.
    if ($category === 'material' && $itemName !== null) {
        $e = $pdo->prepare(
            "SELECT 1 FROM material_items WHERE project_id = ? AND hardware = ? AND COALESCE(location, '') = COALESCE(?, '') LIMIT 1"
        );
        $e->execute([$projectId, $itemName, $payee]);
        if (!$e->fetchColumn()) {
            $pdo->prepare(
                "INSERT INTO material_items (project_id, hardware, price, location, item_date, status) VALUES (?, ?, ?, ?, ?, 'active')"
            )->execute([$projectId, $itemName, $unitPrice ?? '0.00', $payee, $entryDate]);
        }
    }
    return $id;
}

/** Add or edit one income, same rules as api/incomes.php (project optional). Returns the website id. */
function push_income_upsert(PDO $pdo, string $uuid, array $b): int
{
    $pu = $b['project_uuid'] ?? null;
    $projectId = ($pu === null || $pu === '') ? null : push_project_id($pdo, $pu);
    $incomeDate = push_date($b['income_date'] ?? null);
    $payer = push_str($b['payer'] ?? null, 190);
    $method = push_str($b['method'] ?? null, 80);
    $reference = push_str($b['reference'] ?? null, 120);
    $note = push_str($b['note'] ?? null, 255);
    if (!isset($b['amount']) || $b['amount'] === '' || !is_numeric($b['amount']) || (float) $b['amount'] < 0) {
        throw new PushRejected('Amount is required and cannot be negative.');
    }
    $amount = number_format(round((float) $b['amount'], 2), 2, '.', '');

    $s = $pdo->prepare('SELECT id FROM incomes WHERE uuid = ? LIMIT 1 FOR UPDATE');
    $s->execute([$uuid]);
    $id = $s->fetchColumn();
    if ($id !== false) {
        $pdo->prepare(
            'UPDATE incomes SET project_id = ?, income_date = ?, amount = ?, payer = ?, method = ?, reference = ?, note = ? WHERE id = ?'
        )->execute([$projectId, $incomeDate, $amount, $payer, $method, $reference, $note, $id]);
        return (int) $id;
    }
    $pdo->prepare(
        'INSERT INTO incomes (uuid, project_id, income_date, amount, payer, method, reference, note) VALUES (?, ?, ?, ?, ?, ?, ?, ?)'
    )->execute([$uuid, $projectId, $incomeDate, $amount, $payer, $method, $reference, $note]);
    return (int) $pdo->lastInsertId();
}

/** Remove a record by uuid. Already gone counts as done. Returns the website id (0 if it was already gone). */
function push_delete(PDO $pdo, string $table, string $uuid): int
{
    $s = $pdo->prepare("SELECT id FROM `$table` WHERE uuid = ? LIMIT 1");
    $s->execute([$uuid]);
    $id = (int) ($s->fetchColumn() ?: 0);
    if ($id > 0) {
        $pdo->prepare("DELETE FROM `$table` WHERE id = ?")->execute([$id]);
    }
    return $id;
}
