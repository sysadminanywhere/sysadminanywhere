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
| `GET /groups/membership-report` | Direct links and effective members across visible groups. Do not export when `partial=true`. For CSV through the Main schedules API use `entry=groups`, `reportId=membership`, `format=CSV`. |
| `GET /groups/members` | `group`. Returns direct member DNs or POSIX login names. |
| `GET /organizational-units` (OpenLDAP) | Optional `parentDn` within the configured OU branch. Returns its direct child OUs and `limitReached` when the result is truncated at 100 entries. |
| `GET /organizational-units/scope` (OpenLDAP) | Returns `baseDn`, or 404 when `OPENLDAP_OU_BASE_DN` is unset. |
| `GET /capabilities` (OpenLDAP) | Returns the configured OU base and whether the caller's application role and deployment settings allow managing OUs or password policies. LDAP ACLs still apply to each operation. |
| `POST /organizational-units` (OpenLDAP) | JSON body: `name`, optional `parentDn` and `description`. The parent defaults to the configured OU base and must be within that branch. Requires `ROLE_ADMIN` and LDAP add access. |
| `PUT /users/location`, `PUT /groups/location` (OpenLDAP) | Pass `login` for a user or `group` for a group in the query. Send the current `sourceDn` from the card and the destination OU `parentDn` in JSON. Requires ADMIN and LDAP permissions. See `moveUsers` and `moveGroups` in `GET /capabilities`. Returns 204 on success, 400 for an out-of-base target, 403 for denied access, 404 for unavailable entries or OUs and 409 for conflicting names, stale DNs or protected entries. |
| `PUT /groups/name` (OpenLDAP) | `group` (query), new `name` (JSON body). Renames the group under the configured group base. Groups configured for application roles are protected. |
| `DELETE /groups` (OpenLDAP) | `group` (query). Deletes the group. Groups configured for application roles are protected. |
| `PUT /users/login` (OpenLDAP) | Current `login` (query), new `login` (JSON body). Renames the login RDN under the configured user base. |
| `DELETE /users` (OpenLDAP) | `login` (query). Deletes the user. Both rename and delete require `ROLE_ADMIN` and corresponding LDAP access. DN references follow the server configuration. Update POSIX `memberUid` assignments separately. |
| `PUT /groups/description` (OpenLDAP) | `group` (query), `description` (JSON body). Send an empty string to clear it. Requires `ROLE_ADMIN` and LDAP write access. Send the original description list as `expected`, e.g. `["Team"]` or `[]` when absent.A mismatch returns 409. Omitting `expected` skips this comparison. |
| `DELETE /organizational-units` (OpenLDAP) | `dn` (query). Deletes an empty OU below the configured base. Requires `ROLE_ADMIN` and LDAP delete access. A non-empty OU returns 409. |
| `PUT /organizational-units/location` (OpenLDAP) | `dn` (query). JSON body: `name`, optional `parentDn` (defaults to the current parent). Renames or moves the OU within the configured branch. Requires `ROLE_ADMIN` and LDAP Modify DN access. |
| `PUT /organizational-units/description` (OpenLDAP) | `dn` of an OU below the configured base (query), `description` (JSON body). Send an empty string to clear it. Requires `ROLE_ADMIN` and LDAP write access. |
| `GET /password-policies` (OpenLDAP) | Lists visible `pwdPolicy` entries directly below `OPENLDAP_POLICY_BASE_DN` with `limitReached` for truncated results. |
| `PUT /users/password-policy` (OpenLDAP) | `login` (query). Send `{"policyDn":"<DN>"}` to assign a visible policy in the configured base or `{"clear":true}` to remove the individual assignment. Requires `ROLE_ADMIN` and LDAP write access to `pwdPolicySubentry`. |
| `PUT /users/account-lock` (OpenLDAP) | `login` and `action` (`LOCK` or `UNLOCK`) in the query. Requires `ROLE_ADMIN`, a configured policy base, an active `ppolicy` overlay and LDAP write access to `pwdAccountLockedTime`. |
| `PUT /users/password/change` (OpenLDAP) | Authenticated user changes their own password. JSON body: `currentPassword`, `newPassword`. Sign in again after success. |
| `PUT /users/password/reset` (OpenLDAP) | `login` (query), `newPassword` (JSON body). Requires `ROLE_ADMIN` and LDAP permission to reset the target password. Both password endpoints use LDAP Password Modify over verified LDAPS. |
| `GET /users/password-policy` (OpenLDAP) | `login` (query). Reads the visible user-specific `pwdPolicySubentry` and permitted settings, plus the recorded `accountLockedTime` when visible. Status is `VISIBLE`, `UNAVAILABLE` when the referenced policy cannot be read, or `NO_VISIBLE_ASSIGNMENT`. A server default or selection rule may still apply. |
| `GET /users/attributes` (OpenLDAP) | `login` (query). Returns the user profile and the readable name, surname or home directory. |
| `PUT /users/attributes` (OpenLDAP) | `login` (query). JSON body: `commonName` for uid logins, and `surname` for inetOrgPerson or absolute `homeDirectory` for posixAccount. Omit `commonName` for cn logins. Requires `ROLE_ADMIN` and LDAP write access. Unreadable or multivalued edit targets return 409. Send the original GET `attributes` object as `expected`.A mismatch returns 409. Omitting `expected` skips this comparison. |
| `GET /users/profile` (OpenLDAP) | Returns the configured `loginAttribute` and user `objectClass`. |
| `POST /users` (OpenLDAP) | JSON body: `login`, `commonName`, plus `surname` for `inetOrgPerson` or `uidNumber`, `gidNumber`, and absolute `homeDirectory` for `posixAccount`. Requires `ROLE_ADMIN` and LDAP add access. The new entry has no password. |
| `POST /groups` (OpenLDAP) | JSON body: `name`, `type` (`NAMES`, `UNIQUE_NAMES`, or `POSIX`), `gidNumber` (required for POSIX), `initialMember` (required DN for DN groups or optional UID for POSIX). Requires `ROLE_ADMIN` and LDAP add access. |
| `GET /groups/effective-members` (OpenLDAP) | `group` (query). Expands readable nested groups within the configured bases and returns `members` with `value` and `type` (`DN` or `UID`). POSIX names are returned as stored. `partial` flags unresolved visible references or traversal limits (100 lookups, 1,000 assignments). LDAP ACLs determine which assignments are visible. |
| `PUT /groups/members` (OpenLDAP) | `group`, `add` (query), `member` (JSON body). Requires `ROLE_ADMIN` and LDAP write access. Repeat requests return 204. Removing the last mandatory DN member returns 409. |
| `GET /schema` (OpenLDAP) | Returns the group base subschema DN, `objectClasses`, and `attributeTypes` visible to the caller. Returns 404 when no definitions are visible. |
| `POST /users` (FreeIPA) | `name` (query), `firstName`, `lastName` (JSON body) |
| `PUT /users/attributes` (FreeIPA) | `name` (query), JSON object with changed fields from `givenname`, `sn`, `cn`, `mail`, `homedirectory`, `loginshell` |
| `PUT /users/email` (FreeIPA) | `name` (query), `email` (JSON body) |
| `PUT /users/password` (FreeIPA) | `name` (query), `password` (JSON body) |
| `PUT /users/preserve`, `PUT /users/restore` (FreeIPA) | `name` (query). Preserve an active user on deletion, or restore a preserved user by login. |
| `DELETE /users` (FreeIPA) | `name` (query) |
| `POST /groups`, `PUT /groups` (FreeIPA) | `name` (query), `description` (JSON body), `posix`, `gidNumber`. On POST, POSIX is the default. On PUT, `posix: true` converts a non-POSIX group. Optional `gidNumber` sets the GID. |
| `DELETE /groups` (FreeIPA) | `name` (query) |
| `PUT /users/status` (FreeIPA) | `username`, `disabled` |
| `PUT /groups/member-managers` (FreeIPA) | `name`, `manager`, `managerGroup`, `add` (query) |
| `PUT /groups/members` (FreeIPA) | `group`, `member`, optional `nestedGroup` |
| `DELETE /groups/members` (FreeIPA) | `group`, `memberDn` |

