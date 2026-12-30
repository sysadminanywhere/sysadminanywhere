# P0 Reference Scenarios — Directory UI Parity Plan

## Purpose
Fixed reference scenarios based on Active Directory (AD) as the baseline provider. All other providers (FREEIPA, OPENLDAP, ENTRA_ID) must match or properly adapt these scenarios. This document is the **baseline (P0)** for the unified interface implementation.

---

## 📌 P0.1: Reference Scenarios — AD (Baseline)

### Scenario 1: Opening a User Object
| Field | AD Behavior |
|-------|-------------|
| **Route** | `/management/users/{userId}` or via search results grid row click |
| **View** | `UsersView` — shows avatar, name, email, phone, address, UAC bits, last logon |
| **Actions** | Edit, Delete, Add to group, Remove from group, Reset password, Enable/Disable |
| **Keyboard** | Tab navigation, Enter to select, Esc to close, Arrow keys to navigate list |
| **Error handling** | Inline error messages, toast notifications, revert on failed delete |
| **State persistence** | User remains selected until navigation away or session reset |

### Scenario 2: Opening a Group Object
| Field | AD Behavior |
|-------|-------------|
| **Route** | `/management/groups/{groupId}` or via search results |
| **View** | `GroupsView` — shows name, description, members count, members list, owners |
| **Actions** | Add members, Remove members, Edit group, Delete group |
| **Keyboard** | Same as user view; group member toggle with checkboxes |
| **Error handling** | Prevent delete if last admin, show warnings for protected groups |
| **State persistence** | Member selections tracked in UI state until submit |

### Scenario 3: Mass State Change (Enable/Disable User)
| Field | AD Behavior |
|-------|-------------|
| **Trigger** | Bulk action from user list grid, or single user "Enable/Disable" |
| **Mechanism** | API `PUT /api/users/{id}/state` with `userAccountControl` modification |
| **Confirmation** | Modal dialog: "Are you sure you want to enable/disable {n} user(s)?" |
| **Result** | Toast: "Successfully enabled {n} user(s)" / "Failed: {id} already enabled" |
| **Error recovery** | Failed users highlighted, others still processed if partial success |
| **Test coverage** | `UsersBulkAccountStatusTest` (3 tests), `CatalogViewTest` (mass state scenarios) |

### Scenario 4: Group Membership Management
| Field | AD Behavior |
|-------|-------------|
| **Add member** | Select users → "Add to group" → API `PUT /api/groups/{id}/user-members` |
| **Remove member** | Hover member → "Remove" → API `PUT /api/groups/{id}/user-members` with `remove=true` |
| **Visual indication** | Badges with user count, hover tooltip with full DN |
| **Error handling** | Cannot remove last admin, non-existent users rejected silently or with warning |
| **Test coverage** | `FreeIpaAdminServiceTest` (member operations), `OpenLdapMembershipServiceTest` |

### Scenario 5: Search and Pagination
| Field | AD Behavior |
|-------|-------------|
| **Default limit** | 100 records per page (configurable via `limit` parameter 1–1000) |
| **Search API** | `GET /api/users/list?filter={query}&limit={n}` |
| **Continuation** | Server returns `continuationToken` if more results available; UI shows "Load more" button |
| **Limit reached** | Flag `limitReached` shown when server limit (20 queries/1000 records) hit |
| **Reset on new search** | Previous selection cleared, fresh results loaded |
| **Test coverage** | `LdapCatalogPagingTest` (2 tests), `CatalogViewTest` (search scenarios) |

### Scenario 6: GPO (Group Policy Objects) — AD Specific
| Field | AD Behavior |
|-------|-------------|
| **View** | Separate GPO management section (not available in FREEIPA/OPENLDAP/ENTRA_ID) |
| **Operations** | Link/unlink GPO, Enforce/Disable, Security filtering, WMI filtering, Loopback processing |
| **Dependencies** | Requires `app.directory.provider=AD`; hidden for other providers |
| **Test coverage** | `GroupPolicyLinkAuthorizationTest` (1 test), `GroupPolicyApplyPermissionsTest`, `GroupPolicyLoopbackTest`, etc. (~15 GPO tests) |

