# Sysadmin Anywhere User Guide

## 1. Service Purpose
Sysadmin Anywhere is a web interface for Active Directory administration and related tasks: AD object management, auditing, software/hardware inventory, incident handling, automation execution and monitoring (n8n), and report generation.


## 2. Login and General Navigation

### 2.1 Login

Open `/login`. The deployment's [directory provider](../README.md#environment-configuration) determines how you sign in. All providers use **Management → Users** and **Management → Groups**.

| Provider | Sign-in and workspace |
| --- | --- |
| Microsoft Active Directory | Sign in with your domain account. The dashboard opens. |
| FreeIPA | Sign in with your FreeIPA username. Search users and groups and view direct members. Administrators with FreeIPA permissions can change account status and direct group membership. |
| OpenLDAP | Sign in with your configured OpenLDAP username. Search users and groups and view direct members. Administrators with LDAP permission can manage entries and membership supported by the configured schema. |
| Microsoft Entra ID | Use the Microsoft sign-in button. Search users and groups and view direct members. Profile editing is optional. |

The interface shows actions available for the provider and your role. The rest of this guide describes the features for Active Directory deployments.

Every AD login has read access. Direct members of the domain's `Domain Admins` group can also change objects and use administrative features. Administrators can configure other group DNs or exact login names through `LDAP_ADMIN_GROUP_DNS` and `LDAP_ADMIN_USERS` in the Directory service. Readers can browse the dashboard, directory, inventory, incidents, reports, and help; editing controls and bulk selection are unavailable. WMI inventory scanning needs `LDAP_WMI_READ_USERS` set to its service login. Sign in again after a role change.

If an inventory scan reports `ConnectException` for `DIRECTORY_SERVICE`, Directory is unavailable at the configured address (for local runs, normally `http://localhost:8081`). Start Directory or correct the URL. Inventory retries temporary connection failures; the number of attempts and delay are controlled by `DIRECTORY_AUTH_MAX_ATTEMPTS` and `DIRECTORY_AUTH_RETRY_DELAY_MS`.

In FreeIPA, OpenLDAP and Microsoft Entra ID, open **Management → Users** or **Groups**. In FreeIPA and OpenLDAP, as in AD, click a row once to open the card. Administrators can use checkboxes to select rows without opening a card. Single-entry actions require exactly one checked row. In Microsoft Entra ID, select a row and click **Details**, or double-click the row. Opening a card retrieves the entry again from the configured directory. OpenLDAP displays readable attributes, including multiple email addresses, the DN, object classes and POSIX fields. Entra ID retrieves the user or group by Microsoft Graph ID and displays the basic details available to your account. If the directory denies access, the application reports the error and keeps the search results. Open the group card to view direct members. In FreeIPA and OpenLDAP, administrators can also check one group to see its members below the grid. The OpenLDAP password policy is available from the user card. Entra ID supports previous and next pages for both results and members. FreeIPA and OpenLDAP show search results and direct members in pages of 100 rows. Search retrieves up to 1,000 entries. Refine the query if the results are incomplete. A new search, changing pages or returning from a card clears the checkboxes. Moving between pages, including back to the first page, keeps the results of the last request. Run the search again to update the list. Use **Refresh** on the group card to reload direct members. The 1,000-entry search limit does not truncate the membership list returned by the directory.

In FreeIPA, administrators with directory permissions can select users with checkboxes and enable or disable them from the **⋯** menu. Review the names before confirming and check the result for each account afterwards. A new search clears selection. **No data** means the account state is unknown. If a change could not be confirmed, check the account before retrying.

In FreeIPA and OpenLDAP, administrators can select users, open **⋯**, and add them to or remove them from a group. Enter the target group name and review the selection before confirming. This affects direct membership only. A nested group may still grant access. OpenLDAP POSIX groups require one readable `uid` value per selected user. The schema may prevent removing the last member.

**Retry rejected changes** asks for confirmation again for explicitly rejected entries only. If the response was lost or processing stopped, check the records first. Successful and skipped operations are excluded from the retry.

**Similar names and hidden fields.** In FreeIPA and OpenLDAP, check the login or group name before editing. A field missing from a card may be hidden by directory permissions. If an identifier is unavailable, blank or has multiple values, the application skips the row and shows a warning. If an entry is deleted while you edit it, copy any draft values you need and run the search again.

