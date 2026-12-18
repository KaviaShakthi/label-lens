# Files changed by the production upgrade

Paths are relative to the project folder. Generated from file modification times after the first upgrade,
then classified by hand. Build output, `node_modules`, `test-assets/` and data files are excluded.

## Created (68)

- `.dockerignore`
- `.gitignore`
- `Dockerfile`
- `docs/MYSQL_MIGRATION.md`
- `docs/scan-extraction-failed.png`
- `docs/scan-vision-fallback.png`
- `label-lens-backend/scripts/download-tessdata.ps1`
- `label-lens-backend/scripts/download-tessdata.sh`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/SafetyLanguage.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/llm/LlmConfiguration.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/llm/LlmImage.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/llm/LlmProvider.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/llm/LlmProviderException.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/llm/LlmRequest.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/llm/LlmResponse.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/llm/LlmRouter.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/llm/OpenAiCompatibleProvider.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/auth/SessionCookies.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/common/InputSanitizer.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/common/RequestIdFilter.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/config/ClockConfig.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/config/HealthIndicators.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/config/ImageProperties.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/config/LlmProperties.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/config/OcrProperties.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/config/RateLimitProperties.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/config/SecurityProperties.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/config/SpaForwardingController.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ExifOrientation.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ExtractionController.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ExtractionDtos.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ExtractionRateLimiter.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ExtractionService.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ImageProcessing.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ImageValidator.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/LabelExtraction.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/LabelExtractionRepository.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/LabelFields.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/LabelTextParser.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/OcrAssessment.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/OcrQualityEvaluator.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ValidatedImage.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/VisionExtractionService.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ocr/DisabledOcrEngine.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ocr/OcrEngine.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ocr/OcrEngineConfiguration.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ocr/OcrException.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ocr/OcrResult.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/extraction/ocr/TesseractOcrEngine.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/migration/H2ToMySqlMigrator.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/scan/AnalysisRateLimiter.java`
- `label-lens-backend/src/main/resources/application-dev.properties`
- `label-lens-backend/src/main/resources/application-prod.properties`
- `label-lens-backend/src/main/resources/db/migration/V1__baseline_schema.sql`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/CsrfCookieFlowTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/ExtractionIntegrationTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/MySqlIntegrationTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/RateLimitIntegrationTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/RateLimitRefundPolicyTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/ai/llm/LlmRouterTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/ai/llm/OpenAiCompatibleProviderTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/extraction/ImageValidatorTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/extraction/LabelTextParserTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/extraction/TesseractOcrEngineTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/support/FakeOcrEngine.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/support/TestImages.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/support/TestSessions.java`
- `render.yaml`

## Modified (48)

- `README.md`
- `docs/results-desktop.png`
- `docs/results-mobile.png`
- `docs/scan-review.png`
- `label-lens-backend.zip`
- `label-lens-backend/.env.example`
- `label-lens-backend/.gitignore`
- `label-lens-backend/.idea/workspace.xml`
- `label-lens-backend/pom.xml`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/HealthController.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/LabelLensBackendApplication.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/AllergenMatcher.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/AnalysisPromptBuilder.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/AnalysisResponseParser.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/AnalysisService.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/ai/SuitabilityGuard.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/auth/AccountController.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/auth/AuthController.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/auth/AuthDtos.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/auth/AuthService.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/auth/AuthToken.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/auth/TokenAuthenticationFilter.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/common/GlobalExceptionHandler.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/config/SecurityConfig.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/profile/ProfileDto.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/profile/ProfileService.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/profile/UserProfile.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/scan/AnalyzeController.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/scan/AnalyzeRequest.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/scan/ScanDtos.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/scan/ScanHistory.java`
- `label-lens-backend/src/main/java/com/labellens/label_lens_backend/scan/ScanService.java`
- `label-lens-backend/src/main/resources/application.properties`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/ApiIntegrationTest.java`
- `label-lens-backend/src/test/java/com/labellens/label_lens_backend/ai/AllergenMatcherTest.java`
- `label-lens-backend/src/test/resources/application.properties`
- `label_lens/label-lens-react/.gitignore`
- `label_lens/label-lens-react/package-lock.json`
- `label_lens/label-lens-react/package.json`
- `label_lens/label-lens-react/src/Pages/Account.jsx`
- `label_lens/label-lens-react/src/Pages/Results.jsx`
- `label_lens/label-lens-react/src/Pages/Scan.jsx`
- `label_lens/label-lens-react/src/Pages/results/Sections.jsx`
- `label_lens/label-lens-react/src/Service/api.js`
- `label_lens/label-lens-react/src/context/AuthContext.jsx`
- `label_lens/label-lens-react/src/lib/image.js`
- `label_lens/label-lens-react/src/lib/labelText.js`
- `label_lens/label-lens-react/src/styles/pages.css`

## Deleted (7)

- Backend class `GroqClient` (replaced by `ai/llm/OpenAiCompatibleProvider` + `LlmRouter`)
- Backend class `OcrVisionService` (replaced by `extraction/VisionExtractionService`)
- Backend class `OcrController` and endpoint `POST /api/ocr/vision` (replaced by `POST /api/extractions` and `POST /api/extractions/{id}/vision`)
- Backend class `ImageDataValidator` (replaced by `extraction/ImageValidator`; images are no longer sent to `/api/analyze`)
- Backend class `AiProperties` (replaced by `config/LlmProperties`)
- Frontend `src/lib/ocr.js` (in-browser Tesseract.js OCR, replaced by server OCR)
- Two stale JVM crash logs (`hs_err_pid*.log`) from Tess4J version testing

## Dependencies

Added (backend `pom.xml`): `spring-boot-starter-flyway`, `flyway-mysql`, `mysql-connector-j` (runtime),
`spring-boot-starter-actuator`, `tess4j` 5.16.0 (pinned: 5.21/5.22 crash in `TessBaseAPIInit1` on Windows),
`imageio-webp` and `imageio-jpeg` 3.15.3 (TwelveMonkeys), `spring-boot-starter-security-test` (test),
`exec-maven-plugin` (runs the H2 migrator) and a `maven-jar-plugin` manifest entry (`Enable-Native-Access`).

Changed: `com.h2database:h2` moved from runtime to test scope (used only by tests and the migrator).

Removed (frontend `package.json`): `tesseract.js`.
