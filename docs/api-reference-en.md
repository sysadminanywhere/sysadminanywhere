# Sysadmin Anywhere REST API

OpenAPI examples are in [ai-openapi.yaml](ai-openapi.yaml). The filename is retained for existing links; the file now documents the implemented Directory, Incident, and Inventory REST APIs.

## Service URLs

Local development uses these addresses:

| Service | Base URL | Swagger UI | OpenAPI JSON |
| --- | --- | --- | --- |
| Directory | `http://localhost:8081` | `/swagger-ui/index.html` | `/v3/api-docs` |
| Inventory | `http://localhost:8082` | `/swagger-ui/index.html` | `/v3/api-docs` |
| Incident | `http://localhost:8083` | `/swagger-ui/index.html` | `/v3/api-docs` |

Production URLs depend on the reverse proxy and Docker network. Do not expose internal service ports to the internet without TLS and network restrictions.

## Authentication

In AD, FreeIPA or OpenLDAP mode, obtain a JWT from the Directory service using an account in the configured directory:

```http
POST http://localhost:8081/api/ldap/authenticate
Content-Type: application/json

{"username":"administrator","password":"<password>","service":"main"}
```

The response contains `token`, `username`, and `roles`. Send the token with protected requests:

```http
Authorization: Bearer <token>
```

Regular AD authentication issues a one-hour JWT. Every successful login receives `ROLE_READER`; direct membership in `CN=Domain Admins,CN=Users,<domain base DN>` additionally grants `ROLE_ADMIN`. Configure alternative exact group DNs with `LDAP_ADMIN_GROUP_DNS` (semicolon-separated) or exact login names with `LDAP_ADMIN_USERS` (comma-separated). Readers can use GET endpoints and LDAP search/count; writes require admin. `LDAP_WMI_READ_USERS` grants listed login names read-only `/api/wmi/execute` access for inventory scans, not remote commands or method invocations. Roles are evaluated at login, so sign in again after membership changes. For integrations, use dedicated restricted API tokens from `/settings/api-tokens`: permissions can be limited by service and operation type, and a token can be revoked immediately. The token secret is shown only when created. OpenAPI and Swagger UI endpoints are public.

| Scope | Access |
| --- | --- |
| `directory:read` | Read directory objects, LDAP search, and audit data |
| `directory:write` | Create, update, delete, and bulk-change directory objects |
| `remote:execute` | Remote WMI queries and commands |
| `inventory:read` | Read inventory data and health |
| `incidents:read` | View incidents |
| `incidents:write` | Create, update, and close incidents |

API tokens can live from 1 to 365 days (30 by default). The directory stores only the token's SHA-256 fingerprint; the full secret is returned only at creation. Services check token status with the Directory Service, so revocation takes effect immediately.

## FreeIPA and OpenLDAP endpoints

Use `/api/freeipa` or `/api/openldap` for the corresponding provider. An LDAP JWT with `ROLE_READER` grants access to directory reads. In FreeIPA mode, writes additionally require `ROLE_ADMIN` and corresponding FreeIPA permissions.

| Method and path (after the provider prefix) | Parameters |
| --- | --- |
| `GET /users`, `GET /groups` | Optional `query`. Returns `entries` and `limitReached`. |
| `GET /groups/members` | `group`. Returns direct member DNs or POSIX login names. |
| `GET /users/profile` (OpenLDAP) | Returns the configured `loginAttribute` and user `objectClass`. |
| `POST /users` (OpenLDAP) | JSON body: `login`, `commonName`, plus `surname` for `inetOrgPerson` or `uidNumber`, `gidNumber`, and absolute `homeDirectory` for `posixAccount`. Requires `ROLE_ADMIN` and LDAP add access. The new entry has no password. |
| `POST /groups` (OpenLDAP) | JSON body: `name`, `type` (`NAMES`, `UNIQUE_NAMES`, or `POSIX`), `gidNumber` (required for POSIX), `initialMember` (required DN for DN groups or optional UID for POSIX). Requires `ROLE_ADMIN` and LDAP add access. |
| `PUT /groups/members` (OpenLDAP) | `group`, `add` (query), `member` (JSON body). Requires `ROLE_ADMIN` and LDAP write access. Repeat requests return 204. Removing the last mandatory DN member returns 409. |
| `GET /schema` (OpenLDAP) | Returns the group base subschema DN, `objectClasses`, and `attributeTypes` visible to the caller. Returns 404 when no definitions are visible. |
| `POST /users` (FreeIPA) | `name` (query), `firstName`, `lastName` (JSON body) |
| `PUT /users/email` (FreeIPA) | `name` (query), `email` (JSON body) |
| `PUT /users/password` (FreeIPA) | `name` (query), `password` (JSON body) |
| `DELETE /users` (FreeIPA) | `name` (query) |
| `POST /groups`, `PUT /groups` (FreeIPA) | `name` (query), `description` (JSON body) |
| `DELETE /groups` (FreeIPA) | `name` (query) |
| `PUT /users/status` (FreeIPA) | `username`, `disabled` |
| `PUT /groups/members` (FreeIPA) | `group`, `member`, optional `nestedGroup` |
| `DELETE /groups/members` (FreeIPA) | `group`, `memberDn` |

