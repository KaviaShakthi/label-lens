# Label Lens

**Live demo:** https://label-lens-n6ke.onrender.com — free hosting, so the first visit after a quiet period takes about a minute to wake up.

Personalised product-label analysis: photograph a label, check the extracted text, and get an analysis of the
ingredients, marketing claims, suitability for your profile, verified alternatives and packaging disposal.

**Backend:** Spring Boot 4.1 (Java 21), MySQL 8 + Flyway, Spring Security (HttpOnly cookie sessions + CSRF),
Tesseract 5 OCR (Tess4J). **AI:** any OpenAI-compatible Chat Completions provider; Groq is primary, a second
provider is used automatically when Groq fails. **Frontend:** React 19 + Vite 8.
**Verified product data:** Open Food Facts / Open Beauty Facts.

| Scan a label | Check what was read | Personalised result |
|---|---|---|
| ![Scan](docs/scan-start.png) | ![Check the text](docs/scan-review.png) | ![Results](docs/results-desktop.png) |

**Features:** OCR-first label reading with an AI vision fallback · editable text review · ingredient analysis in plain
language · personal suitability check against allergies and preferences · greenwashing check of marketing claims ·
verified alternatives from Open Food Facts / Open Beauty Facts · packaging disposal guide · scan history.

---

## 1. Architecture

```
Browser (React SPA)
  │  LL_SESSION cookie (HttpOnly, SameSite) + XSRF-TOKEN cookie / X-XSRF-TOKEN header
  ▼
Spring Boot :8080 ── serves the React build in production (single origin)
  ├── /api/extractions ─► image validation ─► Tesseract OCR ─(only if OCR fails)─► vision LLM
  ├── /api/analyze ────► validation ─► rate-limit slot (MySQL) ─► LLM router ─► validation ─► MySQL
  ├── LLM router: primary (Groq) ──(429 / 5xx / timeout / outage)──► secondary provider
  ├── MySQL 8 (schema managed by Flyway)
  └── Open Food Facts / Open Beauty Facts (alternatives, barcode lookup)
```

Two separate stages per scan:

1. **Extraction** – `POST /api/extractions` (multipart `image`, `role=label|packaging`)
   * Validation: size limit (`MAX_IMAGE_SIZE`), real format from the file signature (JPEG/PNG/WEBP), the image must
     decode completely (truncated files are rejected), pixel limit, minimum size, not blank; EXIF orientation applied.
   * **OCR first:** Tesseract with standard preprocessing, then an enhanced pass (Otsu threshold). A quality gate
     checks the amount of text, garbled characters and confidence (`OCR_MIN_CONFIDENCE`).
   * **Vision fallback only when OCR fails:** the photo goes to a *vision* model (primary first, then secondary).
     A provider without a vision model never receives images. The model is told to transcribe verbatim and mark
     unreadable words `[?]`.
   * Both fail → `422 EXTRACTION_FAILED` (asks for a clearer photo or typed text). Vision reader only busy →
     `503 VISION_UNAVAILABLE` with `Retry-After`.
   * The result (method `ocr`/`vision`, OCR status and confidence, product name, ingredients, nutrition,
     allergens, warnings, manufacturer, other text) is kept for 24 h in `label_extractions`.
2. **Review** – the user corrects the text. Nothing has been sent to the analysis model yet.
3. **Analysis** – `POST /api/analyze` (text + `extractionIds`, no images): validation → upload ownership check →
   one-per-minute slot → relevant profile fields → LLM (text only) → JSON validation, grounding against the label
   text, safety-language filter, deterministic allergen check → saved → `201`. Verified label text and AI
   interpretation are shown separately in the UI.

