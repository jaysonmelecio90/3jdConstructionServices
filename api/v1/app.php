<?php
// Android app download + update check. Only for signed-in users:
//   - a website session (the "Get the app" page), or
//   - the phone app's login token (its self-updater), or
//   - for the download only: a signed link (?t=...) that the "Get the app" page made for a signed-in
//     user, valid 30 minutes. Needed because phones often download through Android's download
//     service, which does not send the website login cookie.
//   GET ?action=latest   -> { version_code, version_name, notes, sha256, size, uploaded_at, download } | 404
//   GET ?action=download[&t=<link token>] -> the APK file

require_once __DIR__ . '/../lib/tokens.php';
require_once __DIR__ . '/../lib/app_updates.php';

$action = (string) ($_GET['action'] ?? 'latest');
$userId = null;
if (read_device_token() !== '') {
    $u = token_verify(db(), read_device_token());
    $userId = $u['id'] ?? null;
} else {
    $u = current_user();
    $userId = $u['id'] ?? null;
}
$linkOk = $action === 'download' && app_link_valid((string) ($_GET['t'] ?? ''));

if ($userId === null && !$linkOk) {
    if ($action === 'download' && !isset($_SERVER['HTTP_AUTHORIZATION']) && str_contains($_SERVER['HTTP_ACCEPT'] ?? '', 'text/html')) {
        // A person following an old or expired link: send them to the page for a fresh one.
        header('Location: ../../get-app.php');
        exit;
    }
    json_out(['error' => 'unauthenticated', 'message' => 'Sign in to download the app.'], 401);
}

$m = app_latest();
if ($m === null) {
    json_out(['error' => 'No app version has been published yet.'], 404);
}

if ($action === 'latest') {
    $link = 'api/v1/app.php?action=download';
    if ($userId !== null) {
        $link .= '&t=' . rawurlencode(app_link_token((int) $userId));
    }
    json_out($m + ['download' => $link]);
}

if ($action === 'download') {
    $name = '3jd-construction-' . preg_replace('/[^0-9A-Za-z.]/', '', $m['version_name']) . '.apk';
    // Never let the web server compress or transform the file: the phone checks its exact bytes.
    if (function_exists('apache_setenv')) {
        @apache_setenv('no-gzip', '1');
    }
    @ini_set('zlib.output_compression', '0');
    header('Content-Type: application/vnd.android.package-archive');
    header('Content-Length: ' . filesize(app_apk_path()));
    header('Content-Disposition: attachment; filename="' . $name . '"');
    header('Content-Encoding: identity');
    header('Cache-Control: private, no-store, no-transform');
    while (ob_get_level() > 0) {
        ob_end_clean();
    }
    readfile(app_apk_path());
    exit;
}

json_out(['error' => 'unknown action'], 400);
