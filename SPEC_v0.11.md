# REST Service Comparator — Specification v0.11

Spring Boot app that calls two versions of a REST service (or reads two JSON documents) and reports the
**semantic** differences between them. *Source* is the reference; *target* is what is checked against it.
The report says what differs, never which side is right.

## 1. What is new in 0.11
**Ignore duplicate elements in arrays**, as an option that can be switched on or off.

| # | Change |
|---|--------|
| 1 | New option **`ignoreDuplicates`** (`true` / `false`): identical elements of one array count once, so `["a","a","b"]` equals `["a","b"]`. Query parameter on every endpoint, default `comparison.ignore-duplicates` (`false`: nothing changes unless it is switched on), a select in the viewer, stated in the report summary |
| 2 | Per path, how many duplicates were ignored: `sourceDuplicatesIgnored` / `targetDuplicatesIgnored` (only when something was ignored), shown by the viewer on the overview and on the path page |
| 3 | **Fix**: the `comparison.*` section of the configuration (`type-matching`, `null-matching`, `array-order`, `id-properties`, `ignore-paths`, `unordered-arrays`) was silently ignored since 0.5, so the defaults were always used. It is read again; a test binds every setting |
| 4 | Version `0.11.0` (Maven, OpenAPI info) |

0.10.1: *Open source and target in two tabs* fixed for browsers that allow one pop-up per click. 0.10: durations per
service (see `SPEC_v0.10.md`). 0.9: simpler start page, mismatch totals, tabs, URLs called. 0.8: report viewer,
`targetPath`, saved reports API. 0.7: property-level detail, headers, layers. 0.6: folder per path. 0.5:
order-insensitive arrays, `location`. Older: 0.4 upload, 0.3 `nullMatching`, 0.2 `typeMatching`, 0.1 `/compare/custom`,
Swagger.

## 2. Stack
Spring Boot 3.5.x, Java 17, Maven. Standard Spring Boot features, `RestClient`, Jackson `JsonNode`; plus
`springdoc-openapi-starter-webmvc-ui` 2.8.x (Swagger UI). No diff library, no WebFlux. Records preferred.

## 3. Configuration (`application.yml`)
```yaml
spring.servlet.multipart: { max-file-size: 50MB, max-request-size: 100MB }   # /compare/files uploads
source_service: { base-url: ..., client-id: ${CLIENT_ID}, client-secret: ${CLIENT_SECRET},
                  connect-timeout: 5s, read-timeout: 30s, trusted-base-urls: [],
                  headers: { }                # optional, e.g. { Authorization: "Bearer ${SOURCE_TOKEN}" }
target_service: { base-url: ..., connect-timeout: 5s, read-timeout: 30s,
                  headers: { } }              # optional, same
paths: [ /customers/42/orders, /products/1001 ]      # relative, appended as written, no templating
output: { directory: ./output }                      # where live runs save responses
comparison:                                          # defaults for every endpoint
  type-matching: STRICT          # STRICT | LENIENT
  null-matching: STRICT          # STRICT | LENIENT
  array-order: UNORDERED         # UNORDERED (default) | ORDERED  -> default of orderStrict
  ignore-duplicates: false       # default of ignoreDuplicates: identical elements of one array count once
  id-properties: [id, uuid, guid, key, code, sku]    # candidate ids, in priority order
  ignore-paths: []               # e.g. $.generatedAt, $.items[*].id
  unordered-arrays: []           # e.g. { path: $.items, key: sku }  (explicit id per path)
```
Bound with `@ConfigurationProperties`. Per-request query parameters override the `comparison.*` defaults.

## 4. Comparison rules
Applied identically by all endpoints. One recursive comparator, options passed as one `CompareOptions` record
(`typeMatching`, `nullMatching`, `orderStrict`, `idProperties`, `ignoreDuplicates`; unset = configured default).

### 4.1 Value rules
- Object property order is ignored. Numbers compare by value (`1` == `1.0`).
- `ignore-paths` (and everything below) are skipped. `[*]` = any index, `.*` = any property.
- A missing document is *absent*: absent vs present → `MISSING_IN_*` at `$`.

### 4.2 Choosing the difference type
Evaluated top to bottom for each pair of values at the same place:

| Situation | Type |
|-----------|------|
| present on one side only | `MISSING_IN_SOURCE` / `MISSING_IN_TARGET` |
| **either side is `null`, the other is not** (scalar, object or array) | **`VALUE_MISMATCH`** |
| different JSON kinds (number/string/boolean/object/array) and no conversion applies | `TYPE_MISMATCH` |
| same kind (or converted under `LENIENT`), different content | `VALUE_MISMATCH` |
| HTTP status codes differ (live comparison) | `STATUS_MISMATCH` at `$status` |

### 4.3 `typeMatching`
- `STRICT`: `11` vs `"11"` → `TYPE_MISMATCH`.
- `LENIENT`: a string vs a number/boolean is converted first: `"11"`==`11`, `"1.50"`==`1.5`, `"true"`==`true`;
  `"12"` vs `11` → `VALUE_MISMATCH`; not convertible (`"abc"`, `" 11"`) → `TYPE_MISMATCH`.
  Also applies to id matching (`"id":"1"` pairs with `"id":1`). Reported values are always the originals.

### 4.4 `nullMatching`
- `STRICT`: `{"a":null}` vs `{}` → `MISSING_IN_*` (both directions).
- `LENIENT`: that case is not a difference, at any depth. Only for object properties exactly `null`;
  `null` vs a value (`VALUE_MISMATCH`), missing non-null properties and missing array elements stay reported.

### 4.5 Arrays
`orderStrict` (default `false`, from `comparison.array-order`):
- **`orderStrict=true`**: element *i* of source vs element *i* of target. `[a,b,c]` vs `[a,b,e]` →
  `VALUE_MISMATCH` at `[2]`; extra elements → `MISSING_IN_*`. Paths listed in `unordered-arrays` stay unordered.
- **`orderStrict=false`**: order does not matter. Elements are paired in three steps:
  1. **By id.** The id property is the explicit `key` of the path (`unordered-arrays`) or detected: the first of
     `idProperties` that is present as a scalar, non-null value in **every** element of **both** arrays with
     **unique** values on each side. Paired objects are compared field by field.
  2. **By equality** for what is left (also the only step when no id qualifies, and for scalars).
  3. **By similarity**, only when the array has no usable id: the remaining objects are matched with the most
     similar object of the other side, if they share at least **50%** of their leaf values (`path=value`,
     array positions ignored; Jaccard). Best pairs first; ties are broken on the content of the two objects,
     never on their side. Matched objects are compared property by property.
  4. **Unmatched elements** are reported: an unmatched source element is `MISSING_IN_TARGET`
     (at its source index), an unmatched target element is `MISSING_IN_SOURCE` (at its target index).
     Objects with different ids are never matched by similarity, and neither are scalars.

  Example, `["a","b","c"]` vs `["a","b","e"]`:
  - `$.t[2]: element "c" is in source but has no match in target` (`MISSING_IN_TARGET`)
  - `$.t[2]: element "e" is in target but has no match in source` (`MISSING_IN_SOURCE`)

  Example, no id: `[{"name":"bob","city":"Paris","age":3}]` vs `[{"name":"bob","city":"Paris","age":4}]` →
  one `VALUE_MISMATCH` at `$[0].age` (not a missing + an extra object). Two objects with less than 50% in common
  stay one missing and one extra element. An explicit id (`idProperties`, `unordered-arrays.key`) is still the
  most reliable way to pair objects.
- **Duplicates** (`ignoreDuplicates`, default `false` from `comparison.ignore-duplicates`). Off: elements are compared as
  written, so `["a","a","b"]` vs `["a","b"]` is one `MISSING_IN_TARGET`. On: an element identical to an earlier element
  of the **same array** is left out before the array is compared (the first occurrence is kept), in both documents, at
  every depth, whatever `orderStrict` is. `["a","a","b"]` vs `["a","b"]` is then identical.
  - *Identical* means the same JSON value: property order and number format (`1` and `1.0`) do not matter, and unless
    the order is strict neither does the order inside nested arrays (`[1,2]` and `[2,1]` are duplicates). The type is
    kept (`1` and `"1"` are different, even with `typeMatching=LENIENT`), and `nullMatching` and `ignore-paths` are not
    applied when looking for duplicates. Two objects that only share an id are **not** duplicates.
  - Positions in the report stay the real ones of each document: `jsonPath` and `targetPath` count the removed
    duplicates, so the viewer highlights the right lines.
  - Because duplicates go first, repeated ids can become usable: `[{id:1,..},{id:1,..},{id:2,..}]` (identical first two
    elements) has a unique `id` afterwards, so elements are paired by it and a changed field is named.
  - Each result says how many elements were ignored (`sourceDuplicatesIgnored`, `targetDuplicatesIgnored`, section 5):
    ignoring duplicates can hide a real problem (a service that now repeats rows), so it is always visible.
  - The result is the same when source and target are swapped.
