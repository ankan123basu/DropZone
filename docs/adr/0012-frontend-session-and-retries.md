# 0012. Frontend session, retries and lost replies

**Status:** Accepted
**Date:** 2026-12-13

## Context

During a rush, requests time out and people reload the page. The browser must not buy or pay twice, and must not tell a
buyer "sold out" when they got the last pair.

## Decision

- **One key per press.** Pressing Buy or Pay creates an `Idempotency-Key`. It stays in the tab's session storage until
  the server gives a final answer, so automatic retries, "Try again" and a page reload all repeat the same purchase.
- **Retry only what is unclear.** A missing reply or a 5xx is retried three times with growing, random pauses. Any other
  error is final. After a rate limit the key is kept, because nothing was processed.
- **Look for the order.** While an outcome is unclear, the page asks for the user's orders. If the purchase worked, the
  order appears even though every reply was lost.
- **The access token is in local storage**, so that a login survives a reload and covers all tabs. The server checks
  every request. Hiding the admin pages is only for convenience.
- **The server's clock drives the countdowns**, taken from the `Date` header.
- **No router library.** Seven pages need about 40 lines on top of the browser's history API.

## Alternatives considered

- **A cookie that scripts cannot read:** safer against stolen tokens, but needs CSRF protection and changes the API.
- **Keeping the token in memory:** every reload would log the user out in the middle of a drop.

## Consequences

- A script injected into the page could read the token. React escapes all text, the site loads no third-party scripts,
  and a token ends after two hours.

## What a browser test changed

In the first version, a buyer took the last pair but all replies were lost. The live stock then showed 0, and the page
said "Sold out" while the pair was waiting for payment. An unclear purchase now comes before the sold-out message.

## Failure modes

- **Session storage is cleared while an outcome is unclear:** the next press has a new key. The per-user limit in Redis
  still stops a second pair in a drop with one pair per person.
- **The order takes long to appear:** the page says that the pair is reserved and where to find the order later.
