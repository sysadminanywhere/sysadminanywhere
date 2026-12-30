# Sysadmin Anywhere

![GitHub Actions Workflow Status](https://img.shields.io/github/actions/workflow/status/sysadminanywhere/sysadminanywhere/maven.yml)
![Static Badge](https://img.shields.io/badge/version-5.5.1-blue)
![License](https://img.shields.io/badge/license-MIT-green)
![Java](https://img.shields.io/badge/java-21-orange)
![Spring Boot](https://img.shields.io/badge/spring%20boot-4-brightgreen)

A self-hosted web application for managing Microsoft Active Directory, working with FreeIPA and OpenLDAP, and browsing Microsoft Entra ID.

[What's new in 5.5.1](docs/release-5.5.1.md) · [Upgrade and recovery](docs/upgrade-and-recovery.md)

![Sysadmin Screenshot](images/screen.png)

## 🚀 Overview

Sysadmin Anywhere is a Spring Boot and Vaadin application. Set one directory provider per deployment. Users sign in through that provider, and the workspace shows the pages and actions available for it and their application role.

| Provider | Available workspace |
| --- | --- |
| Microsoft Active Directory (default) | Directory administration, domain and security audit, Windows inventory, incidents, reports and integrations |
| FreeIPA | Search users and groups and view direct members. Administrators with FreeIPA permissions can enable or disable individual or selected accounts and change direct group membership for selected users. |
| OpenLDAP | Search for users and groups, open cards with readable LDAP attributes, view schemas, and manage entries and direct group membership for selected users with delegated LDAP access. |
| Microsoft Entra ID | Microsoft sign-in, browsing and optional editing of user and group profiles. User and group cards retrieve basic details by Microsoft Graph ID. |

See [Environment configuration](#environment-configuration) to choose a provider.

## ✨ Key Features

### 📋 Active Directory Management
- **User Management**: Add, edit, delete users with comprehensive attribute support
- **Organization chart** — Browse Active Directory reporting lines and group employees by country and office. Filter by location, department or manager while keeping the management chain visible. [Organization chart guide](docs/user-guide-en.md#47-organization-chart-managementorganization)
- **Bulk User Operations**: Select multiple users and enable or disable their accounts with confirmation
- **Bulk Directory Operations**: Select computers, groups, contacts and printers with checkboxes; change computer account state or delete selected objects in one request with per-object success/failure results
- **Container Bulk Delete**: Delete supported mixed object selections from a container view with protection for system/unknown types
- **Bulk Group Membership**: Add or remove selected users and computers from a target group with confirmation and per-object results
- **Bulk Container Move**: Move selected supported objects to another container with a destination picker, confirmation and per-object results
- **Audit History**: Filter directory changes by object name, DN, action and period, then inspect the available LDAP metadata
- **Application Change Journal**: Review changes made through the application with operator, timestamp and before/after snapshots; entries are stored in a configurable JSON file (credential attributes are redacted)
- **Domain Health**: Check LDAP connectivity, domain controllers, DNS, SYSVOL/NETLOGON SMB reachability, time drift and LDAP certificate expiry
- **Status Indicators**: Disabled user and computer accounts are shown with gray icons in directory tables
- **Group Operations**: Add/remove objects from groups with bulk operations
- **Password Management**: Secure password reset functionality
- **User Photos**: Add and manage user profile pictures
- **CSV and XLSX import** for users and groups in Active Directory, FreeIPA and OpenLDAP, with preview and rollback
- **Templates**: Reusable templates for rapid user provisioning
- **Auditing**: Complete audit trail of all administrative actions
- **Unlimited Objects**: No artificial limits on AD objects

### 🖥️ Remote Computer Management
- **System Control**: Restart and shutdown remote computers
- **Process Monitoring**: View and manage processes on remote systems
- **Service Management**: Monitor and control services across the network
- **Event Viewing**: Access Windows event logs remotely
- **Performance Monitoring**: Real-time computer performance metrics

### 📊 Inventory & Reporting
- **Hardware Inventory**: Browse installed processors, graphics cards, disks, memory and other components by model; see how many computers report each model, open the affected computers, and review additions, removals and serial-confirmed replacements between scans. Routine WMI property updates do not create hardware change events. Removal is recorded only after successful WMI scans; a missing device is an investigation signal, not proof of theft.
- **Software Inventory**: Comprehensive software asset management
- **Incident Management**: Incident tracking and resolution (preview)
- **Directory Reports**: Built-in reports for users, computers, groups, printers and contacts, with sortable previews, CSV and PDF
- **Report Builder**: Choose columns, combine text and date conditions, group matching objects, save presets and export CSV for all five object types
- **Directory Health Reports**: Disabled accounts, password policies, stale objects, missing ownership data and critical objects
- **Security Audit**: Privileged users/groups, service principal names (SPNs), and accounts missing contact or ownership data
- **Inventory Health**: Detect computers that have not been scanned within a configurable threshold and open their details directly
- **Inventory Operations**: Start full or selective scans, monitor progress, cancel a run, retry failed computers, review scan history, filter results and export CSV
- **Inventory Coverage**: Review operating-system distribution, Windows patch coverage, computers without patch data and software records without versions
- **Patch Freshness**: Track the last collected Windows patch date per computer and identify stale patch data using a configurable threshold
- **Software Vulnerability Rules**: Match installed software by name/version (including wildcard versions), show CVE findings and create incidents from the Issues Center
- **Finding-to-Incident Workflow**: Create a confirmed incident from a security or inventory finding with the affected object attached
- **Safe CSV/Excel Import**: Preview user and group rows, validate required fields, import valid rows only, keep per-row errors visible and roll back objects created by the import
- **Webhooks**: Configure signed incident and directory-change notifications with retry delivery
- **Validated LDAP Filters**: Report filters are validated with Apache Directory API 2.1.8
- **Scheduled Reports**: Configure the time zone, weekday and optional SMTP delivery. Download results from run history and compare compatible built-in user report runs
- **Service Reliability**: Retried idempotent service requests, WMI retries, a short circuit breaker, dependency health checks and an administrator-only dependency status page
- **E2E Coverage**: Playwright-based browser checks cover navigation and inventory summary grids; the full scenario is enabled with `e2e.tests.enabled=true`

### Inventory operations and roadmap
- Change the scan schedule from Settings. PostgreSQL retains the cron expression and enabled state. `SCAN_CRON` supplies the initial expression. Settings shows the next run in the scheduler's time zone.
- Assign a stale patch finding to an owner with a due date in Inventory Issues. A complete later scan verifies the assignment if it reports a sufficiently recent patch.
- Add automated NVD/CPE synchronization for vulnerability data (local rules are currently supported)

### 🧭 Onboarding & User Experience
- **Guided Tour**: An onboarding tour introduces the primary navigation, section menu and page content
- **Help Center**: Built-in help page with common tasks, documentation and support links
- **Global Search**: Search users, computers, groups, contacts and printers from one screen; click a result to open its details
- **Themes**: Light and dark themes with persisted user preference
- **Localization**: The interface, help content and reports are translated consistently across all supported languages

### 🤖 Automation & Integration
- **n8n Workflows**: Build automation workflows using n8n integration
- **[Schedule REST API](docs/user-guide-en.md#schedule-rest-api)** for AD, FreeIPA and OpenLDAP. Manage schedules, run reports and download results with an ADMIN session and CSRF protection.
- **API Support**: Scoped, revocable integration tokens, OpenAPI examples, and per-service Swagger UI
- **Monitoring**: Automated monitoring and alerting capabilities

## 🌍 Internationalization

Full multi-language support with professional translations:
- 🇺🇸 English
- 🇩🇪 German
- 🇫🇷 French
- 🇪🇸 Spanish
- 🇵🇹 Portuguese
- 🇮🇹 Italian
- 🇨🇳 Chinese
- 🇯🇵 Japanese
- 🇷🇺 Russian

## 🛠️ Technology Stack

- **Backend**: Spring Boot 4.1.3, Java 21
- **Frontend**: Vaadin 25.3.4
- **Directory Integration**: Apache Directory API 2.1.9
- **Build Tool**: Maven
- **Architecture**: Modular multi-module Maven project
- **Security**: Spring Security with directory authentication or Microsoft Entra ID OpenID Connect
- **Caching**: Spring Cache for performance optimization
- **Dashboard**: Directory totals and lightweight distribution charts appear first; domain health, security audit, account state, inventory health and software-license cards load afterward. Directory, health and audit snapshots are reused for up to one minute. Refresh requests fresh values, and each card links to its detailed page.

### Report Catalog

Built-in reports are grouped by object type. Open a template for a table preview, CSV export and PDF viewing. Use **Reports → Report builder** for a custom CSV report.

- **Users**: administrators, service accounts, users without a manager or email, disabled and locked accounts, password expiration and logon information
- **Computers**: servers, workstations, domain controllers, critical computers, missing DNS or location data and operating system details
- **Groups**: security scopes, empty groups, privileged groups, groups without an owner and critical groups
- **Printers**: all printers, printers without drivers or servers, and color-capable printers
- **Contacts**: all contacts, contacts without email or phone, and contacts with company information

## 📁 Project Structure

```
SysadminAnywhere/
├── main/           # Main application module
├── common/         # Shared utilities and components
├── directory/      # Active Directory integration
├── inventory/      # Hardware/software inventory
├── incident/       # Incident management
├── e2e-tests/      # End-to-end tests
├── docs/           # Documentation and guides
└── docker/         # Docker configuration
```

## 🚀 Quick Start

### Prerequisites

- Docker and Docker Compose
- Access to one supported directory. For Microsoft Entra ID, use an application registration in your tenant.
- Windows computers and a domain account with WMI access for AD inventory and remote operations

### Production Deployment (Recommended)

Sysadmin Anywhere uses a microservices architecture with Docker Compose for production deployment:

See the [upgrade and recovery guide](docs/upgrade-and-recovery.md) before upgrading an existing installation.

1. **Clone the repository**
   ```bash
   git clone https://github.com/sysadminanywhere/sysadminanywhere.git
   cd sysadminanywhere
   ```

2. **Configure environment variables**
   ```bash
   cp docker/prod/.env.example docker/prod/.env
   # Edit docker/prod/.env with your configuration
   ```
   Set `DIRECTORY_PROVIDER` and the connection settings for your directory. See [Environment configuration](#environment-configuration).

3. **Start all services**
   ```bash
   cd docker/prod
   docker compose up -d
   ```

4. **Access the services**
   - **Main Application**: `http://localhost:8080`
   - **n8n Automation**: `http://localhost:5678`
   - **Inventory Service**: `http://localhost:8082` (internal)

### Microservices Architecture

The production deployment includes the following services:

- **sysadminanywhere** - Main web application (Port 8080)
- **directory** - LDAP authentication and directory operations for Active Directory, FreeIPA and OpenLDAP
- **inventory** - Hardware/software inventory service  
- **incident** - Incident management service
- **db** - PostgreSQL database
- **vault** - HashiCorp Vault for secrets management
- **n8n** - Workflow automation platform

### Development Setup

For local development, you can run individual services:

1. **Build all modules**
   ```bash
   ./mvnw clean install
   ```

2. **Start specific service**
   ```bash
   ./mvnw spring-boot:run -pl main          # Main application
   ./mvnw spring-boot:run -pl directory      # Directory service
   ./mvnw spring-boot:run -pl inventory      # Inventory service
   ./mvnw spring-boot:run -pl incident       # Incident service
   ```

### Environment Configuration

Key environment variables in `docker/prod/.env`:

```bash
# Database
DB_NAME=sysadminanywhere
DB_USER=postgres
DB_PASSWORD=your_secure_password

# Active Directory
LDAP_SERVER=dc.example.local
LDAP_PORT=389
LDAP_USE_SSL=false
# Leave false for legacy behavior; set true to validate the LDAP certificate.
LDAP_VERIFY_CERTIFICATE=false
# Optional administrator group DNs (semicolon-separated). Empty uses Domain Admins.
LDAP_ADMIN_GROUP_DNS=
# Optional exact administrator login names (comma-separated).
LDAP_ADMIN_USERS=
# Account allowed to run read-only WMI queries for inventory.
LDAP_WMI_READ_USERS=readonly
# Application-level change journal (JSON)
DIRECTORY_AUDIT_JOURNAL_PATH=/data/change-journal.json
DIRECTORY_AUDIT_JOURNAL_MAX_ENTRIES=10000

# Security
VAULT_TOKEN=your_vault_token
JWT_SECRET=your_jwt_secret

# n8n Automation
N8N_USER=admin
N8N_PASSWORD=your_n8n_password
N8N_API_KEY=your_n8n_api_key

# Scheduled reports and optional SMTP delivery
REPORTS_SCHEDULER_CONFIG_PATH=/data/scheduled-reports.json
REPORTS_SCHEDULER_RUNS_PATH=/data/scheduled-report-runs.json
REPORTS_SCHEDULER_OUTPUT_DIR=/data/scheduled-reports
REPORTS_DIRECTORY_API_TOKEN=
WEBHOOKS_CONFIG_PATH=/data/webhooks.json
API_TOKENS_CONFIG_PATH=/data/api-tokens.json
MAIL_HOST=
MAIL_PORT=587
MAIL_FROM=
MAIL_USERNAME=
MAIL_PASSWORD=
MAIL_SMTP_AUTH=true
MAIL_SMTP_STARTTLS=true
```

To schedule a custom directory report, open **Reports → Report builder**, generate a preview for the selected object type and select **Schedule this report** as an administrator. The schedule saves the preview's report settings and produces a CSV from current directory data. For automatic runs of built-in and custom reports against Active Directory, create an API token with the `directory:read` scope from the main application and set `REPORTS_DIRECTORY_API_TOKEN` on the main service. If a token was created before API tokens retained the issuing sign-in's directory credential context, create a replacement token. **Run now** uses the administrator's current sign-in.

For email delivery, set `MAIL_HOST`, `MAIL_PORT` and the sender address `MAIL_FROM` on Main. If the sender is blank, Main uses `MAIL_USERNAME` when it is a valid email address. Separate recipients with commas. If SMTP rejects the message, the file remains available and the run shows `WARNING`. SMTP acceptance does not guarantee inbox delivery.

For SMTP authentication set `MAIL_USERNAME` and `MAIL_PASSWORD`. Both `MAIL_SMTP_AUTH` and `MAIL_SMTP_STARTTLS` default to `true`. Delivery stops if the server does not offer STARTTLS or certificate verification fails. Set `MAIL_HOST` to a name on the certificate and make sure the JVM trusts the issuing CA. Verify external delivery by comparing the attachment in the test inbox with the saved report.

Report schedules can use an explicit time zone. Weekly schedules can select a weekday. Existing schedules default to the server time zone and Monday. At a daylight saving transition, a missing time moves forward by the offset change and a repeated time uses its first occurrence.

When `LDAP_USE_SSL=true`, certificate validation is disabled by default for compatibility with existing installations. To enable validation, set `LDAP_VERIFY_CERTIFICATE=true` and ensure the issuing CA or controller certificate is available in the JVM truststore. If validation is enabled without a trusted certificate, startup can fail with `PKIX path building failed`.

To enable certificate validation in a container, import the CA certificate into the truststore used by the directory service and then restart it:

```bash
# Replace /path/to/ad-ca.crt with the CA that issued the domain controller certificate.
keytool -importcert -noprompt -trustcacerts \
  -alias sysadmin-ad-ca -file /path/to/ad-ca.crt \
  -keystore /path/to/truststore.p12 -storetype PKCS12 \
  -storepass "changeit"

LDAP_USE_SSL=true
LDAP_VERIFY_CERTIFICATE=true
```

For Docker, mount the truststore into the `directory` container and set
`JAVA_TOOL_OPTIONS=-Djavax.net.ssl.trustStore=/path/to/truststore.p12 -Djavax.net.ssl.trustStorePassword=changeit`.
Keep `LDAP_VERIFY_CERTIFICATE=false` only for isolated legacy environments: trust-any mode is vulnerable to man-in-the-middle attacks.

LDAP login now grants `ROLE_READER` by default. A direct member of `CN=Domain Admins,CN=Users,<domain base DN>` also receives `ROLE_ADMIN`. Override administrator group DNs with `LDAP_ADMIN_GROUP_DNS` (semicolon-separated) or grant exact login names through `LDAP_ADMIN_USERS` (comma-separated). Admin access is required for directory changes, automation, settings, API tokens, and remote commands. Readers can browse directory objects, inventory, incidents, and reports. Group membership is read at login; sign in again after changing it. For the inventory scan account, set `LDAP_WMI_READ_USERS` to its exact login name (for example `readonly`); this permits WMI queries but not remote commands or method invocations. These variables are passed to the Directory container by `docker/prod/docker-compose.yml`.

#### FreeIPA

Choose `DIRECTORY_PROVIDER=FREEIPA` in `docker/prod/.env` to sign in with an existing FreeIPA account. The application opens the FreeIPA users and groups workspace, where both roles can search the directory and view direct group members. FreeIPA and OpenLDAP show up to 100 rows per page. The UI requests up to 1,000 matches and flags incomplete results. The users and groups search APIs accept an optional `limit` from 1 to 1,000 (default 100). Check `limitReached` before treating the returned entries as complete. Changing pages clears bulk selection.

```dotenv
DIRECTORY_PROVIDER=FREEIPA
FREEIPA_BASE_DN=dc=example,dc=test
LDAP_SERVER=ipa.example.test
LDAP_PORT=636
LDAP_USE_SSL=true
LDAP_VERIFY_CERTIFICATE=true
LDAP_ADMIN_GROUP_DNS=cn=sysadminanywhere-admins,cn=groups,cn=accounts,dc=example,dc=test
FREEIPA_READER_GROUP_DNS=cn=sysadminanywhere-readers,cn=groups,cn=accounts,dc=example,dc=test
```

Use the FreeIPA server's certificate hostname for `LDAP_SERVER` and add the FreeIPA CA to the Directory JVM's truststore using the Docker mount and `JAVA_TOOL_OPTIONS` above. When running the services separately, set `DIRECTORY_PROVIDER` for both `main` and `directory`.

Create the configured groups in FreeIPA and add the accounts that should have access. Sign in with the account's FreeIPA username (`uid`). Group membership is evaluated at sign-in. The example admin group is also the default when `LDAP_ADMIN_GROUP_DNS` is empty. Leave `FREEIPA_READER_GROUP_DNS` empty to grant authenticated FreeIPA users read access, or list the permitted reader group DNs separated by semicolons. Members of an admin group also receive reader access. If you also set the UI's `ALLOWED_GROUPS` option, use application role names such as `ROLE_READER` or `ROLE_ADMIN` in FreeIPA mode. Directory reads use the signed-in user's FreeIPA permissions.

Administrators can enable and disable FreeIPA accounts and manage direct membership of local users and nested groups. The changes use the signed-in account through the FreeIPA HTTPS API, so that account also needs the corresponding privileges in FreeIPA. The Directory service uses `https://<LDAP_SERVER>` by default. Set `FREEIPA_API_URL` to the HTTPS origin if you use a different hostname or port for the API. Its certificate must also be trusted by the Directory JVM. FreeIPA's native policies apply to account and membership changes.

Use the default `AD` provider for Active Directory administration.

#### Microsoft Entra ID

Set `DIRECTORY_PROVIDER=ENTRA_ID` for an installation that uses a single Microsoft Entra ID tenant in the global Microsoft cloud. SysadminAnywhere opens the Microsoft sign-in flow and uses delegated Microsoft Graph access. The **Users** and **Groups** pages provide search and direct membership viewing by default.

1. Register a single-tenant **Web** application. Add the redirect URI for the public SysadminAnywhere address, such as `https://sysadmin.example.com/login/oauth2/code/entra`.
2. Add the delegated Microsoft Graph permissions `User.ReadBasic.All` and `GroupMember.Read.All`, then grant tenant consent.
3. Create application roles with values `SysadminAnywhere.Reader` and `SysadminAnywhere.Admin` for users and assign users or groups to a role in the enterprise application. Both roles can browse **Users** and **Groups**. The application uses the signed Entra role claim when users sign in.
4. In `docker/prod/.env`, set `DIRECTORY_PROVIDER=ENTRA_ID`, `ENTRA_TENANT_ID`, `ENTRA_CLIENT_ID`, and `ENTRA_CLIENT_SECRET`. Behind a reverse proxy, set `ENTRA_REDIRECT_URI` to the registered public callback URL. For a separate-services deployment, configure `DIRECTORY_PROVIDER` on both `main` and `directory`. The Entra settings are used by `main`.

**Optional profile editing** is disabled by default. Each setting changes the delegated scopes requested by Main at sign-in for the installation. Grant tenant consent for the corresponding permission before enabling it. Restart Main and sign in again. Only users with the `SysadminAnywhere.Admin` role can submit edits, subject to Graph authorization.

| Setting | Delegated scope when enabled | Supported changes |
|---|---|---|
| `ENTRA_EDIT_USERS=true` | `User.ReadWrite.All` | [Cloud Member users](https://learn.microsoft.com/en-us/graph/api/user-update?view=graph-rest-1.0) — display name, given name, surname |
| `ENTRA_EDIT_GROUPS=true` | `Group.ReadWrite.All` | [Static Microsoft 365 and non-mail-enabled security groups](https://learn.microsoft.com/en-us/graph/api/group-update?view=graph-rest-1.0) — display name, description |

The editor excludes synchronized objects, guest accounts, dynamic groups and role-assignable groups. It checks the current profile before sending changed fields. A concurrent change between the read and PATCH is still possible. The application does not retry writes automatically. To disable editing, reset the corresponding flag, restart Main and review previously granted consent separately.

If `ALLOWED_USERS` is set, use Entra object IDs. If `ALLOWED_GROUPS` is set, use the local role names `ROLE_READER` and `ROLE_ADMIN`. Actual Graph results depend on the signed-in user's Microsoft Graph access. Graph v1.0 can omit service principals from group membership results, and objects with limited access may appear by ID.

#### OpenLDAP

Set `DIRECTORY_PROVIDER=OPENLDAP` for an OpenLDAP directory. The default user class is `inetOrgPerson`. Set `OPENLDAP_USER_OBJECT_CLASS=posixAccount` if users belong to that class. This setting applies to sign-in and search. User and group entries are direct children of their configured bases. Groups use `cn` as their RDN. The workspace supports `groupOfNames` (`member`), `groupOfUniqueNames` (`uniqueMember`), and `posixGroup` (`memberUid`). POSIX members are displayed as login names. Groups configured for application roles require `groupOfNames` with direct DN membership. Operators in a group configured through `LDAP_ADMIN_GROUP_DNS` can change direct membership where LDAP ACLs grant write access to the membership attribute. Open **Directory schema** to search the object classes and attribute types visible to your account. With the OpenLDAP `ppolicy` overlay enabled, **Password policy** shows the individual assignment visible to the operator. Set `OPENLDAP_POLICY_BASE_DN` to the branch containing assignable policies. An operator with write access to `pwdPolicySubentry` can assign or clear an individual policy. With write access to `pwdAccountLockedTime`, an operator can also lock or unlock password sign-in in **Password policy**.

```dotenv
DIRECTORY_PROVIDER=OPENLDAP
LDAP_SERVER=ldap.example.test
LDAP_PORT=636
LDAP_USE_SSL=true
LDAP_VERIFY_CERTIFICATE=true
OPENLDAP_USERS_DN=ou=people,dc=example,dc=test
OPENLDAP_GROUPS_DN=ou=groups,dc=example,dc=test
OPENLDAP_USER_RDN=uid
OPENLDAP_USER_OBJECT_CLASS=inetOrgPerson
OPENLDAP_OU_BASE_DN=
OPENLDAP_LOOKUP_DN=
OPENLDAP_LOOKUP_PASSWORD=
OPENLDAP_POLICY_BASE_DN=
LDAP_ADMIN_GROUP_DNS=cn=sysadminanywhere-admins,ou=groups,dc=example,dc=test
OPENLDAP_READER_GROUP_DNS=cn=sysadminanywhere-readers,ou=groups,dc=example,dc=test
```

Use the server's certificate hostname and add its issuing CA to the Directory JVM's truststore when needed. Users sign in with the value of their entry's RDN. OpenLDAP users need read access to their own `entryUUID`. They sign in again after upgrading from a build that issues tokens without an entry identity. Set `OPENLDAP_USER_RDN=cn` if user entries are named by `cn`. The user creation form uses the configured RDN and profile. Set an initial password with **Reset password** before the new user signs in. Signed-in users can change their passwords with **Change my password** and then sign in again. Set `OPENLDAP_OU_BASE_DN` to an existing branch to enable **Organizational units**. Browse child OUs with **Open** and **Parent**. Operators with LDAP add permission can create an OU under the branch they are viewing. With LDAP Modify DN permission they can also move or rename an OU within the configured branch. Operators with LDAP delete permission can delete empty OUs. Moving a subtree changes its descendant DNs. The OpenLDAP server applies its configured referential integrity rules to references to those DNs. For a separate-services deployment, set `DIRECTORY_PROVIDER` on both `main` and `directory`.

To move entries between OUs, set `OPENLDAP_OU_BASE_DN` to the user or group base or a common ancestor such as `dc=example,dc=test`. This enables subtree search in the covered bases. Keep login names and group names unique throughout each tree. Before moving a user, verify that Directory can locate the user's DN in the destination before sign-in. If anonymous searches are restricted, configure `OPENLDAP_LOOKUP_DN` and supply `OPENLDAP_LOOKUP_PASSWORD` through your deployment's secret settings. Use a dedicated read-only account outside the managed subtree with access to search the login attribute and object class. Directory rebinds as the user before checking roles or performing changes.

Enable server-side referential integrity for `member` and `uniqueMember` before moving referenced entries. Directory uses a single LDAP Modify DN operation and leaves reference updates to the server. POSIX `memberUid` values are unchanged. Verify membership after each move.

Role groups must be direct children of the group base. Enter their DNs separated by semicolons. An admin group grants both roles. Leave the reader groups empty to grant read access to authenticated users. Configure LDAP access so the signed-in user can read their own entry, browse the intended user and group entries, and compare the `member` values of the role groups. Role mapping uses direct membership at sign-in. If `ALLOWED_GROUPS` is set, use `ROLE_READER` or `ROLE_ADMIN`.

The inventory service retries a temporary connection failure to Directory. Configure `DIRECTORY_AUTH_MAX_ATTEMPTS` and `DIRECTORY_AUTH_RETRY_DELAY_MS` if Directory starts more slowly in your environment. A `ConnectException` to `localhost:8081` means the Directory service is not listening at the configured `DIRECTORY_SERVICE` address; start it or point the inventory service to the correct host.

## 📚 Documentation

- **[Official Documentation](https://docs.sysadminanywhere.com)** - Comprehensive user guides and API documentation
- **[User Guide (English)](docs/user-guide-en.md)** - Detailed usage instructions
- **[Руководство пользователя (русский)](docs/user-guide-ru.md)** - Подробная инструкция по работе с приложением
- **[n8n Integration Guide](docs/n8n-integration-guide-en.md)** - Automation workflow setup
- **[API Reference (English)](docs/api-reference-en.md)** - Authentication, service URLs, and request examples
- **[Справочник API (русский)](docs/api-reference-ru.md)** - Аутентификация, адреса сервисов и примеры запросов
- **[OpenAPI Examples](docs/ai-openapi.yaml)** - Machine-readable examples for implemented REST endpoints

## 🔧 Configuration

The application can be configured through Spring Boot properties files. Key configuration areas include:

- Active Directory connection settings
- Security and authentication
- Database configuration (if using external storage)
- Caching settings
- Logging configuration
- Scheduled report storage (`reports.scheduler.*`), the read-only directory token (`REPORTS_DIRECTORY_API_TOKEN`) and optional SMTP delivery (`MAIL_*`)

## 🤝 Contributing

We welcome contributions! Please see our contributing guidelines for details on:

- Bug reporting
- Feature requests
- Pull request process
- Code style guidelines

## 📄 License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

Copyright © 2023 Igor Markin

## 🔗 Related Projects

- **[n8n](https://n8n.io/)** - Workflow automation platform used for advanced automation
- **[Spring Boot](https://spring.io/projects/spring-boot)** - Application framework
- **[Vaadin](https://vaadin.com/)** - Web framework for Java

## 📞 Support

- 📖 [Documentation](https://docs.sysadminanywhere.com)
- 🐛 [Issue Tracker](https://github.com/sysadminanywhere/sysadminanywhere/issues)
- 💬 [Discussions](https://github.com/sysadminanywhere/sysadminanywhere/discussions)

---

**Made with ❤️ for system administrators worldwide**