- Swapping source and target yields the mirrored result (types `MISSING_IN_*` exchanged, values exchanged);
  only array indexes differ, since each is relative to its own side. Covered by a randomized test.

## 5. Difference model
```json
{ "jsonPath": "$.orders[0].lines[1].qty",
  "targetPath": "$.orders[0].lines[0].qty",
  "location": "$.orders[id=7].lines[code=X].qty",
  "type": "VALUE_MISMATCH", "source": 1, "target": 2,
  "message": "$.orders[id=7].lines[code=X].qty: source=1, target=2" }
```
- `jsonPath`: exact position (source index for paired elements). Stable, machine-friendly.
- `targetPath`: position of the value in the target document, only when it differs from `jsonPath`. Paired array
  elements can sit at different positions (`jsonPath` `$.items[1].qty`, `targetPath` `$.items[0].qty`);
  `jsonPath` always uses the source position, except for an element that only exists in the target.
- `location`: same path with each array element identified. Omitted when no array is on the path.
  - Element with an id → `[id=7]` (the id property used for pairing, else the first candidate present).
  - Element without id → `[3: name=bob, age=3]` (index + up to 3 scalar fields, values cut at 30 chars).
  - Scalar element → `[2]`.
- `message`: human readable, uses `location` when present. Values are never truncated (objects/arrays as JSON).
  - value: `<location>: source=<v>, target=<v>`; type: `<location>: type differs, source=<v> (number), target=<v> (string)`
  - missing property: `<location>: present in source (<v>), missing in target` / `missing in source, present in target (<v>)`
  - unmatched array element: `<location>: element <v> is in source but has no match in target` (and the target twin)
- `source` / `target` hold the original values, `null` when missing (the `type` tells missing from a real `null`).

## 6. API
All endpoints accept the optional query parameters `typeMatching=STRICT|LENIENT`, `nullMatching=STRICT|LENIENT`,
`orderStrict=true|false`, `idProperties=id,code,...` (comma separated, overrides `comparison.id-properties`),
`ignoreDuplicates=true|false`.
Invalid values → `400`. All return the same report:
```json
{ "summary": { "total": 3, "identical": 1, "different": 1, "errors": 1, "typeMatching": "STRICT",
               "nullMatching": "STRICT", "orderStrict": false, "ignoreDuplicates": false },
  "results": [
    { "path": "/products/1001", "status": "IDENTICAL", "summary": "identical" },
    { "path": "/customers/42/orders", "status": "DIFFERENT", "summary": "2 differences",
      "differenceCount": 2, "byType": { "VALUE_MISMATCH": 1, "MISSING_IN_TARGET": 1 },
      "differences": [ ... see section 5 ... ],
      "sourceUrl": "https://source.example.com/customers/42/orders",
      "targetUrl": "https://target.example.com/customers/42/orders",
      "sourceDurationMs": 37, "targetDurationMs": 426,
      "sourceFile": "20261118-135000/customers_42_orders/source.json",
      "targetFile": "20261118-135000/customers_42_orders/target.json",
      "reportFile": "20261118-135000/customers_42_orders/report.json" },
    { "path": "/customers/43/orders", "status": "ERROR", "summary": "target_service returned HTTP 500" } ] }
```
- `sourceUrl` / `targetUrl` (live comparisons only): the URLs fetched for this path, base URL and path joined by one
  slash; informational, so a result can be checked by hand or with the team. Present on `ERROR` results too (both
  were attempted). No header or credential is ever part of them. Not present for `/compare/files` and `/compare/json`.
- `sourceDurationMs` / `targetDurationMs` (live comparisons only): **the time to extract the JSON** from each service,
  in whole milliseconds, measured by the application around each call: from sending the request until the body has
  been read and parsed (connection, waiting for the service and transfer included, so network and size count).
  - Each call is timed on its own; the two calls of a path are made one after the other.
  - A failed call (timeout, connection refused, HTTP error) is timed until it failed, so a timeout shows roughly the
    read timeout. Both values are present on `ERROR` results too.
  - The first call to a host includes connection set-up: for monitoring, compare several runs rather than one value.
  - Not present for `/compare/files` and `/compare/json` (nothing is called). They are also written in the saved
    `report.json` files (run and path).