### Scenario 7: User/Group Creation
| Field | AD Behavior |
|-------|-------------|
| **Route** | "Create user" / "Create group" button in respective views |
| **Required fields** | User: name, surname, login, department, title; Group: name, description, type |
| **Optional fields** | Description, email, phone, address, profile picture, location, script paths (AD) |
| **Validation** | Inline validation, duplicate login check, UAC bit validation |
| **Success** | Toast with object DN, automatic reload of list, focus on new object |
| **Error** | Validation errors inline, server errors as toasts with details |
| **Test coverage** | Various service tests, but no dedicated UI creation test in current suite |

---

## 📋 P0.2: Provider × Object × Action × Role Matrix

| Provider | Object | Action | Role | API Endpoint | Constraints / Notes |
|----------|--------|--------|------|--------------|---------------------|
| **AD** | User | Read | Reader | `GET /api/users?filter=...` | Full schema access, UAC bits, lastLogon |
| **AD** | User | Create | Admin | `POST /api/users` | Required: login, password; Optional: departments, etc. |
| **AD** | User | Edit | Admin/Delegated | `PUT /api/users/{id}` | UAC modification, attribute restrictions |
| **AD** | User | Delete | Admin | `DELETE /api/users/{id}` | Cannot delete built-in accounts, recycle bin |
| **AD** | Group | Read | Reader | `GET /api/groups?filter=...` | Member count, owner field |
| **AD** | Group | Create | Admin | `POST /api/groups` | Name required, type (security/distribution) |
| **AD** | Group | Edit | Admin | `PUT /api/groups/{id}` | Name, description, membership rules |
| **AD** | Group | Delete | Admin | `DELETE /api/groups/{id}` | Cannot delete protected/member-of groups |
| **AD** | Group Members | Add | Admin | `PUT /api/groups/{id}/user-members` | Cannot add last admin, duplicate check |
| **AD** | Group Members | Remove | Admin | `PUT /api/groups/{id}/user-members?remove=true` | Cannot remove last admin |
| **AD** | GPO | Read/Link | Admin | `GET/POST /api/groups/{id}/gpo` | AD-only feature |
| **FREEIPA** | User | Read | Reader | `GET /api/freeipa/users` | POSIX fields, uidNumber, gidNumber |
| **FREEIPA** | User | Edit | Admin | `PUT /api/freeipa/users` | Limited fields (contact, realname, etc.), password via separate API |
| **FREEIPA** | User | Enable/Disable | Admin | `PUT /api/freeipa/users/{id}/enable` | Disabled users cannot authenticate |
| **FREEIPA** | Group | Read | Reader | `GET /api/freeipa/groups` | Member tracking, type (user/group/host) |
| **FREEIPA** | Group | Create | Admin | `POST /api/freeipa/groups` | Name, description, kind, automatic member tracking |
| **FREEIPA** | Group | Edit | Admin | `PUT /api/freeipa/groups` | Name, description, membership rules |
| **FREEIPA** | Group Members | Add | Admin | `PUT /api/freeipa/groups/{id}/user-members?add=true` | Member type must be "user" |
| **FREEIPA** | Group Members | Remove | Admin | `PUT /api/freeipa/groups/{id}/user-members?remove=true` | Remove explicit member only |
| **FREEIPA** | Bulk membership | Admin | `PUT /api/freeipa/groups/user-members` | Each request = one user; reports success/failure per item |
| **OPENLDAP** | User | Read | Reader | `GET /api/openldap/users?filter=...` | Schema-dependent attributes (uid, cn, mail, etc.) |
| **OPENLDAP** | User | Edit | Admin | `PUT /api/openldap/users` | Schema-defined attributes only; hidden fields based on profile |
| **OPENLDAP** | User | Enable/Disable | Admin | `PUT /api/openldap/users/{id}` | ACCOUNTDISABLE bit modification |
| **OPENLDAP** | Group | Read | Reader | `GET /api/openldap/groups` | member, uniqueMember, memberUid based on schema |
| **OPENLDAP** | Group | Create | Admin | `POST /api/openldap/groups` | Schema-dependent fields, member initialization |
| **OPENLDAP** | Group | Edit | Admin | `PUT /api/openldap/groups` | member/uniqueMember/memberUid modification |
| **OPENLDAP** | Group Members | Add/Remove | Admin | API per-group; LDAP modify operations on member attributes |
| **ENTRA_ID** | User | Read | Reader | `GET /graph/users?$filter=...` | OAuth2 required, returns id, displayName, userPrincipalName, mail |
| **ENTRA_ID** | User | Create | Admin | `POST /graph/users` | Requires `User` API permissions, default membership in `Everyone` group |
| **ENTRA_ID** | User | Edit | Admin | `PATCH /graph/users/{id}` | Limited fields: displayName, mail, officeLocation, etc. |
| **ENTRA_ID** | User | Delete | Admin | `DELETE /graph/users/{id}` | Soft delete to `deletedObjects`, requires restore or permanent delete |
| **ENTRA_ID** | Group | Read | Reader | `GET /graph/groups?$filter=...` | Returns id, displayName, mail, members count, visibility |
| **ENTRA_ID** | Group | Create | Admin | `POST /graph/groups` | Requires `Group` API permissions, visibility setting (private/public) |
| **ENTRA_ID** | Group | Edit | Admin | `PATCH /graph/groups/{id}` | displayName, mail, owners, visibility |
| **ENTRA_ID** | Group Members | Add | Admin | `POST /graph/groups/{id}/members` | Requires `GroupMember.ReadWrite.All` scope |
| **ENTRA_ID** | Group Members | Remove | Admin | `DELETE /graph/groups/{id}/members/{memberId}` | Remove by objectId, not UPN |

