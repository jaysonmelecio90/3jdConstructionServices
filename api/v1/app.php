<?php
// Phone-app updates (no login needed: the APK contains no data).
//   GET ?action=latest   -> { version_code, version_name, notes, sha256, size, uploaded_at, download } | 404
//   GET ?action=download -> the APK file

require_once __DIR__ . '/../util.php';
require_once __DIR__ . '/../lib/app_updates.php';

$action = (string) ($_GET['action'] ?? 'latest');
$m = app_latest();
if ($m === null) {
    json_out(['error' => 'No app version has been published yet.'], 404);
}

if ($action === 'latest') {
    json_out($m + ['download' => 'api/v1/app.php?action=download']);
}

if ($action === 'download') {
    $name = '3jd-construction-' . preg_replace('/[^0-9A-Za-z.]/', '', $m['version_name']) . '.apk';
    header('Content-Type: application/vnd.android.package-archive');
    header('Content-Length: ' . filesize(app_apk_path()));
    header('Content-Disposition: attachment; filename="' . $name . '"');
    header('Cache-Control: no-store');
    readfile(app_apk_path());
    exit;
}

json_out(['error' => 'unknown action'], 400);
