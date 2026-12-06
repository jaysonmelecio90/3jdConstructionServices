<?php
// The latest Android APK, kept in storage/app-updates (not in git, so website deploys never touch it).
// Phones ask api/v1/app.php?action=latest and download when version_code is higher than theirs.
// Adapted from the Load and Loan Recorder.

function app_updates_dir(): string
{
    return dirname(__DIR__, 2) . '/storage/app-updates';
}

function app_apk_path(): string
{
    return app_updates_dir() . '/latest.apk';
}

/** @return array{version_code:int,version_name:string,notes:string,sha256:string,size:int,uploaded_at:string}|null */
function app_latest(): ?array
{
    $meta = app_updates_dir() . '/latest.json';
    if (!is_file($meta) || !is_file(app_apk_path())) {
        return null;
    }
    $m = json_decode((string) file_get_contents($meta), true);
    return is_array($m) ? $m : null;
}

/** Validates and stores a new APK. Returns an error message, or null on success. */
function app_publish(string $file, int $versionCode, string $versionName, string $notes): ?string
{
    if (!is_file($file) || filesize($file) < 1024 || filesize($file) > 150 * 1024 * 1024) {
        return 'Choose an APK file (up to 150 MB).';
    }
    $fh = fopen($file, 'rb');
    $magic = $fh ? fread($fh, 4) : '';
    if ($fh) {
        fclose($fh);
    }
    if ($magic !== "PK\x03\x04") {
        return 'That file is not an APK.';
    }
    if ($versionCode < 1) {
        return 'Version code must be a whole number above 0.';
    }
    $current = app_latest();
    if ($current !== null && $versionCode <= (int) $current['version_code']) {
        return 'Version code must be higher than the current one (' . $current['version_code'] . ').';
    }
    $dir = app_updates_dir();
    if (!is_dir($dir) && !mkdir($dir, 0750, true) && !is_dir($dir)) {
        return 'Cannot create the storage folder.';
    }
    $part = app_apk_path() . '.part';
    if (!copy($file, $part)) {
        return 'Could not save the file.';
    }
    $meta = [
        'version_code' => $versionCode,
        'version_name' => mb_substr(trim($versionName), 0, 30) ?: (string) $versionCode,
        'notes'        => mb_substr(trim($notes), 0, 1000),
        'sha256'       => hash_file('sha256', $part),
        'size'         => filesize($part),
        'uploaded_at'  => (new DateTime('now', new DateTimeZone('Asia/Manila')))->format('Y-m-d H:i:s'),
    ];
    rename($part, app_apk_path());
    file_put_contents($dir . '/latest.json', json_encode($meta, JSON_PRETTY_PRINT | JSON_UNESCAPED_UNICODE));
    return null;
}