**Top menu actions.** In FreeIPA and OpenLDAP, administrators can select **New** next to **Refresh** in the list. On a user or group card, select **Edit** beside the link back to the list. Readers do not see these actions.

**OpenLDAP search.** With `OPENLDAP_USER_RDN=cn`, sign in with the CN. You can also search by Unix login (`uid`) even if it differs from the CN. On a `posixAccount` card, `uid` is the Unix login and `uidNumber` is the numeric ID. In this configuration the CN identifies the entry and is read-only in the editor.

**Move an OpenLDAP entry.** Select one user or group in the list and choose **Move to OU**. Check the current DN, enter the full destination OU DN under the corresponding base and confirm. For example, a user under `ou=people,dc=example,dc=test` can move to `ou=east,ou=people,dc=example,dc=test`. The name stays the same. If the entry moved or the name is ambiguous, refresh the list and check the DN. This requires ADMIN, a configured OU branch and LDAP permissions. Check sign-in lookup and server-side reference updates for `member` and `uniqueMember` before moving. Verify sign-in and membership afterwards. POSIX `memberUid` values remain unchanged.

**OpenLDAP group members.** Enter a DN for `groupOfNames` and `groupOfUniqueNames`, or a Unix login (`uid`) for `posixGroup`. When an ACL hides required membership, the card reports access denied. Effective membership may be incomplete. Server rules may still apply when no individual password policy assignment is visible.

**Directory capabilities.** In OpenLDAP, select **Directory capabilities** under **Users** or **Groups** to check the user class, login attribute, OU base DN and whether your role can manage OUs and password policies. LDAP permissions can further restrict writes. Under **Users**, open **Directory schema** to search for an object class or attribute type.

**Creating and restoring FreeIPA entries.** The application administrator role makes the actions available. FreeIPA permissions determine whether each operation succeeds. Creating a user or group or restoring a user clears the search on success. Use the original login to restore the user. On the test server, preserving and restoring users required permissions from the `Stage User Administrators` privilege. Check account status and group membership after restoration. FreeIPA restored membership in `ipausers` only. Review any other memberships before adding them back.

**Refresh and permissions.** In Active Directory, FreeIPA and OpenLDAP, use **Refresh** in user and group lists and on detail pages. Readers open a row directly without a checkbox. Selecting multiple rows and editing require the application administrator role. Directory permissions determine which changes are allowed. The AD group card lists visible direct members by full distinguished name (DN). This distinguishes entries with the same name in different organizational units. The list excludes indirect members.

**Keyboard navigation and retry.** In AD, FreeIPA and OpenLDAP user and group lists, press Enter in the name field to apply the filter. Tab to the rows, move between cells with the arrow keys and press Enter to open a record. Where bulk selection is available, Space toggles row selection. If a record becomes unavailable, check your permissions and choose Refresh on the card or return to the list.

**Connection interruptions.** If loading fails, wait 10 seconds and choose Refresh. If the connection drops while saving, leave the dialog open and check the record in another tab. The server may have applied the change before the interruption. If your session expires, sign in again and check the record. Unsaved fields may be lost.

**Import and bulk actions.** In the AD import dialog, choose a container and one CSV or XLSX file. Review the rows before importing. Removing the file clears the preview and disables import. For bulk user operations, select rows with Space and open Actions with Enter. Use arrow keys to navigate commands and Tab or Shift+Tab to move between dialog fields. Escape closes the current dialog. Available commands depend on the directory and your permissions.

**Active Directory import and rollback.** Use the first row for headers. User imports require `displayName`, `firstName`, `lastName`, `accountName` and `password`. Groups require `name`, `scope` (Local, Global or Universal) and `type` (Security or Distribution). XLSX imports use the first sheet. Check the target container and each row’s status. Choose Rollback import before closing the dialog to remove all entries created successfully in that dialog. Entries with a mismatched DN or identifier are skipped. If rollback is incomplete, check the remaining entries and delete permissions.

