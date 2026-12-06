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

/** Minutes a download link made for a signed-in user stays valid. */
const APP_LINK_MINUTES = 30;

/** Server-only secret for download links (created once, kept in storage/, never deployed). */
function app_link_secret(): string
{
    $file = app_updates_dir() . '/.link-secret';
    if (!is_file($file)) {
        if (!is_dir(app_updates_dir())) {
            mkdir(app_updates_dir(), 0750, true);
        }
        file_put_contents($file, bin2hex(random_bytes(32)), LOCK_EX);
        @chmod($file, 0600);
    }
    return trim((string) file_get_contents($file));
}

/**
 * A download link token for a signed-in user: "<expires>.<hmac>". Phones often hand downloads to
 * Android's download service, which does not carry the website login cookie; the token proves the
 * link came from a signed-in page instead, and runs out after APP_LINK_MINUTES.
 */
function app_link_token(int $userId): string
{
    $exp = time() + APP_LINK_MINUTES * 60;
    $payload = $exp . '.' . $userId;
    return $payload . '.' . substr(hash_hmac('sha256', $payload, app_link_secret()), 0, 32);
}

function app_link_valid(string $token): bool
{
    if (!preg_match('/^(\d{10})\.(\d{1,10})\.([a-f0-9]{32})$/', $token, $m)) {
        return false;
    }
    if ((int) $m[1] < time()) {
        return false;
    }
    $expected = substr(hash_hmac('sha256', $m[1] . '.' . $m[2], app_link_secret()), 0, 32);
    return hash_equals($expected, $m[3]);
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
