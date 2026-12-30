# Sysadmin Anywhere 5.5.1

This maintenance release updates all four application images. Deploy them together and keep the existing JWT secret when upgrading. No database or directory schema changes are required for this patch.

- Directory, Main, Inventory and Incident use Nimbus JOSE + JWT for internal tokens. The shared validator checks HS256 signatures, expiry and the optional not-before time. Signed 5.5.0 session and API tokens with a valid expiry remain supported.
- Main updates Vaadin to 25.3.10, Flow to 25.3.11 and Brotli4j to 1.24.0, including the Linux native library.
- Each Dockerfile updates all installed Alpine packages during the build. Release builds refresh the base and bypass cached package layers.
- The publication workflow retains all four Trivy JSON reports and checks both OS and application package results before pushing any images. Missing reports or HIGH or CRITICAL findings block publication.

See [upgrade and recovery](upgrade-and-recovery.md) for backup and rollback steps. After upgrading, verify sign-in, reuse a valid existing token and check a scheduled report.