**FreeIPA and OpenLDAP import.** Open Import in Users or Groups. Copy the headers shown in the dialog into the first row of a comma-separated UTF-8 CSV or the first XLSX sheet. FreeIPA uses `accountName,firstName,lastName` for users and `name,description,posix,gidNumber` for groups. OpenLDAP user fields follow the profile and login attribute. For groups use `name,type,gidNumber,initialMember`. Supply a GID for `posixGroup` or the first member DN for `groupOfNames` and `groupOfUniqueNames`. Set passwords separately. Review the preview before importing. Invalid rows are skipped. Roll back successful creations while the dialog is open. Check entries manually if their ID or DN cannot be verified.

**Directory results and errors.** “No data” means the value is missing or hidden. If results are limited or entries lack identifiers, narrow the search and check your permissions. An empty list with a warning cannot confirm that no entries exist. Sign in again after session expiry. For conflicts, reopen the entry and compare values. If a save could not be confirmed, refresh the card before retrying.

**Audit, CSV and schedules.** In AD, readers can view audit entries and export accessible reports. Managing schedules requires the ADMIN application role. When date filter values are missing, the preview shows a warning and hides export and scheduling. For FreeIPA and OpenLDAP, choose Download CSV in Users or Groups. The file includes available values from all pages of the current search. Empty results, server limits and omitted identifiers disable the download. Narrow your search. AD audit and schedules are unavailable in these directories.

**Editing users and groups.** Open a card and select **Edit**. Check the object name in the heading. **Save** submits changes and **Cancel** closes the form without writing. When you start editing from a card, cancelling returns you to that card. A successful write displays a notification and refreshes the card. If the server rejects an update, the form retains the draft. If the entry changed, reopen the editor to review current values.

**Returning to results.** In FreeIPA and OpenLDAP, use the list menu item or the browser Back button. The application reruns the last applied search, restores sorting and opens the page containing the entry. If the entry is gone, focus returns to the search box. An unsubmitted search draft is kept separately. Sorting covers all retrieved results up to the directory limit. In AD, returning via Users or Groups in the card menu or using the browser’s Back button restores filters, sorting and position in the lazy-loaded grid. Bulk selections are cleared. Saved state is available only in the current session.

User and group cards open on a separate page in all four directories. In FreeIPA, OpenLDAP and Entra ID, use the top menu to refresh the card, return to the list or edit the entry if permitted. The link includes the entry identifier. Reloading the page checks access and requests the data again. The group table shows direct members. FreeIPA shows direct and indirect relationships in separate lists. On a user card, you can distinguish direct group membership from membership through nested groups. OpenLDAP also supports viewing effective membership. In Entra ID, available data depends on Microsoft Graph permissions.

In FreeIPA, OpenLDAP and Entra ID, the user header shows a large avatar with initials. Group descriptions appear below the group name when the directory supplies them.

In the FreeIPA user editor, the **Name** tab contains the display name (cn), first name and last name. Open **Main** to review email, home directory and login shell. Fields with multiple values are read-only. In the group editor, you can change the description while keeping the current POSIX settings.

- Active Directory provides user profile tabs and a group description.
- FreeIPA supports single-valued profile fields, group descriptions and POSIX group IDs. Conversion to a POSIX group requires explicit selection.
- OpenLDAP uses the configured schema. For CN-based logins, use the separate rename action. POSIX accounts require an absolute home directory path. Groups support single-valued descriptions.
- Entra ID defaults to browsing. Editing requires the application administrator role, operator privileges and tenant consent to the corresponding delegated Graph permission. Enable `ENTRA_EDIT_USERS=true` with `User.ReadWrite.All` for users, or `ENTRA_EDIT_GROUPS=true` with `Group.ReadWrite.All` for groups. Restart Main and sign in again. Supported fields are the display name, given name and surname for cloud Member users, and display name and description for static Microsoft 365 groups and non-mail-enabled security groups. The editor excludes guests, synchronized objects, dynamic groups and role-assignable groups.

The following sections describe Active Directory mode.

### 2.2 Interface Layout
The interface consists of:
- left vertical top-level panel (Dashboard, Management, Incidents, Automation, Inventory, Reports, Account, Settings);
- submenu of the selected section;
- workspace with the page;
- top page action menu (if the page supports action menus).

### 2.3 Common Work Patterns
Many lists use similar mechanics:
- filters (block with fields + Search/Reset buttons);
- table (Grid) with navigation to details card on row click;
- top action menu (refresh, create, import, delete, etc.);
- modal dialogs (Dialog) for input/editing;
- confirmation dialogs (ConfirmDialog) for dangerous operations.