| Package (`label-lens-backend/src/main/java/com/labellens/label_lens_backend`) | Responsibility |
|---|---|
| `extraction` | `ImageValidator`, `ImageProcessing`, `ExtractionService`, `VisionExtractionService`, `LabelTextParser`, `OcrQualityEvaluator`, upload limiter |
| `extraction.ocr` | `OcrEngine` interface (replaceable), `TesseractOcrEngine`, `DisabledOcrEngine`, selected by `OCR_ENGINE` |
| `ai.llm` | `LlmProvider` interface, `OpenAiCompatibleProvider`, `LlmRouter` (ordered fallback, cooldowns, limited retries) |
| `ai` | prompt, `AnalysisService`, `AnalysisResponseParser`, `EvidenceMatcher`, `AllergenMatcher`, `SuitabilityGuard`, `SafetyLanguage` |
| `scan` | `AnalyzeController`, `ScanService`, `AnalysisRateLimiter`, scan history |
| `auth`, `profile` | users (BCrypt), cookie sessions (token hashes only), CSRF, login throttling, account; preferences |
| `products` | Open Food Facts / Open Beauty Facts client, verified alternatives |
| `migration` | `H2ToMySqlMigrator` (one-off copy of the old H2 data) |
| `common`, `config` | `ApiError` + global exception handler, input sanitising, request IDs, security headers, CORS, typed properties, health indicators |

---

## 2. Configuration and secrets

All secrets come from environment variables. The React app never receives a key.

* **Local:** copy `label-lens-backend/.env.example` to `label-lens-backend/.env` (git-ignored, loaded
  automatically when you start the backend from `label-lens-backend`), or set the variables in your shell or IDE.
* **Production:** set them in your hosting platform's environment settings (Render: service → Environment).

| Variable | Needed | Notes |
|---|---|---|
| `GROQ_API_KEY` | yes | Create a **new** key at console.groq.com (see the security note below) |
| `GROQ_MODEL` | yes | Text model for analysis (must support JSON mode). Tested: `qwen/qwen3.8-27b` |
| `GROQ_VISION_MODEL` | recommended | Image-capable model for the OCR fallback. Tested: `qwen/qwen3.8-27b`. Blank = no images sent to Groq |
| `FALLBACK_LLM_API_KEY` | optional | Secondary provider key. Blank = no fallback |
| `FALLBACK_LLM_MODEL` | with key | Secondary text model |
| `FALLBACK_LLM_VISION_MODEL` | optional | Secondary image-capable model (blank = never send images to it) |
| `FALLBACK_LLM_BASE_URL` | optional | Default: Google Gemini's OpenAI-compatible endpoint. Any OpenAI-compatible `/chat/completions` URL works |
| `FALLBACK_LLM_PROVIDER_NAME` | optional | Name shown in logs and in "Evidence" (e.g. `gemini`) |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | yes | MySQL 8, e.g. `jdbc:mysql://localhost:3306/labellens?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&characterEncoding=UTF-8` (local) |
| `OCR_ENGINE` | default `tesseract` | `none` skips OCR (vision only) |
| `TESSDATA_PATH` | default `./tessdata` | Folder containing `eng.traineddata` (use forward slashes) |
| `MAX_IMAGE_SIZE` | default `8MB` | Per-photo upload limit |
| `ANALYSIS_RATE_LIMIT_SECONDS` | default `60` | One analysis per user per interval |
| `ANALYSIS_RATE_LIMIT_REFUND_ON_FAILURE` | default `false` | `true` = an AI outage doesn't use up the user's slot |
| `SPRING_PROFILES_ACTIVE` | `dev` / `prod` | `prod` enables Secure cookies, HSTS and requires all DB settings |
| `CORS_ALLOWED_ORIGINS` | dev only | Only needed when the SPA is served from another origin |
| `AUTH_COOKIE_SECURE` | prod `true` | Must be `false` on plain `http://localhost` |
| `PRODUCT_LOOKUP_USER_AGENT` | recommended | Contact string required by the Open Food Facts API etiquette |

Other tunables (timeouts, retries, OCR thresholds, pool sizes, CSP) are listed with defaults in
`label-lens-backend/src/main/resources/application.properties`.

---

## 3. Run locally (Windows)

Requirements: JDK 21+, Node 20+, MySQL 8.0+.