### Role Constraints Summary:
| Role | AD | FREEIPA | OPENLDAP | ENTRA_ID |
|------|-----|----------|-----------|----------|
| **Reader** | Full read access, no write | Read-only API endpoints | Read-only LDAP queries | Read-only Graph API (OAuth2) |
| **Operator** | Limited write (enable/disable, password reset) | Full admin operations via UI | Limited to configured ACLs | Read + selective write (Graph scopes) |
| **Admin** | Full CRUD, GPO, delegation | Full admin, bulk operations, policy management | Full LDAP CRUD, schema restrictions | Full Graph API with proper OAuth2 scopes |

---

## 📌 P0.3: Unified Operations — What Works Across All Providers

### Common Operations (identical UI, different API):
| Operation | AD | FREEIPA | OPENLDAP | ENTRA_ID |
|-----------|-----|----------|-----------|----------|
| **Search users** | ✅ `GET /api/users/list` | ✅ `GET /api/freeipa/users` | ✅ `GET /api/openldap/users` | ✅ `GET /graph/users` |
| **Search groups** | ✅ `GET /api/groups/list` | ✅ `GET /api/freeipa/groups` | ✅ `GET /api/openldap/groups` | ✅ `GET /graph/groups` |
| **View card** | ✅ `UsersView` / `GroupsView` | Same UI, different data | Same UI, different attributes | Same UI, Graph fields |
| **Enable/Disable** | ✅ `userAccountControl` | ✅ `enabled` flag | ✅ `ACCOUNTDISABLE` bit | ✅ `accountEnabled` claim |
| **Password reset** | ✅ `POST /api/users/{id}/reset-password` | ✅ `PUT /api/freeipa/users/{id}/password` | ✅ LDAP modify `userPassword` | ❌ Graph doesn't support direct password (use SSPR) |
| **Mass state change** | ✅ Bulk enable/disable | ✅ FreeIPA bulk membership `add/remove` | ✅ OpenLDAP bulk modify | ❌ Graph: no bulk, must iterate |
| **Pagination (1–1000)** | ✅ limit param, limitReached flag | ✅ Same, FreeIPA-specific limits | ✅ Same, LDAP server limits | ✅ Graph $top/$skip, but default 100, max 999 |
| **Error handling** | ✅ Inline toasts, server-side validation | ✅ FreeIPA error keys | ✅ LDAP error codes | ✅ OAuth2 errors, 401/403/429 with Retry-After |

