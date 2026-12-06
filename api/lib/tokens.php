<?php
// Phone-app login tokens. The plain token goes to the phone once; only its SHA-256 is stored.
// A token is valid for SESSION_LIFETIME (30 days) from sign-in — the same credential-expiry rule as
// the website — after which the app asks for the password again.

require_once __DIR__ . '/../util.php';
require_once __DIR__ . '/../db.php';

const TOKEN_PREFIX = 'tjd_';

/** @return array{token:string,expires_at:string} */
function token_issue(PDO $pdo, int $userId, string $deviceId, string $deviceName): array
{
    $token = TOKEN_PREFIX . bin2hex(random_bytes(32));
    $expires = date('Y-m-d H:i:s', time() + SESSION_LIFETIME);
    // One live login per phone: signing in again replaces that phone's previous token.
    if ($deviceId !== '') {
        $pdo->prepare('UPDATE api_tokens SET revoked_at = NOW(3) WHERE user_id = ? AND device_id = ? AND revoked_at IS NULL')
            ->execute([$userId, $deviceId]);
    }
    $pdo->prepare(
        'INSERT INTO api_tokens (user_id, token_hash, device_id, device_name, expires_at) VALUES (?, ?, ?, ?, ?)'
    )->execute([$userId, hash('sha256', $token), $deviceId !== '' ? $deviceId : null, $deviceName !== '' ? $deviceName : null, $expires]);
    return ['token' => $token, 'expires_at' => $expires];
}

/** @return array{token_id:int,id:int,name:string,email:string,role:string,expires_at:string}|null */
function token_verify(PDO $pdo, string $token): ?array
{
    if (!preg_match('/^' . TOKEN_PREFIX . '[a-f0-9]{64}$/', $token)) {
        return null;
    }
    $s = $pdo->prepare(
        'SELECT t.id AS token_id, u.id, u.name, u.email, u.role, t.expires_at
           FROM api_tokens t JOIN users u ON u.id = t.user_id
          WHERE t.token_hash = ? AND t.revoked_at IS NULL AND t.expires_at > ?'
    );
    $s->execute([hash('sha256', $token), date('Y-m-d H:i:s')]);
    $row = $s->fetch(PDO::FETCH_ASSOC);
    if ($row === false) {
        return null;
    }
    try { // at most once a minute; never blocks the request
        $pdo->prepare('UPDATE api_tokens SET last_used_at = NOW(3) WHERE id = ? AND (last_used_at IS NULL OR last_used_at < NOW(3) - INTERVAL 1 MINUTE)')
            ->execute([$row['token_id']]);
    } catch (Throwable $e) {
    }
    $row['token_id'] = (int) $row['token_id'];
    $row['id'] = (int) $row['id'];
    return $row;
}

function token_revoke(PDO $pdo, int $tokenId): void
{
    $pdo->prepare('UPDATE api_tokens SET revoked_at = NOW(3) WHERE id = ? AND revoked_at IS NULL')->execute([$tokenId]);
}

/** The bearer token from "Authorization: Bearer ..." or, where a host strips that header, "X-Auth-Token". */
function read_device_token(): string
{
    $h = trim(read_auth_header());
    if (stripos($h, 'Bearer ') === 0) {
        return trim(substr($h, 7));
    }
    return trim((string) ($_SERVER['HTTP_X_AUTH_TOKEN'] ?? ''));
}

/** Require a valid phone login. 401 + exit otherwise. */
function require_device_user(PDO $pdo): array
{
    $user = token_verify($pdo, read_device_token());
    if ($user === null) {
        json_out(['error' => 'unauthenticated', 'message' => 'Please sign in again.'], 401);
    }
    return $user;
}