## 3. Dashboard Section

### 3.1 Dashboard (`/`, `/dashboard`, `/domain/dashboard`)
Purpose: summary overview of AD state.

Displayed charts:
- overall summary by object count (Computers, Users, Groups, Printers, Contacts);
- user breakdown (total, disabled, locked, expired, never expires);
- computer breakdown (total, disabled, workstations, servers, domain controllers);
- group breakdown (total, security, distribution, built-in).

The dashboard also shows overview cards for domain health, security findings, account status and inventory health. Each card includes a link to the detailed page. Inventory health uses a 30-day stale threshold for the dashboard summary.

### 3.2 Domain (`/domain/info`)
Purpose: domain and controller information.

Contents:
- domain name and DN;
- Domain Controllers card (links to computer cards);
- Details card (forest/domain/DC functional level, SASL, LDAP versions, current time, max password age).

### 3.3 Audit (`/domain/audit`)
The page shows AD changes for the selected period. Use filters for object name, DN and action, then click a row to inspect available LDAP metadata. This AD audit source does not provide the application user or historical before/after values.
Purpose: viewing AD change audit.

Filters:
- Date range (from/to),
- Action,
- (Name field is provided in code).

Table:
- Name,
- Distinguished Name,
- Action,
- When changed.

### 3.4 Domain health (Domain page)
The Domain page (`/domain/info`) includes operational checks for LDAP, domain controller discovery, DNS resolution, SMB reachability for SYSVOL/NETLOGON, LDAP time drift and the LDAP certificate when SSL is enabled. Each check is shown separately as Healthy, Warning, Error or Not checked; use Refresh to run the checks again.

### 3.5 Global search (`/domain/search`)
Search users, computers, groups, contacts and printers by common directory attributes. Click any result row to open that object's details card.

## 4. Management Section

### 4.1 Containers (`/management/containers`)
Purpose: working with AD objects in a selected container.

Interface:
- container tree on the left;
- container object list on the right (cn/type/description).

Top menu actions:
- Refresh;
- New -> User / Computer / Group / Contact.
- `⋯` -> move selected objects to a container or delete them.

Navigation:
- click on object row opens details card (user/computer/group/printer/contact).

### 4.2 Users (`/management/users`)
Purpose: AD user list.

Filters:
- `cn`;
- status filter (All/Disabled/Locked/Expired/Never expires).

In the table, blue icons indicate enabled users and gray icons indicate disabled accounts.

Top menu actions:
- Refresh;
- New (user creation dialog);
- Import (import users from CSV).

Bulk operations:
- select multiple users using the checkboxes in the table;
- open `⋯` and choose `Enable selected` or `Disable selected`;
- confirm the operation. Changes apply to the selected users on the current page and are reflected in the directory audit.

Navigation:
- click a user to open `User Details`;
- use the checkboxes for multi-selection.

#### New User Dialog
Fields:
- Container,
- Display name,
- First name / Initials / Last name,
- Account name,
- Password / Confirm password,
- account flags (must change password, cannot change, never expires, disabled).

Features:
- name/login templates and default password from settings are used.

#### Import Users Dialog (CSV)
Functions:
- CSV upload,
- container selection,
- batch user import,
- help button with link to wiki for CSV template.

#### User Details (`/management/users/:id/details`)
Contents:
- general user information,
- photo (avatar),
- Member Of block (groups).

Actions:
- Update,
- Photo,
- Options (account parameters),
- Reset password,
- Delete (with confirmation).

### 4.3 Computers (`/management/computers`)
Purpose: AD computer list.

Filters:
- `cn`,
- availability/status (via combined filter).

In the table, blue icons indicate enabled computers and gray icons indicate disabled computers.

Top menu actions:
- Refresh,
- New (add computer),
- `⋯` -> enable/disable, add to/remove from a group, or delete selected computers.

Use row checkboxes for bulk actions and confirm the operation. A single row click still opens the computer details.

Selected computers can also be added to or removed from a group. Choose the target group in the dialog and confirm the operation.

#### Computer Details (`/management/computers/:id/details`)
Contents:
- basic information (hostname, OS, version, service pack, IP, manufacturer, model, location),
- Member Of block.

