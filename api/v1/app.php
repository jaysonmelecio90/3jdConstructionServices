<?php
// Android app download + update check. Only for signed-in users: either a website session
// (the "Get the app" page) or the phone app's login token (its self-updater).
//   GET ?action=latest   -> { version_code, version_name, notes, sha256, size, uploaded_at, download } | 404
//   GET ?action=download -> the APK file

require_once __DIR__ . '/../lib/tokens.php';
require_once __DIR__ . '/../lib/app_updates.php';

$signedIn = read_device_token() !== '' ? token_verify(db(), read_device_token()) !== null : current_user() !== null;
if (!$signedIn) {
    json_out(['error' => 'unauthenticated', 'message' => 'Sign in to download the app.'], 401);
}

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
    header('Cache-Control: private, no-store');
    readfile(app_apk_path());
    exit;
}

json_out(['error' => 'unknown action'], 400);