In Microsoft Entra ID mode, users sign in through the main application and browse the directory through delegated Microsoft Graph access. The LDAP login endpoint is unavailable in that mode. The examples below apply to Active Directory.

## Active Directory Group Policy

`GET /api/ldap/group-policies`. Returns the GPO objects and their metadata from AD. Requires `ROLE_ADMIN`.

`GET /api/ldap/group-policies/links` lists direct links. `GET /api/ldap/group-policies/inheritance?targetDn=...` lists links inherited through the domain and OU hierarchy. The `order` field is the position in the source container's `gPLink` value. Site, security, and WMI applicability are outside this calculation. Both operations require `ROLE_ADMIN`.

`GET /api/ldap/group-policies/target?targetDn=...` returns the target's links and `revision`. For `PUT /api/ldap/group-policies/target/link`, send `targetDn`, `policyDn`, `remove`, `order`, `enabled`, and `enforced` as query parameters and the retrieved `revision` in the JSON body. Reload the target on HTTP 409. For `PUT /api/ldap/group-policies/name`, send `policyDn` as a query parameter and `displayName` in the JSON body. Writes require application administrator access and corresponding AD permissions.

`PUT /api/ldap/group-policies/sections?policyDn=...` accepts JSON containing the original `flags`, `userEnabled`, and `computerEnabled`. `PUT /api/ldap/group-policies/target/inheritance?targetDn=...` accepts the original `options` (the `inheritanceOptions` field from GET, including null) and `blocked`. `GET /api/ldap/group-policies/sysvol?policyDn=...` reports template status and AD and SYSVOL versions. Requires `ROLE_ADMIN`.

## FreeIPA policies

`GET /api/freeipa/password-policies` lists global and group policies and indicates truncation. `GET /api/freeipa/password-policies/effective?username=...` reads a user's effective policy. `POST`, `PUT`, and `DELETE` on `/api/freeipa/password-policies?name=...` manage a group policy. Use `global_policy` as the name to update the global policy. POST and PUT accept a JSON object with FreeIPA attributes, with `cospriority` required on creation. `GET` and `PUT /api/freeipa/kerberos-policy` take an optional `username`. PUT accepts `lifetimeSeconds` and/or `renewableSeconds`. `DELETE /api/freeipa/kerberos-policy/user?username=...` resets user overrides. All operations require `ROLE_ADMIN` and corresponding FreeIPA privileges.

`GET /api/freeipa/hbac/rules` lists HBAC rules and indicates truncation. `POST /api/freeipa/hbac/test` takes `username`, `targetHost`, and `service` in JSON and runs FreeIPA's simulation. The result includes the simulated decision, rule matches, warnings, and errors. Both operations require `ROLE_ADMIN`.

`POST /api/freeipa/hbac/rules?name=...` creates a rule, `PUT` updates its description, and `DELETE` removes it. POST and PUT accept a JSON `description`. New rules use FreeIPA defaults and start with no members. `PUT /api/freeipa/hbac/rules/status` accepts `name` and `enabled`. `GET /api/freeipa/hbac/rules/members?name=...` returns current assignments. `PUT /api/freeipa/hbac/rules/members` accepts `name`, `type`, `value`, and `add`. Assignment types are `USER`, `GROUP`, `HOST`, `HOSTGROUP`, `SERVICE`, and `SERVICEGROUP`. Application administrator access and corresponding FreeIPA permissions are required.

`PUT /api/freeipa/hbac/rules/category` accepts `name`, `category` (`USER`, `HOST`, `SERVICE`), and `all`. FreeIPA rejects a switch that conflicts with explicit assignments. `GET /api/freeipa/sudo/rules` lists sudo rules with descriptions, order, enabled state, and truncation status. Both operations require `ROLE_ADMIN`.