```powershell
# 1. Database (once, in the MySQL client)
#    CREATE DATABASE labellens CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
#    CREATE USER 'labellens'@'localhost' IDENTIFIED BY '<password>';
#    GRANT ALL PRIVILEGES ON labellens.* TO 'labellens'@'localhost';

# 2. Backend
cd label-lens-backend
.\scripts\download-tessdata.ps1         # OCR language data (~15 MB) into .\tessdata
Copy-Item .env.example .env              # then fill in GROQ_*, DB_* (and FALLBACK_* if you have one)
.\mvnw.cmd spring-boot:run               # Flyway creates the schema; http://localhost:8080/api/health

# 3. Frontend (new terminal)
cd label_lens\label-lens-react
npm install
npm run dev                              # http://localhost:5173 (proxies /api to :8080)
```

Windows uses the Tesseract libraries bundled with Tess4J. On Linux/macOS install Tesseract 5 (`apt install
tesseract-ocr` / `brew install tesseract`); the Docker image already does this.

**Existing H2 data:** copy it into MySQL once with the migrator, see [docs/MYSQL_MIGRATION.md](docs/MYSQL_MIGRATION.md).

---

## 4. Production deployment

1. Provide a managed MySQL 8 database (TLS on: `sslMode=VERIFY_IDENTITY` in `DB_URL`). Flyway migrates it at startup.
2. Build one image containing the React build, the backend and Tesseract:
   `docker build -t label-lens .` then `docker run -p 8080:8080 --env-file prod.env label-lens`
   (`prod.env` holds the variables from section 2; keep it out of Git). On Render, `render.yaml` describes the
   same Docker service; enter the secret values in the dashboard.
3. Required in production: `SPRING_PROFILES_ACTIVE=prod`, `DB_*`, `GROQ_API_KEY`, `GROQ_MODEL` (+ `GROQ_VISION_MODEL`,
   `FALLBACK_*` recommended).
4. Terminate HTTPS at the platform or reverse proxy. The app honours `X-Forwarded-*` headers, sets Secure +
   HttpOnly + SameSite=Lax session cookies and HSTS in `prod`, plus CSP, frame, referrer and permissions headers.
5. Serve the SPA from the same origin (the Docker image does). If you must host it elsewhere, set
   `CORS_ALLOWED_ORIGINS` and use one parent domain so cookies stay first-party.
6. Health checks: `/actuator/health` (database, OCR, LLM configuration), `/actuator/health/liveness` and
   `/actuator/health/readiness`. Other actuator endpoints are blocked.
7. Logs carry a request ID (`X-Request-Id`); API keys, passwords and session tokens are never logged.

The analysis rate limit is enforced in MySQL, so it holds across several instances. The upload limiter
(`EXTRACTION_RATE_LIMIT_PER_MINUTE`) is per instance.

### Free deployment (Render + TiDB Cloud)

Everything below has a free plan and needs no credit card.

