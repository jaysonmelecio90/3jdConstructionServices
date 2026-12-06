<?php
// Phone-app sign-in (bearer tokens; the website keeps its own session login).
//   POST {action:'login', email, password, device_id, device_name}
//        -> { token, expires_at, user:{id,name,email,role} }
//   POST {action:'logout'}   (Authorization: Bearer <token>) -> { ok }
//   GET  ?action=me          (Authorization: Bearer <token>) -> { user, expires_at }

require_once __DIR__ . '/../lib/tokens.php';

$pdo = db();
$method = $_SERVER['REQUEST_METHOD'] ?? 'GET';
$action = (string) ($_GET['action'] ?? '');
$body = [];
if ($method === 'POST') {
    $decoded = json_decode((string) file_get_contents('php://input', false, null, 0, 16 * 1024), true);
    $body = is_array($decoded) ? $decoded : [];
    $action = (string) ($body['action'] ?? $action);
}

$userOut = fn(array $u): array => [
    'id' => (int) $u['id'], 'name' => $u['name'], 'email' => $u['email'], 'role' => $u['role'],
];

if ($action === 'login' && $method === 'POST') {
    $email = trim((string) ($body['email'] ?? ''));
    $password = (string) ($body['password'] ?? '');
    if ($email === '' || $password === '') {
        json_out(['error' => 'Enter your email and password.'], 422);
    }
    $s = $pdo->prepare('SELECT id, name, email, password_hash, role FROM users WHERE email = ? LIMIT 1');
    $s->execute([$email]);
    $u = $s->fetch(PDO::FETCH_ASSOC);
    if (!$u || !password_verify($password, $u['password_hash'])) {
        usleep(400000); // slow down password guessing
        json_out(['error' => 'Wrong email or password.'], 401);
    }
    $deviceId = mb_substr(preg_replace('/[^A-Za-z0-9_-]/', '', (string) ($body['device_id'] ?? '')), 0, 64);
    $deviceName = mb_substr(trim((string) ($body['device_name'] ?? '')), 0, 100);
    $t = token_issue($pdo, (int) $u['id'], $deviceId, $deviceName);
    json_out(['token' => $t['token'], 'expires_at' => $t['expires_at'], 'user' => $userOut($u)]);
}

if ($action === 'logout' && $method === 'POST') {
    $u = token_verify($pdo, read_device_token());
    if ($u !== null) {
        token_revoke($pdo, $u['token_id']);
    }
    json_out(['ok' => true]);
}

if ($action === 'me' && $method === 'GET') {
    $u = require_device_user($pdo);
    json_out(['user' => $userOut($u), 'expires_at' => $u['expires_at']]);
}

json_out(['error' => 'unknown action'], 400);
