<?php
// Pure-PHP SQL dump (no mysqldump), so it works on shared hosting. Written before every migration.
// Adapted from the Load and Loan Recorder.

function backup_to_file(PDO $pdo, string $directory): string
{
    if (!is_dir($directory) && !mkdir($directory, 0750, true) && !is_dir($directory)) {
        throw new RuntimeException("Cannot create backup folder $directory");
    }
    $path = $directory . DIRECTORY_SEPARATOR . 'backup-' . gmdate('Ymd-His') . '.sql';
    $fh = fopen($path, 'wb');
    if ($fh === false) {
        throw new RuntimeException("Cannot write $path");
    }
    try {
        backup_write($pdo, $fh);
    } finally {
        fclose($fh);
    }
    return $path;
}

/** @param resource $out */
function backup_write(PDO $pdo, $out): void
{
    fwrite($out, '-- 3J & D Construction backup, UTC ' . gmdate('Y-m-d H:i:s') . "\n");
    fwrite($out, "SET NAMES utf8mb4;\nSET FOREIGN_KEY_CHECKS = 0;\n\n");

    $tables = $pdo->query("SHOW FULL TABLES WHERE Table_type = 'BASE TABLE'")->fetchAll(PDO::FETCH_NUM);
    foreach ($tables as [$table]) {
        $create = $pdo->query("SHOW CREATE TABLE `$table`")->fetch(PDO::FETCH_NUM)[1];
        fwrite($out, "DROP TABLE IF EXISTS `$table`;\n$create;\n\n");

        $stmt = $pdo->query("SELECT * FROM `$table`");
        while ($row = $stmt->fetch(PDO::FETCH_ASSOC)) {
            $values = array_map(fn($v) => $v === null ? 'NULL' : $pdo->quote((string) $v), $row);
            $cols = implode('`,`', array_keys($row));
            fwrite($out, "INSERT INTO `$table` (`$cols`) VALUES (" . implode(',', $values) . ");\n");
        }
        fwrite($out, "\n");
    }
    fwrite($out, "SET FOREIGN_KEY_CHECKS = 1;\n");
}