Actions:
- Update,
- Delete (confirmation),
- Management (submenu):
  - Processes,
  - Services,
  - Events,
  - Software,
  - Hardware,
  - Performance,
  - Reboot (confirmation),
  - Shutdown (confirmation).

#### Processes (`/management/computers/:id/processes`)
- process list with filters;
- process details window;
- process stop operation (from dialog);
- Refresh from page menu.

#### Services (`/management/computers/:id/services`)
- service list with filters;
- service details window;
- Start/Stop operations;
- Refresh.

#### Events (`/management/computers/:id/events`)
- filters: source, event type, date;
- event list;
- event details view dialog;
- Refresh.

#### Software (`/management/computers/:id/software`)
- list of installed software on selected computer;
- filters by name/vendor.

#### Hardware (`/management/computers/:id/hardware`)
- hardware entity cards (computer system, BIOS, baseboard, disk, processor, video, memory, etc.);
- tabular view with tabs.

#### Performance (`/management/computers/:id/performance`)
- computer performance page (system metrics/status).

### 4.4 Groups (`/management/groups`)
Purpose: AD group list.

Filters:
- `cn`,
- availability/type conditions (via page filters).

Actions:
- Refresh,
- New (create group),
- delete selected groups.

Select rows with checkboxes; deletion requires confirmation and reports successful and failed objects.

Users also support bulk add-to-group and remove-from-group operations.

#### New Group Dialog
Fields:
- Container,
- Name,
- Description,
- Group scope (Global/Local/Universal),
- Group type (Security/Distribution).

#### Group Details (`/management/groups/:id/details`)
Contents:
- general information,
- group type,
- membership blocks (Member Of and member composition).

Actions:
- Update,
- Delete (confirmation).

### 4.5 Contacts (`/management/contacts`)
Purpose: AD contact list.

Actions:
- Refresh,
- New (add contact),
- delete selected contacts.

#### New Contact Dialog
Fields:
- Container,
- Display name,
- First name,
- Initials,
- Last name.

#### Contact Details (`/management/contacts/:id/details`)
Contents:
- contact card,
- contact fields (company, title, email, phones).

Actions:
- Update,
- Delete (confirmation).

### 4.6 Printers (`/management/printers`)
Purpose: AD printer list.

Filter:
- `cn`.

Navigation:
- click on printer -> printer card.

Select multiple printers with checkboxes and delete them in one confirmed operation.

The object list inside a selected container also supports bulk deletion for supported types (users, computers, groups, contacts and printers). System and unknown types are not deleted by the bulk operation.

Selected supported objects can also be moved to another container. Choose the destination container and confirm before execution.

#### Printer Details (`/management/printers/:id/details`)
Actions:
- Delete (confirmation).

### 4.7 Organization chart (`/management/organization`)

Open **Management → Organization chart** to browse the reporting structure from Active Directory. Administrators and readers can use this view.

- **Reporting lines** shows managers and their direct reports. Search by name, login or job title, or filter by country, office, department and manager. The manager filter includes direct and indirect reports.
- **By office** groups employees by country and office. Selecting a country narrows the office list. Open an employee and choose **Show reporting line** to jump to their branch.
- Select an employee to see their manager and direct reports. Use **Include disabled accounts** to include disabled users in the results.

In **Reporting lines**, managers who fall outside the filters stay visible to preserve the reporting chain. The employee count includes matching accounts only. The view reads the **Manager**, **Country** and **Office** attributes from Active Directory. Missing locations, unavailable managers and circular reporting links are identified in the view.

## 5. Incidents Section

### 5.1 Incidents (`/incidents`)
Purpose: monitoring and processing incidents.

Filters:
- severity,
- status.

Table:
- createdAt,
- name,
- machineName,
- severity,
- status,
- event count,
- recommendation.

### 5.2 Incident Dialog
Opens on incident click.

Shows:
- incident metadata (time, machine, affected user, context, recommendations, event count, etc.).

Allows:
- change severity/status,
- save changes,
- close incident separately (status Closed),
- cancel changes.

## 6. Automation Section

### 6.1 Workflows List (`/automation/workflows`)
Purpose: viewing available workflows.

Table:
- ID,
- Name,
- Description.

Actions:
- Refresh,
- New (opens n8n editor in new tab: `http://localhost:5678/workflow/new`).