- `sourceDuplicatesIgnored` / `targetDuplicatesIgnored` (only with `ignoreDuplicates=true`, and only for a side where at
  least one element was ignored): the number of duplicate elements left out in that document, over all its arrays.
  Elements under `ignore-paths` are not counted. Also in the saved `report.json` files and for `/compare/files` and
  `/compare/json`.
- `status`: `IDENTICAL` | `ERROR` | `DIFFERENT`. One result per path, always with the full list of differences
  (no cap, no truncation). `IDENTICAL` has no `differences`; the summary reports the options actually used.

| Endpoint | Input | Effect |
|----------|-------|--------|
| `POST /compare` | optional `{sourceHeaders?, targetHeaders?}` | calls both services for every configured path, saves responses |
| `POST /compare/custom` | `{sourceBaseUrl, targetBaseUrl, paths[], sourceHeaders?, targetHeaders?}` | same, services/paths/headers from the body; `400` on missing/invalid URL, empty or blank paths, invalid headers |
| `POST /compare/files` | multipart `sourceFile`, `targetFile` | compares two uploaded JSON files in memory; nothing saved. Invalid/empty JSON → `ERROR` result; `400` missing part, `415` not multipart, `413` too large |
| `POST /compare/json` | `{name?, source, target}` (any JSON values, `null` allowed, must be present) | compares inline documents; `400` if `source`/`target` missing |

| `GET /reports/runs` | none | names of the saved run folders, newest first |
| `GET /reports/file?path=` | path relative to `output.directory`, as in `sourceFile`, `targetFile`, `reportFile` | content of a saved `.json` file |

`GET /reports/file` only serves `.json` files below `output.directory`: an absolute path, `..`, `.` or empty
segments, a backslash, a NUL or another extension → `400`; a missing file → `404`; a link leaving the folder is
not followed.

### 6.1 Live comparison (`/compare`, `/compare/custom`)
1. GET `{base}{path}` on both services. Only source calls send `client_id` / `client_secret`; never logged or saved.
2. Failed call / timeout → `ERROR "{service} call failed: {reason}"`; non-2xx without JSON body →
   `ERROR "{service} returned HTTP {code}"`; 2xx with invalid JSON → `ERROR`. An `ERROR` never stops the run.
3. Otherwise compare: status codes (`STATUS_MISMATCH`), then bodies per section 4.
4. Save the run (section 6.2). A save failure is a warning, never fatal.

### 6.2 Saved files (live comparison only)
```
{output.directory}/
  20261120-101500/                    one folder per run (-2, -3 if several runs start in the same second)
    report.json                       the full report of the run (summary + every result)
    customers_42_orders/              one folder per path
      source.json                     response of the source (pretty printed), if it returned JSON
      target.json                     response of the target, if it returned JSON
      report.json                     the result of this path: status, differences, file locations
    products_1001/ ...
```
- Folder name = path without leading `/`, characters outside `[A-Za-z0-9._-]` → `_`, empty → `root`;
  two paths giving the same name get `_2`, `_3`. Nothing is ever overwritten.
- Responses are saved even when the status is not 2xx, as long as the body is JSON. A missing body is not saved.
- Every path gets a `report.json`: `IDENTICAL`, `DIFFERENT` and `ERROR` alike.
- The per-path `report.json` equals the result returned by the API for that path, `sourceFile`, `targetFile`
  and `reportFile` included (names relative to `output.directory`, `/` separators).
- Credentials never appear in any saved file. `/compare/files` and `/compare/json` save nothing.

### 6.3 Credentials and headers
- Configured source client always sends the credentials headers (warning at startup if unset, then no header).
- `/compare/custom`: credentials and `source_service.headers` are sent only if the source URL equals
  `source_service.base-url` or a `trusted-base-urls` entry (trailing `/` ignored, scheme/host case-insensitive);
  never to a target. `target_service.headers` are sent only to `target_service.base-url`.