In Microsoft Entra ID mode, users sign in through the main application and browse the directory through delegated Microsoft Graph access. The LDAP login endpoint is unavailable in that mode. The examples below apply to Active Directory.

## Active Directory Group Policy

`GET /api/ldap/group-policies`. Returns the GPO objects and their metadata from AD. Requires `ROLE_ADMIN`.

`GET /api/ldap/group-policies/links` lists direct links. `GET /api/ldap/group-policies/inheritance?targetDn=...` lists links inherited through the domain and OU hierarchy. The `order` field is the position in the source container's `gPLink` value. Site, security, and WMI applicability are outside this calculation. Both operations require `ROLE_ADMIN`.

`GET /api/ldap/group-policies/inheritance/report?targetDn=...` returns the target DN and the same links with the visible policy name, user and computer section state, and their AD versions. Pass `siteDn` to include an explicitly selected AD site. Inheritance blocking excludes ordinary site links and preserves enabled enforced links. Missing metadata is returned as `null`. The inheritance dialog exports these rows to CSV. This endpoint requires `ROLE_ADMIN`.

Each row includes `wmiFilter`. Its status is `CONFIGURED` when Directory finds the referenced filter in the current domain, `UNRESOLVED` for a valid reference whose object is unavailable or belongs to another domain, `INVALID_REFERENCE` for malformed data, or `NOT_REPORTED` when the reference is absent from the LDAP response. A configured filter still requires evaluation on the target computer. [Microsoft WMI filter evaluation](https://learn.microsoft.com/en-us/openspecs/windows_protocols/ms-gpol/494e3623-391d-40ba-a648-672119a07b5f)

The `applyPermissions` field contains the matching allow and deny DACL entries in ACL order. Each rule has a trustee SID and indicates whether it is inherited. An unavailable or partially interpreted DACL has a separate status. Effective access requires the target account's Windows security context. [Microsoft Apply Group Policy extended right](https://learn.microsoft.com/en-us/windows/win32/adschema/r-apply-group-policy)

`GET /api/ldap/group-policies/target?targetDn=...` returns the target's links and `revision`. For `PUT /api/ldap/group-policies/target/link`, send `targetDn`, `policyDn`, `remove`, `order`, `enabled`, and `enforced` as query parameters and the retrieved `revision` in the JSON body. Reload the target on HTTP 409. For `PUT /api/ldap/group-policies/name`, send `policyDn` as a query parameter and `displayName` in the JSON body. Writes require application administrator access and corresponding AD permissions.

`PUT /api/ldap/group-policies/sections?policyDn=...` accepts JSON containing the original `flags`, `userEnabled`, and `computerEnabled`. `PUT /api/ldap/group-policies/target/inheritance?targetDn=...` accepts the original `options` (the `inheritanceOptions` field from GET, including null) and `blocked`. `GET /api/ldap/group-policies/sysvol?policyDn=...` reports template status and AD and SYSVOL versions. Requires `ROLE_ADMIN`.

FreeIPA entry details are available at `GET /api/freeipa/users/details?name=...` and `GET /api/freeipa/groups/details?name=...`. Both require `ROLE_READER` and return a JSON object mapping visible profile and membership attributes to arrays of strings. The request runs with the signed-in operator’s FreeIPA permissions.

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

### Unlock an Active Directory user

`POST /api/users/unlock?distinguishedName=<URL-encoded DN>` returns 204 on success. It requires an administrator session and permission to write `lockoutTime` on the user in AD.

### Create an Active Directory organizational unit

`POST /api/ldap/organizational-units` accepts a JSON object with `parentDn`, `name`, and an optional `description`. The parent must be the current domain root or an existing OU in that domain. A successful response returns HTTP 201 and the new DN as plain text. The application administrator role and AD permission to create an OU under the parent are required.

To edit an existing OU, send `PUT /api/ldap/organizational-units/description?distinguishedName=<URL-encoded DN>` with a JSON `description` string. A blank string clears the attribute. The endpoint returns 204 and requires the application administrator role and permission to write the OU's description in AD.

`PUT /api/ldap/organizational-units/location?distinguishedName=<URL-encoded DN>` accepts `parentDn` and `name`. It renames or moves the OU and its subtree and returns its resulting DN as plain text. The application administrator role and AD permissions to perform the requested rename or move are required.

`DELETE /api/ldap/organizational-units?distinguishedName=<URL-encoded DN>` deletes an empty OU. It returns 204 on success, 409 if the OU contains objects, and 404 when the OU is missing. The application administrator role and AD permission to delete the OU are required.

### Edit an Active Directory printer listing

`POST /api/printers/metadata?distinguishedName=<URL-encoded DN>` updates the `description` and `location` fields of a published printer. Send a JSON object with either field. An omitted or null field is preserved, and a blank string clears its value. The endpoint returns 204 and requires the administrator role and the corresponding AD write permissions.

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