`POST /api/freeipa/sudo/rules?name=...` creates a rule, `PUT` changes the description and order, and `DELETE` removes it. POST and PUT accept JSON with `description` and `order`. `PUT /api/freeipa/sudo/rules/status` accepts `name` and `enabled`. `GET /api/freeipa/sudo/rules/members?name=...` returns direct assignments. `PUT /api/freeipa/sudo/rules/members` accepts `name`, `type`, `value`, and `add`. Supported types are `USER`, `GROUP`, `HOST`, `HOSTGROUP`, `ALLOW_COMMAND`, `ALLOW_COMMAND_GROUP`, `DENY_COMMAND`, `DENY_COMMAND_GROUP`, `RUN_AS_USER`, `RUN_AS_USER_GROUP`, and `RUN_AS_GROUP`. Application administrator access and corresponding FreeIPA permissions are required.

`PUT /api/freeipa/sudo/rules/category` accepts `name`, `category` (`USER`, `HOST`, `COMMAND`, `RUN_AS_USER`, `RUN_AS_GROUP`), and `all`. `GET /api/freeipa/sudo/rules/members` returns the categories set to all in `allCategories`.

`PUT /api/freeipa/sudo/rules/options` accepts `name`, `add`, and a JSON `value`. `GET /api/freeipa/sudo/rules/members` returns the current options in `options`. Adding an existing option or removing an absent option again succeeds.

`GET /api/freeipa/sudo/catalog?catalog=COMMAND|GROUP` lists command or command-group entries. POST, PUT, and DELETE accept `catalog` and `name`; POST and PUT also take a JSON `description`. `GET /api/freeipa/sudo/catalog/group-members?group=...` lists group members. PUT on the same path accepts JSON with `command` and `add`. Commands are stored as FreeIPA entries. Application administrator access and corresponding FreeIPA permissions are required.

## Active Directory password policies

Administrator access is required. `GET /api/ldap/password-policies/domain` reads the domain policy. `GET /api/ldap/password-policies` lists PSOs and direct assignments. `GET /api/ldap/password-policies/resultant?userDn=...` reads the PSO calculated by AD and returns 204 when `msDS-ResultantPSO` is absent. `PUT /api/ldap/password-policies/subjects` takes `policyDn`, `subjectDn`, and `assigned` as query parameters. Users and global security groups in the domain are eligible. Intervals are in seconds. Special AD values that are not durations and unavailable attributes are represented as null.

`POST /api/ldap/password-policies?name=...` creates a PSO from a JSON settings object. `PUT /api/ldap/password-policies?policyDn=...` takes an `expected` settings snapshot and the new `settings` in JSON. `DELETE /api/ldap/password-policies?policyDn=...` deletes a PSO. Settings fields are `precedence`, `minimumLength`, `historyLength`, `complexity`, `reversibleEncryption`, `minimumAgeSeconds`, `maximumAgeSeconds`, `lockoutThreshold`, `lockoutDurationSeconds`, and `lockoutWindowSeconds`. Set `maximumAgeSeconds` to null for an unlimited age. Writes use the current AD user's permissions.

## Examples

### Search Active Directory

`searchScope`: `0` means the base entry, `1` means one level, and `2` means the full subtree.

```http
POST http://localhost:8081/api/ldap/search
Authorization: Bearer <token>
Content-Type: application/json

{"distinguishedName":"DC=example,DC=com","filter":"(objectClass=user)","searchScope":2,"attributes":["cn","mail","sAMAccountName"]}
```

### Page through users

Provide `filters` and `attributes`. Repeat the `attributes` query parameter for each requested attribute:

```http
GET http://localhost:8081/api/users?page=0&size=20&filters=%28objectClass%3Duser%29&attributes=cn&attributes=mail
Authorization: Bearer <token>
```

### Bulk disable users

```http
POST http://localhost:8081/api/users/bulk/change-status
Authorization: Bearer <token>
Content-Type: application/json

{"distinguishedNames":["CN=Alex Morgan,OU=Users,DC=example,DC=com"],"accountDisabled":true}
```

The response includes the number of processed entries and any per-object failures.

### Inventory health

```http
GET http://localhost:8082/api/inventory/health?staleDays=30
Authorization: Bearer <token>
```

### List incidents

Provide `severity` and `status`; use `ALL` when no specific value is needed for that filter.

```http
GET http://localhost:8083/api/incidents?page=0&size=20&severity=ALL&status=OPEN
Authorization: Bearer <token>
```

## Access and permissions

Directory management, incident, and inventory operations require a valid JWT with the administrator role. Review the DNs and request contents before bulk changes; the API executes the supplied operations immediately and reports per-object results and failures.