- **Request headers** (`sourceHeaders` → every call to the source, `targetHeaders` → every call to the target):
  - sent to whatever URL the caller gave, since the caller chose both; they win over configured headers and
    credentials with the same name (case-insensitive: `client_id` can be overridden for one call)
  - valid name (RFC 7230 token), no `Host`, `Content-Length`, `Transfer-Encoding`, `Connection`, `Upgrade`,
    `TE`, `Trailer`, `Expect`; no duplicate names; no CR/LF/NUL in values; at most 20 per side → otherwise `400`
    (the message names the header, never its value)
  - apply to that request only; nothing is stored. Values are never logged, saved in `output.directory`,
    returned in a report or an error, or shown in `toString` (only header names are printed)

## 7. Report viewer (UI)
Static files in `src/main/resources/static` (`index.html`, `css/report.css`, `js/*.js`), served at `/`. No framework,
no build, nothing loaded from the network. Opening it needs no server call: a report can be pasted, dropped or
chosen as a file. The documents of a path are loaded from `GET /reports/file` when the report names saved files.

**Start page.** Three tabs:
- *Two services* (calls `POST /compare/custom`):
  - **Source** and **Target** base URLs (absolute `http`/`https`); URLs used before are suggested.
  - **Paths to compare**: a list with one input per path. Enter adds a line, pasting several lines creates one row
    each, ✕ removes a row.
  - **Headers** (optional, collapsed): name/value rows for the source and for the target; values are hidden while
    typing (a switch shows them).
  - **Options** (collapsed): type matching, null matching, array order, **duplicates in arrays** (Default / Keep, compare
    as written / Ignore, count once), id properties; "Default" sends nothing and uses the server configuration.
  - **Request JSON** (collapsed): the body that will be sent, with header values replaced by `••••`; a box fills the
    form from a pasted request JSON (`sourceBaseUrl`, `targetBaseUrl`, `paths`, `sourceHeaders`, `targetHeaders`).
  - The form is checked while typing and before sending, with the server's rules (URLs, at least one path, header
    names, forbidden and duplicate headers); errors appear under the field and nothing is sent while there are any.
    `Run comparison` shows progress and can be cancelled; a request rejected by the server (`400`) shows its message
    in place and keeps the form. The report opens when done.
- *Two JSON* (calls `POST /compare/json`): a source and a target, each pasted or loaded from a file (choose, or drop it
  on the text area), an optional name (default `inline`), and the same options. Invalid or empty JSON is refused before
  sending. Nothing is called or saved on the services; the result opens with the two documents already available for
  the side-by-side view.
- *Open a report*: described under Input.

The options are shared by the two comparison tabs. "New comparison" and "Compare JSON" in the top bar return to the
start page (the form keeps what was typed); "Back to the report" returns to the report being viewed. Header values
are only typed in the form: they are sent to the services named in the request, never stored by the page and never
shown in a report.

**Duplicates ignored.** When the option is on, the overview shows `ignoreDuplicates true` among the options and, if any
element was ignored, a note with the totals (source, target, number of paths); a path page shows how many elements were
counted once on each side. The side-by-side view always shows the real documents, duplicates included.

**Mismatch total.** The overview opens with the total number of mismatches (all differences of all paths) as a large
figure, the number of paths concerned, how many paths could not be compared (`ERROR`) and the split by type. The same
total is shown in the top bar and next to *Overview* in the sidebar; each path shows its own count. A report without
difference shows `0` in green.

**Input.** The JSON returned by any endpoint (`/compare`, `/compare/custom`, `/compare/files`, `/compare/json`),
a saved `report.json` (run or path), or a saved run chosen in the list. A built-in sample can be tried.

**Pages** (hash routes, so every page can be bookmarked and the back button works):
| Route | Content |
|-------|---------|
| `#/` | overview: options used, tiles (paths, identical, different, errors), donut of path statuses, differences by type, table of paths |
| `#/p/{n}/diff` | one card per difference: type, exact location with the array elements highlighted, source and target value (strings: the changed characters are marked), message, "Show in context" |
| `#/p/{n}/side` | source and target documents side by side, pretty printed with line numbers; previous / next difference |
| `#/p/{n}/raw` | the result of the path as received |
The sidebar lists every path with its status and number of differences, with a text filter and status filters.