Navigation:
- click on workflow -> `Workflow Details`.

### 6.2 Workflow Details (`/automation/workflows/:id/details`)
Contents:
- workflow name and description,
- visual preview of n8n schema,
- table of recent runs (id, started, run time, status, error).

Actions:
- Edit (open workflow in n8n),
- Execute (manual run),
- Delete (confirmation).

## 7. Inventory Section

### 7.1 Software Inventory (`/inventory/software`)
Purpose: aggregated catalog of installed software.

Filters:
- name,
- vendor.

Table:
- name,
- vendor,
- version,
- count.

Navigation:
- click on row -> list of computers with this software.

### 7.2 Computers With Software (`/inventory/software/:id/computer`)
Purpose: list of computers where selected software is installed.

Filter:
- name.

Table:
- computer name.

### 7.3 Hardware Inventory (`/inventory/hardware`)
Purpose: aggregated catalog of hardware components.

Filters:
- hardware type,
- name.

Table:
- name,
- type.

Navigation:
- click on row -> component properties.

### 7.4 Hardware Properties (`/inventory/hardware/:id/details`)
Purpose: viewing detailed properties of selected hardware model.

Display:
- table property -> value for specific object.

### 7.5 Inventory health (`/inventory/health`)
Inventory health shows tracked computers whose last inventory scan is older than the selected threshold. It also reports computers that have never been scanned. Click a row to open the corresponding computer details page.
Use **Create incident** to record an overdue scan with the computer name and last scan time in the incident context.

## 8. Reports Section

### 8.1 Ready-made reports

Open **Reports** and choose Users, Computers, Groups, Printers or Contacts. Select a template to open a table with the result count and sortable columns. Download CSV or open the PDF from the same result. The user reports for account creation and last sign-in accept date boundaries and an inactivity threshold, respectively. When an inactivity threshold is set, the report includes records with a known last sign-in.

### 8.2 Report builder

Open **Reports → Report builder** (`/reports/builder`). Select the object type and columns, add any number of conditions, and choose whether all or any conditions must match. Text conditions support contains, equals and checks for missing values. Date fields support before, on and after a selected day. Group by a supported text field to count matching objects per value.

Select **Run report** to preview and download CSV. Use **My saved reports** to store or reload your settings. An administrator can select **Schedule this report** from a finished preview to copy its applied settings into a schedule.

### 8.3 Scheduled reports

After recovery, open the original directory workspace and download a file from the run history. If the run appears but the file is unavailable, ask the administrator to check the [report archive path](upgrade-and-recovery.md). It must match the path used before recovery.

Open **Reports → Scheduled reports** (`/reports/scheduled`) as an administrator. Choose a daily or weekly run, time zone and, for weekly runs, day of the week. Existing weekly schedules default to Monday in the server time zone. Built-in templates support PDF and CSV. Reports from the builder produce CSV. Configure SMTP only if you want to send results as email attachments.

For automatic runs against Active Directory, create a new API token with the `directory:read` scope under **Settings → API tokens**. Set `REPORTS_DIRECTORY_API_TOKEN` in the main application's environment. In Docker, put the value in `docker/prod/.env` and recreate the `sysadminanywhere` container. Reissue older tokens that do not retain the issuing session's directory context. **Run now** uses the administrator's current sign-in.

For email delivery, set `MAIL_HOST`, `MAIL_PORT` and the sender address `MAIL_FROM` on Main. If the sender is blank, Main uses `MAIL_USERNAME` when it is a valid email address. Separate recipients with commas. If SMTP rejects the message, the file remains available and the run shows `WARNING`. SMTP acceptance does not guarantee inbox delivery.

For SMTP authentication set `MAIL_USERNAME` and `MAIL_PASSWORD`. Both `MAIL_SMTP_AUTH` and `MAIL_SMTP_STARTTLS` default to `true`. Delivery stops if the server does not offer STARTTLS or certificate verification fails. Set `MAIL_HOST` to a name on the certificate and make sure the JVM trusts the issuing CA. Verify external delivery by comparing the attachment in the test inbox with the saved report.

Download files from the last 100 runs in history. For built-in user reports, you can compare two runs of the same schedule with matching parameters and available snapshots. The comparison uses directory GUIDs and shows users added to or removed from the result, along with changed column values.