| Part | Service | Free plan |
|---|---|---|
| App (Docker) | [Render](https://render.com) web service | 512 MB RAM, 0.1 CPU, sleeps after 15 min idle (first visit then takes about a minute) |
| Database | [TiDB Cloud Starter](https://tidbcloud.com) | MySQL-compatible, 5 GiB, TLS on port 4000 |
| AI | [Groq](https://console.groq.com) | per-model rate limits |

1. **Database:** create a TiDB Cloud Starter cluster (region close to the app, e.g. Singapore). Under *Connect*,
   copy the host, user and generated password. `DB_URL` is
   `jdbc:mysql://<host>:4000/labellens?sslMode=VERIFY_IDENTITY&createDatabaseIfNotExist=true&connectionTimeZone=UTC&characterEncoding=UTF-8`.
2. **App:** on Render choose *New → Blueprint*, select this repository and enter the values `render.yaml` asks for
   (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `GROQ_API_KEY`, optional fallback provider). The first build takes
   about 10–15 minutes; Flyway creates the tables on the first start.

The free plan's 0.1 CPU is too little for Tesseract, so `render.yaml` sets `OCR_ENGINE=none`: photos are read
by the AI image reader directly, and the app still labels that text as AI-read for the user to check. On an
instance with 1 CPU / 1 GB or more, set `OCR_ENGINE=tesseract` to restore OCR-first reading.

---

## 5. API

`GET /api/auth/csrf`, `POST /api/auth/register|login|logout`, `GET /api/auth/me`, `PUT /api/account`,
`PUT /api/account/password`, `POST /api/account/logout-all`, `DELETE /api/account`, `GET|PUT|DELETE /api/profile`,
`POST /api/extractions`, `POST /api/extractions/{id}/vision`, `POST /api/analyze`, `GET /api/analyze/rate-limit`,
`GET /api/scans`, `GET /api/scans/stats`, `GET|DELETE /api/scans/{id}`, `DELETE /api/scans`,
`POST /api/scans/{id}/alternatives`, `GET /api/products/lookup`, `GET /api/health`, `GET /actuator/health`.

Errors use one JSON shape: `{status, error, code, message, retryAfterSeconds?, fieldErrors?, path, timestamp}`.
Important codes: `IMAGE_TOO_LARGE` 413, `UNSUPPORTED_IMAGE_TYPE` 415, `IMAGE_CORRUPTED` 400,
`EXTRACTION_FAILED` 422, `VISION_UNAVAILABLE` 503, `ANALYSIS_RATE_LIMITED` 429 (+ `Retry-After`),
`AI_RATE_LIMITED` 429, `AI_UNAVAILABLE` 503, `AI_TIMEOUT` 504, `AI_INVALID_RESPONSE` 502, `CSRF_INVALID` 403.

---

## 6. Tests

* Backend: `.\mvnw.cmd test` – 76 tests (unit, MockMvc integration with fake LLM servers, real Tesseract OCR).
  The 3 MySQL tests run when `TEST_MYSQL_URL`, `TEST_MYSQL_USERNAME` and `TEST_MYSQL_PASSWORD` point to an empty
  test schema: `.\mvnw.cmd test -Dtest=MySqlIntegrationTest`.
* Frontend: `npm run lint`, `npm run build`.
* Browser end-to-end (Playwright + Chrome) scripts used during development are in `test-assets/ui-tests/`
  (git-ignored).

---

## 7. Limitations

* OCR accuracy depends on the photo; curved, glossy or sideways labels fall back to the AI reader, which can also
  misread or skip a line. The review step exists for that reason. HEIC photos are not supported (JPEG/PNG/WEBP only).
* On a small machine Tesseract takes 10–45 s per photo; two passes run when the first is poor.
* Groq free-tier limits apply (on the tested key: 8,000 tokens/min, per-model output limits and a daily request
  cap). The fallback provider absorbs short outages; when both are limited users get a clear 429/503.
* The secondary provider was tested with a second Groq model; the default Gemini endpoint is untested without a key.
* Allergen matching uses a synonym list, not an exhaustive allergen database. Alternatives come from community
  databases and can be outdated; prices and availability are not checked. Packaging advice never asserts local
  acceptance.
* The Dockerfile has not been built on this machine (Docker was not running).

---

## 8. Change history

**Production upgrade (this version).** MySQL + Flyway (H2 kept read-only for migration only), backend OCR-first
extraction with vision fallback (replaces in-browser Tesseract.js and photo-to-LLM analysis), provider-independent
LLM layer with automatic fallback, one analysis per minute enforced atomically in MySQL, image/input validation,
HttpOnly cookie sessions with CSRF protection (replaces bearer tokens in `localStorage`), production profile,
security headers, health checks, Docker/Render files, all secrets in environment variables only.

**First upgrade.** Fixed the LLM result never reaching the UI (Jackson 2 `JsonNode`s serialised by Boot's
Jackson 3), aligned prompt schema and UI, added server-side validation of AI output, consistent error model,
authentication and per-user history, profile personalisation, greenwashing, verified alternatives, packaging
guide and the UI redesign. The original source is backed up in `_backup_before_upgrade_2026-12-18/`.