**Highlighting.** Each rendered line knows its JSON path. Source side: `MISSING_IN_TARGET` red (−), `VALUE_MISMATCH` and
`TYPE_MISMATCH` amber (≠). Target side: `MISSING_IN_SOURCE` green (+), mismatches amber. A whole missing object is
highlighted on every line it spans. Target lines use `targetPath` (else `jsonPath`), so a moved array element is
highlighted at its own position on each side. The panes scroll together; clicking a highlighted line or using the
buttons jumps to the matching line on both sides. Documents over 20 000 lines are cut with a notice.

**Performance.** Shown only when the report has durations (live runs):
- *Overview, Performance card*: average and total time of the source, of the target, the slowest single call (side and
  path), the target compared with the source on average, then the slowest paths (up to 8, slowest first) with a bar per
  side, the two times and "target 2.4× slower / faster / same speed" (same speed: within 10% or 20 ms). Each row
  opens the path.
- *Table of paths*: a *Time src → tgt* column.
- *Path page*: the time next to each URL (⏱) and a line comparing the two (`Target: 12× slower (+389 ms: 37 ms → 426 ms)`,
  coloured amber when slower and green when faster).
- *Document tab*: the time that document took to get.
Times are formatted as `<1 ms`, `340 ms`, `1.23 s`, `1 min 15 s`.

**Source and target in two tabs.** On a path page, under the title, the called URL of each side is shown with *Copy
URL* and *Open JSON ↗*, and *↗ Open source and target in two tabs* opens both at once; the overview has a *↗ 2 tabs*
button on every row. Each tab (`doc.html`) shows the JSON that service returned: pretty-printed with line numbers, the
title (`Source · /orders/42`), the URL called, *Find* (highlights every matching line, Enter / Shift+Enter move between
matches), *Copy JSON* and *Download*.
- A document saved by a live run opens at its own address (`doc.html?side=…&path=…`, read through
  `GET /reports/file`), so the link can be sent to a colleague who can reach the same server; if the file is gone or the
  path is refused the tab says so.
- A document that only exists in the viewer (JSON comparison, files attached by hand) is requested by the new tab over a
  same-origin `BroadcastChannel` and answered by the viewer tab, so it also works for a tab opened with a plain link and
  survives a reload of the new tab as long as the viewer tab stays open. If the viewer tab was closed, the new tab says
  so.
- A side that returned no document (call failed, no body) has its button disabled.
- **Pop-ups.** Browsers allow one pop-up per click, so two `window.open` calls open one tab. *Open source and target in two
  tabs* is therefore a link: following it opens the target tab (a click on a link is not subject to the pop-up blocker)
  and its click handler opens the source tab with `window.open`. If the browser still refuses a tab, a notice stays on
  screen (until dismissed) with an *Open the source ↗* link that opens it with one more click, and suggests allowing
  pop-ups for the site. *Open JSON ↗* on each side is a plain link too (middle-click and Ctrl/⌘-click work).
- The tab is built with text nodes only (the title and URL come from the address and are treated as text).

**Missing documents.** If a path has no saved documents (inline or uploaded comparisons, or a pasted report), the page
offers to attach the source and target JSON files; the differences tab always works.

**Safety.** The report is untrusted input: the page is built with DOM text nodes only (no `innerHTML`), no inline
script, nothing evaluated. Header values never appear in a report, so they cannot appear in the viewer.

**Other.** Light and dark theme (follows the system, switchable, remembered), responsive down to phone width, print
style, keyboard reachable.

## 8. API documentation
Swagger UI `/swagger-ui.html`, OpenAPI `/v3/api-docs` (info version `0.11`). One tag `Comparison`; every
endpoint has summary, description, ready-to-run example, and documents the four query parameters. Schemas come
from the records; annotations only in the controller and the config class. Switch off with
`springdoc.api-docs.enabled=false`, `springdoc.swagger-ui.enabled=false`. No authentication: do not expose
publicly (nor `/compare/custom`, which calls any URL it is given).

## 9. Structure (layers)
Package `com.example.comparator`, one sub package per layer. A layer only uses the layers on its right:
`controller → service → client / comparator → config → model`.