### 8.4 Security audit (`/security/audit`)
The security audit scans standard Active Directory attributes and highlights protected or `adminCount=1` users and groups, users and computers with service principal names, and users missing an email address or manager. Findings are informational and should be reviewed with the domain policy. MFA enrollment is not available through standard AD attributes and must be checked in the identity provider.
Use **Create incident** on a finding to open an incident with the affected user or computer attached. The action requires confirmation and the resulting item is available in the Incidents section.

The Groups page also supports CSV import. Required columns are `name`, `scope` (`Local`, `Global` or `Universal`) and `type` (`Security` or `Distribution`); `description` is optional. Rows are validated before import and failed rows remain visible.

## 9. Account Section

### 9.1 Me (`/account/me`)
Purpose: current user profile.

Shows:
- display name,
- company,
- title,
- email,
- mobile/office/home phone,
- profile photo.

Actions:
- Edit,
- Photo,
- Sign out.

## 10. Settings Section

### 10.1 Settings (`/settings/settings`)
Theme section:
- interface color theme toggle.

User Patterns section:
- `Display Name` template for auto-filling new users;
- `Login` template;
- default password for user creation.

Language section:
- interface language selection (`en`, `ru`, `de`, `fr`, `es`, `pt`, `zh`, `ja`).

Action:
- Save (saves settings and shows confirmation).

### 10.2 Webhooks (`/settings/webhooks`)
Configure outbound HTTP notifications for incident lifecycle events (`incident.created`, `incident.updated`, `incident.closed`) and directory changes (`user.created`, `user.updated`, `user.deleted`, `group.created`, `group.updated`, `group.deleted`). Each delivery includes the event header and an HMAC SHA-256 signature when a secret is configured. Failed requests are retried up to three times. Use `*` in the events field to subscribe to all current and future events.

### 10.3 API tokens (`/settings/api-tokens`)
Create dedicated integration tokens, set an expiry between 1 and 365 days, and select permissions: read or change directory objects, read inventory, and read or change incidents. The table lists active and revoked tokens. The secret is shown only once; revoked tokens are rejected by all services immediately.

### 10.4 About (`/settings/about`)
Service "About" page with product/version information.

## 11. Dialogs and Confirmations (Summary)

### 11.1 Creation Dialogs
- New User,
- New Computer,
- New Group,
- New Contact,
- Import Users CSV.

### 11.2 Editing Dialogs
- Update User / User Photo / User Options / Reset Password,
- Update Computer,
- Update Group,
- Update Contact,
- Incident details/update,
- Process/service/event details view.

### 11.3 ConfirmDialog (critical actions)
- deletion of user/group/computer/contact/printer/workflow;
- computer reboot/shutdown.

## 12. Typical User Scenarios

### 12.1 Creating a User
1. Open `Management -> Users` or `Management -> Containers`.
2. Click `New User`.
3. Select container and fill required fields.
4. Specify password and account parameters.
5. Click `Save`.

### 12.2 Importing Users from CSV
1. `Management -> Users`.
2. Click `Import`.
3. Select container and upload CSV.
4. Verify upload success.
5. Click `Import`.

### 12.3 Remote Action on Computer
1. `Management -> Computers` -> open computer card.
2. In `Management` menu select required operation:
   - view processes/services/events,
   - reboot/shutdown.
3. Confirm action in dialog.

### 12.4 Working with Incident
1. Open `Incidents`.
2. Find incident via severity/status filters.
3. Open incident row.
4. Change severity/status and save, or close incident.

### 12.5 Run a report
1. Open **Reports** and choose a ready-made report or **Report builder**.
2. Apply the relevant parameters and review the table.
3. Download CSV, or open the PDF for a ready-made report.

## 13. Limitations and Operational Notes
- `Incidents`, `Inventory`, `Automation` sections depend on availability of corresponding backend services; on unavailability, `service unavailable` error is shown.
- Some actions open n8n in separate tab at `http://localhost:5678`.
- Most pages are optimized for responsive mode: filters collapse in mobile view.

## FreeIPA / OpenLDAP

When you edit an OpenLDAP user or group description, the server checks the original values. If another administrator has saved changes, copy your draft, reopen the card and compare the latest values before saving again.

