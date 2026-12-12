# 0005. Stateless JWT access tokens

**Status:** Accepted
**Date:** 2026-12-12

## Context

Every purchase request must be authenticated, on any API instance, without adding a database query to the hot path.

## Decision

Login returns a JWT signed with HS256, valid for two hours, that carries the user's ID and role. Each instance verifies
it with a shared secret and nothing else. Signing and verification use Spring Security's own JWT support.

- The algorithm is fixed on the server, so a token cannot pick `none` or a weaker one.
- The app does not start with a missing or short secret. The prod profile also rejects the secret in `.env.example`.
- Tokens contain no email or other personal data, because a JWT is signed but not encrypted.
- Passwords are hashed with BCrypt, outside any database transaction, because hashing is slow on purpose.

## Alternatives considered

- **Server sessions in Redis:** can be revoked at once, but add a Redis call to every request.
- **RS256 key pair:** better when other services verify tokens but must not issue them. Here one service does both.
- **Refresh tokens:** allow shorter access tokens. They add storage and rotation that a two-hour demo session does not
  need.

## Consequences

- A request is authenticated with one signature check in memory.
- Requests carry the token in a header and not in a cookie, so CSRF protection is not needed.

## Failure modes

- **A token is stolen, or an admin is demoted:** the token works until it expires. The two-hour lifetime limits the
  damage.
- **The secret leaks:** anyone can forge tokens. Changing it logs everyone out.