| Package | Role | Classes |
|---------|------|---------|
| `controller` | HTTP API, request validation, Swagger annotations; no business logic | `CompareController`, `ReportFilesController`, `dto/CustomCompareRequest`, `dto/HeadersRequest` |
| `service` | Use cases: live / file / inline comparison, saving responses and reports | `CompareService`, `FileStorageService` |
| `client` | Calls to the compared services: `RestClient` construction, credentials and headers | `RestClientFactory`, `HttpClientConfig`, `RequestHeaders` (header validation) |
| `comparator` | Pure JSON comparison (no Spring, no I/O apart from its bean definition) | `JsonComparator`, `JsonPath`, `ComparatorConfig` |
| `config` | Configuration properties and shared beans | `ComparatorProperties`, `AppConfig`, `OpenApiConfig` |
| `model` | Immutable records and enums shared by all layers | `CompareOptions`, `CompareReport`, `PathResult`, `Difference`, `DifferenceType`, `ResultStatus`, `TypeMatching`, `NullMatching` |

`RestComparatorApplication` (root package) only starts the application. The viewer is a set of static resources, not a layer. A test (`LayeringTest`) fails the build
when a layer imports a layer it must not depend on. Tests sit in the same package as the class they test.

## 10. Tests (must exist)
- **Comparator**: property order; numbers; ignore paths; each row of 4.2 (notably `"jjj"` vs `null`, `null` vs
  object/array → `VALUE_MISMATCH`); `typeMatching` and `nullMatching` matrices; arrays: strict order, unordered
  scalars, id detection and priority, duplicate/missing ids, `idProperties` override, `unordered-arrays` key,
  equality fallback, similarity pairing (property named, nested property, below 50% stays missing + extra,
  different ids never paired), nested arrays, `a,b,c` vs `a,b,e` in both modes.
- **Identification**: `location` with id, with field description, for scalars, omitted without arrays; message
  wording of 5 for every difference type.
- **Viewer API**: `/reports/runs` lists runs; `/reports/file` returns a saved file; traversal attempts, other
  extensions and unknown files are refused (`400` / `404`); the static pages are served.
- **targetPath**: moved array elements give their target position, omitted when equal to `jsonPath`.
- **Called URLs**: every live result has `sourceUrl` / `targetUrl` (also `ERROR`, also in the saved path report); base
  and path are joined by a single slash, whatever the slashes around.
- **Duplicates**: off by default, on with the parameter or the configuration (and switched off again by a request);
  duplicates count once (scalars, objects with another property order or number format, nested arrays), types and
  elements that only share an id are kept, first occurrence kept also when the order is strict, positions in the report
  are the real ones (`jsonPath`, `targetPath`, `location`), repeated ids usable afterwards, counts per document (not for
  ignored paths, nothing when off), the same result when swapped (randomized swap test with the option), the
  `ignoreDuplicates` parameter on the JSON and file endpoints (`400` on an invalid value), shown in the summary.
- **Configuration**: every `comparison.*` setting is bound (a binding test), defaults kept for what is not set.
- **Durations**: a delayed target (400 ms) gives `targetDurationMs` of at least 380 and a larger value than the
  source; failed calls (timeout, HTTP 500) are timed too; the saved path report carries the values; inline
  comparisons have none.
- **Viewer**: the static pages (also `doc.html`, `js/doc.js`) are served and the script targets `POST /compare/custom` and `POST /compare/json`
  (Maven test). The page logic (form validation, paths list, headers, JSON tab, totals, phone layout, the two document
  tabs (also with the pop-up blocker enabled, order of the tabs, the notice for a refused tab): saved and in-page documents, find, copy, missing side, bad path, hostile title; the performance card, time
  column, speed line, failed call timed, nothing shown for a JSON comparison, phone layout) was also checked by hand in
  a browser; there is no Node or npm in the project.
- **Layering**: `LayeringTest` enforces the dependency directions of section 9.
- **Symmetry**: randomized source/target swap gives the mirrored result for all option combinations.
- **Endpoints** (fake source/target services): full detail, `ERROR` cases, `STATUS_MISMATCH`, saved files,
  credentials only to trusted sources, request headers per side (override, never saved or returned, `400` on
  invalid names/values), one folder per path with `source.json`, `target.json`, `report.json`
  (also for `ERROR` / `IDENTICAL`) and the run `report.json`, file upload cases, inline JSON, every query parameter incl. `400` on
  invalid values and `orderStrict` shown in the summary; Swagger documents the four parameters.

## 11. Done when
`mvn clean verify` passes; the app starts with the sample config; all four endpoints return the report above
with `orderStrict`, `location`, `reportFile` and property-level differences, accept request headers, and write the folder layout of 6.2; Swagger UI runs every example; the viewer at `/` opens a report and highlights differences on both sides; README explains running,
env vars and the Swagger URL.
