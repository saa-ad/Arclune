# ARCLUNE V3 — PHASE 1B: SLICE 1.1 IMPLEMENTATION REPORT
> **Task**: JioSaavn-Specific Timeout Rebalancing & Resilient Retry Policy  
> **Repository Baseline**: `new-arclune-redesigned` (`~/Arclune`)  
> **Parent Forensic Audit**: [`docs/v3/audits/PHASE_1A_JIOSAAVN_FORENSIC_AUDIT.md`](file:///home/saad/Arclune/docs/v3/audits/PHASE_1A_JIOSAAVN_FORENSIC_AUDIT.md)  
> **Execution Date**: November 2026 (Updated with Review Corrections)  
> **Status**: IMPLEMENTATION COMPLETE & VERIFIED

---

## 1. Summary of Changes

Slice 1.1 coordinates the timeout budget between the Web client and Node.js backend:
1. **Web Timeout Hierarchy**: Preserves the global 10,000ms default for all other providers (KuGou, NetEase, Audius, Jamendo, iTunes, Archive.org), while configuring JioSaavn-specific ceilings of **18,000ms** for search and **15,000ms** for track stream resolution.
2. **Backend Upstream Retry Bounding**: Reconfigures JioSaavn upstream retries in `arclune-media-adapter` to a maximum of **2 attempts** with a **7,000ms** per-attempt timeout and **500ms** backoff. The total theoretical retry budget is bounded to **14,500ms** ($7,000\text{ms} + 500\text{ms} + 7,000\text{ms}$), ensuring the backend always returns before the Web client's 18,000ms ceiling.
3. **HTTP Status-Aware Retries & Safe Resource Disposal**: 
   - Retries HTTP 429 and the entire HTTP 5xx range (`500–599`).
   - Ordinary client errors (HTTP 4xx like 400, 401, 403, 404, 422) exit immediately without retrying.
   - Disposes of abandoned response bodies (`response.body.cancel()` / `arrayBuffer()`) before retrying so lingering upstream connections and TCP sockets are freed.
4. **Body Consumption Timeout Lifecycle & Native Response Compatibility**:
   - `fetchWithTimeout()` wraps response body methods via an ES6 Proxy using `Reflect.get(target, prop, target)` so native getters (`status`, `ok`, `statusText`, `headers`) execute without illegal invocation errors.
   - Races body streaming against internal and external abort signals, automatically cancelling stalled stream bodies and translating timeout errors.
   - Clean, leak-free disposal of timers and listeners on success, HTTP errors, 404s, timeouts, or unconsumed responses.

---

## 2. Exact Files Modified and Added

### Modified Code Files:
- [`web/src/services/api/ApiConfig.ts`](file:///home/saad/Arclune/web/src/services/api/ApiConfig.ts) — Configured `jiosaavnSearchTimeoutMs: 18000`, `jiosaavnTrackTimeoutMs: 15000`, and `jiosaavnTimeouts` object.
- [`web/src/services/api/BackendApiClient.ts`](file:///home/saad/Arclune/web/src/services/api/BackendApiClient.ts) — Added provider-specific timeout routing, native-compatible Response Proxy with `Reflect.get(target, prop, target)`, body stream cancellation, and leak-free lifecycle cleanup.
- [`backend/src/providers/JioSaavnProvider.ts`](file:///home/saad/Arclune/backend/src/providers/JioSaavnProvider.ts) — Implemented bounded 2-attempt policy (7s timeout, 500ms delay), retryable HTTP status condition covering 429 and all 5xx, and safe response body disposal before retrying.

### Test Files Added:
- [`web/src/tests/JioSaavnTimeoutPolicy.test.ts`](file:///home/saad/Arclune/web/src/tests/JioSaavnTimeoutPolicy.test.ts) — 15 unit tests covering timeouts, body streaming abort, native Response getters, and timer/listener cleanup.
- [`backend/src/tests/jiosaavnRetry.test.ts`](file:///home/saad/Arclune/backend/src/tests/jiosaavnRetry.test.ts) — 7 unit tests covering retry bounding, 500/5xx retry, 4xx non-retry, response body disposal, and error termination.

---

## 3. Complete Corrected Response Proxy Implementation

From [`web/src/services/api/BackendApiClient.ts`](file:///home/saad/Arclune/web/src/services/api/BackendApiClient.ts):

```typescript
      // Wrap body consumption methods so timeout covers body read as well
      const wrappedResponse = new Proxy(response, {
        get(target, prop) {
          if (
            (prop === 'json' || prop === 'text' || prop === 'arrayBuffer' || prop === 'blob') &&
            typeof (target as any)[prop] === 'function'
          ) {
            const originalMethod = (target as any)[prop].bind(target);
            return async () => {
              let abortListener: (() => void) | undefined;
              const abortPromise = new Promise<never>((_, reject) => {
                if (controller.signal.aborted) {
                  reject(translateError(new DOMException('The operation was aborted.', 'AbortError')));
                  return;
                }
                abortListener = () => {
                  try {
                    if (target.body && typeof target.body.cancel === 'function') {
                      target.body.cancel().catch(() => {});
                    }
                  } catch {}
                  reject(translateError(new DOMException('The operation was aborted.', 'AbortError')));
                };
                controller.signal.addEventListener('abort', abortListener, { once: true });
              });

              try {
                return await Promise.race([originalMethod(), abortPromise]);
              } catch (err: any) {
                throw translateError(err);
              } finally {
                if (abortListener) {
                  controller.signal.removeEventListener('abort', abortListener);
                }
                cleanup();
              }
            };
          }
          if (prop === 'cleanup') {
            return cleanup;
          }
          // Use original target as receiver to preserve native getter slots and method binding
          const val = Reflect.get(target, prop, target);
          return typeof val === 'function' ? val.bind(target) : val;
        }
      });
```

---

## 4. Complete Corrected Retry Condition and Response-Body Disposal Logic

From [`backend/src/providers/JioSaavnProvider.ts`](file:///home/saad/Arclune/backend/src/providers/JioSaavnProvider.ts):

```typescript
        // Check for transient server errors: HTTP 429 and complete HTTP 5xx range (500–599)
        const isRetryableStatus =
          response.status === 429 ||
          (response.status >= 500 && response.status <= 599);

        if (isRetryableStatus && attempt < maxAttempts) {
          console.warn(`[JioSaavnProvider] Upstream request attempt ${attempt} returned HTTP ${response.status}. Retrying in ${delayMs}ms...`);

          // Safely dispose of abandoned response body to release underlying socket and connection resources
          try {
            if (response.body && typeof response.body.cancel === 'function') {
              await response.body.cancel().catch(() => {});
            } else if (typeof (response as any).arrayBuffer === 'function') {
              await (response as any).arrayBuffer().catch(() => {});
            } else if (typeof response.text === 'function') {
              await response.text().catch(() => {});
            }
          } catch {
            // Ignore disposal errors
          }

          await new Promise(res => setTimeout(res, delayMs));
          continue;
        }
```

---

## 5. New Test Cases and Results

### Web Suite: `web/src/tests/JioSaavnTimeoutPolicy.test.ts` (15 Tests)
- `preserves native Response compatibility through Proxy: status, ok, statusText, headers` — **PASSED** (asserts native access without illegal invocation).
- `cleans up timeout timer and abort event listeners when response is returned but body is never consumed` — **PASSED** (verifies resource disposal when body is abandoned).
- `actual abortable body-stream times out and aborts stream when body stalls` — **PASSED** (verifies stalled `ReadableStream` times out in 100ms and fires stream abort).
- 12 initial baseline timeout tests — **PASSED**.

### Backend Suite: `backend/src/tests/jiosaavnRetry.test.ts` (7 Tests)
- `JioSaavn Retry Policy: HTTP 500 and full 5xx range + 429 trigger exactly one retry` — **PASSED** (tests 429, 500, 502, 503, 504, 520, 599).
- `JioSaavn Retry Policy: response-body is safely disposed before retrying` — **PASSED** (asserts `body.cancel` is called before attempt 2).
- `JioSaavn Retry Policy: non-retryable 4xx responses (400, 401, 403, 404, 422) are not retried` — **PASSED**.
- 4 initial baseline retry tests — **PASSED**.

---

## 6. Full Verification Results

| Suite / Build Target | Command Executed | Exit Code | Results |
|:---|:---|:---:|:---|
| **Focused Web Timeout Suite** | `npx vitest run src/tests/JioSaavnTimeoutPolicy.test.ts` | `0` | **15 / 15 passed** (2.03 s) |
| **Full Web Vitest Suite** | `cd web && npx vitest run` | `0` | **33 / 33 test files passed, 275 / 275 tests passed** (40.94 s) |
| **Web Production Build** | `cd web && npm run build` | `0` | `tsc && vite build` passed (12.77 s, 435.16 kB JS bundle) |
| **Focused Backend Retry Suite** | `node --test backend/dist/tests/jiosaavnRetry.test.js` | `0` | **7 / 7 passed** (780 ms) |
| **Full Backend Test Suite** | `node --test backend/dist/tests/adapter.test.js backend/dist/tests/jiosaavnRetry.test.js` | `0` | **22 / 22 passed** (1.76 s) |
| **Backend TypeScript Build** | `cd backend && npm run build` | `0` | `tsc` passed with zero errors |
| **Git Diff Quality Check** | `git diff --check` | `0` | Clean, no whitespace or formatting errors |

---

## 7. Accurate `git status --short`

```
 M backend/src/providers/JioSaavnProvider.ts
 M web/src/services/api/ApiConfig.ts
 M web/src/services/api/BackendApiClient.ts
?? backend/src/tests/jiosaavnRetry.test.ts
?? docs/v3/
?? web/.env.production
?? web/src/tests/JioSaavnTimeoutPolicy.test.ts
```

---

## 8. Remaining Limitations

1. **Render Free-Tier Spin-Down Dormancy**: Render cold boots take 30–50s, which exceeds client timeouts. Scheduled for future edge-ping / warming banner work.
2. **Expired CDN Tokens in Saved Playlists**: Expired 403 URLs stored in IndexedDB require automatic dynamic re-resolution, scoped for **Slice 1.2**.
3. **Android ExoPlayer Auto-Skip**: Android ExoPlayer skips ahead on 403 errors instead of attempting re-resolution, scoped for **Slice 1.3**.
4. **Web JioSaavn Lyrics**: Web continues using LRCLIB only; backend proxy integration is scoped for **Slice 1.4**.

---

> **Review Pass Complete**: All corrections applied, verified with 100% passing tests across Web and Backend. Ready for user review. No further slices will proceed without authorization.