For FreeIPA and OpenLDAP, open Management → Change history. The journal shows the time, actor, target, action and outcome of authenticated requests. Open an event to see the operation and HTTP status. If access is denied before the request body is parsed, the resource type stands in for an unavailable target name. Older entries without an outcome display Unknown.

For bulk membership and account status changes, Partial means some requests in the batch succeeded and others did not. Check individual results before retrying. Unsent rows have no journal entry. Readers see only their own events. Application administrators (ADMIN) see the catalog history and manage schedules. The journal excludes passwords, request bodies, attribute snapshots and changes made with other tools.

On the Groups page, choose **Group membership** and download the CSV. It covers all visible groups regardless of list filters. To schedule it as ADMIN, choose the `groups` category, **Group membership** and CSV.

The `Scope` column marks direct links including nested groups as `DIRECT`. Rows marked `EFFECTIVE` include users reached through nested groups. Each user DN appears once per source group in the effective set. POSIX login names (`UID`) are separate from DNs. `NO_VISIBLE_MEMBERS` means an optional attribute had no visible values. LDAP permissions can silently hide entries or individual values.

Detected truncation, unresolved references and exceeded limits prevent file generation. Each run supports up to 1,000 groups, 50,000 direct links, 5,000 distinct user DNs, 1,000,000 traversal steps and 100,000 output rows.

Choose users or groups for a CSV of the available fields. Results over the 1,000-row limit, missing identifiers or duplicate names fail the run without a file. Run now uses the current session. For automatic runs set `REPORTS_LDAP_USERNAME` and `REPORTS_LDAP_PASSWORD` in Main for a dedicated account with only the READER application role. Restrict its read access in the directory. Schedules, output and history are stored separately per provider.

## Schedule REST API

Sign in to Main with the ADMIN application role. Delegated operators need the same role. Readers have no access. Use the same browser session and include the header returned by GET /csrf for POST, PUT and DELETE. Manual runs use the caller's directory permissions. Automatic runs use the configured background credentials.

All paths below are relative to `/api/reports/schedules`.

| Method | Path | Result |
| --- | --- | --- |
| GET | base path | List schedules |
| GET | /csrf | Header name and session token for CSRF protection |
| POST | base path | Create without id, returns 201 and Location |
| GET, PUT, DELETE | /`{id}` | Read, replace in full or delete (204) |
| POST | /`{id}`/runs | Run synchronously, including disabled schedules |
| GET | /runs | Up to 100 recent runs |
| GET | /files/`{name}` | Download by the file field of a run |

This console example creates a disabled schedule without recipients. For AD replace `catalog` with `users` for the standard users report. For FreeIPA and OpenLDAP use `catalog` for user or group lists, or `entry: "groups"` and `reportId: "membership"` for membership CSV. AD supports CSV/PDF templates and custom CSV with `reportId` set to `custom` and a `definition`. For weekly reports use `WEEKLY` and a `dayOfWeek` such as `MONDAY`. The time zone defaults to the server zone.

```js
const base = '/api/reports/schedules'
const {header, token} = await (await fetch(base + '/csrf')).json()
const response = await fetch(base, {
  method: 'POST',
  headers: {'Content-Type': 'application/json', [header]: token},
  body: JSON.stringify({
    name: 'Users', entry: 'users', reportId: 'catalog', format: 'CSV',
    enabled: false, frequency: 'DAILY', hour: 8, minute: 0, timeZone: 'UTC'
  })
})
if (!response.ok) throw new Error(String(response.status))
console.log(await response.json())
```

Check status even on HTTP 200. Run states are COMPLETED, WARNING and FAILED. HTTP errors include 400 for invalid input, 401 for reads without a session, 403 for denied access or invalid CSRF and 404 for missing schedules or files.

## FreeIPA delegation

The ADMIN application role exposes management commands. FreeIPA checks each operation against the signed-in operator’s permissions. In the group card, enter a manager login or select the option to assign a group. A manager can change membership. Assigning a manager requires separate permissions.

Open Password policies in Users. Reading a policy requires access to that policy. Delegate group password changes and Kerberos ticket lifetimes separately. For Kerberos, enter a user login. Leaving it blank selects the global policy. Resetting a user policy restores inheritance.

If access is denied, check the operator’s permissions in FreeIPA. If the policy cannot be reloaded after a write, verify the current value before retrying.