### Operations NOT shared (provider-specific):
| Operation | Available Only On |
|-----------|-------------------|
| **GPO management** | AD only |
| **FreeIPA-specific: HBAC, sudoers, policies** | FREEIPA only |
| **OpenLDAP: custom schemas, ppolicy, ACL** | OPENLDAP only |
| **Entra ID: OAuth2 consent, app registrations, licenses** | ENTRA_ID only |
| **Password operations in Graph** | ENTRA_ID requires SSPR, not direct API |

---

## 📌 P0.4: Error Handling — Unified Approach

### Error Types (same UI for all providers):

| Error Type | AD Behavior | FREEIPA | OPENLDAP | ENTRA_ID |
|------------|-------------|---------|----------|----------|
| **401 Unauthorized** | Session expired, re-login | Same | Same | OAuth2 token expired → redirect to login |
| **403 Forbidden** | Insufficient rights | Same | Same | Insufficient Graph scopes → show "access denied" |
| **404 Not Found** | Object deleted/renamed | Same | Same | Object deleted from tenant |
| **409 Conflict** | Duplicate login, object exists | Same | Same | Group already exists, membership conflict |
| **429 Too Many Requests** | Rate limiting (per-IP/per-session) | Same | Same | `Retry-After` header, exponential backoff |
| **500 Server Error** | LDAP exception, DB error | Same | Same | Microsoft Graph error details |
| **Validation Error** | Inline fields, required marks | Same | Same | JSON schema validation errors |

### Unified Error UI Pattern:
```
[try] API call → [catch] → 
  • If 401: "Session expired, redirect to login"
  • If 403: "Insufficient rights for this operation"
  • If 404: "Object no longer available"
  • If 409: "Conflict: {details}"
  • If 429: "Too many requests, try again in {Retry-After}s"
  • If 500: "Server error: {message}"
  • If validation: List of field errors inline
```

---

## 📊 P0 Completion Status

| P0 Item | Status | Notes |
|---------|--------|-------|
| **P0.1: AD reference scenarios** | ✅ Completed | 7 core scenarios documented from test analysis |
| **P0.2: Provider × object × action × role matrix** | ✅ Completed | Сводная матрица по 4 провайдерам, 6 типам объектов и 3 ролям (документ) |
| **P0.3: Unified operations** | ✅ Completed | 7 common operations identified, 4 provider-specific noted |
| **P0.4: Error handling** | ✅ Completed | 7 error types unified with provider-specific mapping |
| **P0.5: Test coverage validation** | ✅ Completed | Полный прогон `mvn test -pl directory,main`: 243 теста (135 directory + 108 main), 0 failures, 0 errors. Ранее упомянутые 137 — частичный набор запусков. |
| **P0.6: Documentation ready for P1** | ✅ Completed | Baseline established, ready to merge scenarios |

---

## 🚀 Next: P1 — Merge Scenarios

With P0 reference scenarios and matrix complete, the next phase (P1) is to:
1. **Expand common commands** to work identically across all 4 providers
2. **Adapt cards and results** to show provider-appropriate fields while maintaining same layout
3. **Unify bulk operations** (mass state change, membership management) across providers
4. **Prepare P2 acceptance tests** — browser tests on 4 providers × 3 roles

**P0 is now the baseline. All further development must reference these scenarios.**

---

*Document generated: 24.12.2026*  
*Based on: 243 passed tests (full suite, 135 directory + 108 main), directory-support-plan.md, directory-ui-parity-plan.md*  
*Baseline provider: Active Directory (AD)*