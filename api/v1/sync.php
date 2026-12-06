<?php
// Phone-app sync.
//   GET ?action=pull[&since=<cursor>]  (Authorization: Bearer <token>)
//       -> { server_time, cursor, full, tables:{<table>:{rows:[...], live:[uuid,...]}}, company, user,
//            min_app_version }
//       No "since" = full download. Store "cursor" and send it as "since" next time. Rows are
//       upserted by uuid; any local synced row whose uuid is not in "live" was deleted on the website.
//   POST ?action=push  { items:[{seq, type, op, uuid, data}] }  -> { results:[...] }
//       Records made or changed on the phone (see api/lib/sync_push.php). Push first, then pull.

require_once __DIR__ . '/../lib/tokens.php';
require_once __DIR__ . '/../lib/sync.php';
require_once __DIR__ . '/../lib/sync_push.php';

// The lowest app versionCode this server still accepts; raise it only if the API stops being
// backward compatible. Older apps keep their data and unsent records but are asked to update.
const MIN_APP_VERSION = 1;

$pdo = db();
$user = require_device_user($pdo);
$method = $_SERVER['REQUEST_METHOD'] ?? 'GET';
$action = (string) ($_GET['action'] ?? 'pull');

if ($action === 'pull' && $method === 'GET') {
    $since = isset($_GET['since']) && $_GET['since'] !== '' ? (string) $_GET['since'] : null;
    try {
        $out = sync_pull($pdo, $since);
    } catch (InvalidArgumentException $e) {
        json_out(['error' => $e->getMessage()], 422);
    }
    $out['user'] = ['id' => $user['id'], 'name' => $user['name'], 'email' => $user['email'], 'role' => $user['role']];
    $out['min_app_version'] = MIN_APP_VERSION;
    json_out($out);
}

if ($action === 'push' && $method === 'POST') {
    $body = json_decode((string) file_get_contents('php://input'), true);
    if (!is_array($body) || !is_array($body['items'] ?? null)) {
        json_out(['error' => 'items required'], 422);
    }
    try {
        json_out(sync_push($pdo, $body['items']));
    } catch (InvalidArgumentException $e) {
        json_out(['error' => $e->getMessage()], 422);
    }
}

json_out(['error' => 'unknown action'], 400);
