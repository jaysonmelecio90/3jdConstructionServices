<?php
// Publish a new phone-app version from the command line (used by tools/publish-apk.ps1 over SSH):
//   php bin/publish-apk.php <file.apk> <version_code> <version_name> [notes]

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

require dirname(__DIR__) . '/api/lib/app_updates.php';

if ($argc < 4) {
    fwrite(STDERR, "Usage: php bin/publish-apk.php <file.apk> <version_code> <version_name> [notes]\n");
    exit(2);
}
$error = app_publish($argv[1], (int) $argv[2], $argv[3], $argv[4] ?? '');
if ($error !== null) {
    fwrite(STDERR, "FAILED: $error\n");
    exit(1);
}
$m = app_latest();
echo "Published version {$m['version_name']} (code {$m['version_code']}), " . round($m['size'] / 1048576, 1) . " MB\n";
