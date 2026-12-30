# Sysadmin Anywhere 5.5.0

## Directory management

- FreeIPA and OpenLDAP users can export direct and effective group membership from the Groups page. Administrators can schedule the CSV and review run history. The report respects the visibility of the account running it.
- The change journal records denied operations and partial results. A missing response after a write can require refreshing the object before deciding whether to retry.
- OpenLDAP supports moving users and groups between configured organizational units through the UI and API. Available operations depend on the directory schema and permissions.
- OpenLDAP user edits and group description changes from the UI now include the original values. Directory returns HTTP 409 if the values have changed. API clients can opt in with `expected` as described in the [API reference](api-reference-en.md). Older requests without this field retain their previous behavior. The edit lock coordinates requests within one Directory instance. It cannot serialize writes from other instances or external LDAP tools.
- Administrators can manage report schedules through the Main REST API for AD, FreeIPA and OpenLDAP. See the [English](user-guide-en.md) and [Russian](user-guide-ru.md) guides for examples.

## Installation and limits

Use the same 5.5.0 tag for all four application images once published. Before starting Directory, replace the sample LDAP host with a reachable directory server and configure certificate trust. Follow the [backup and recovery instructions](upgrade-and-recovery.md) before upgrading.

The production Compose file waits for a healthy database before starting n8n. An empty database name defaults to `sysadminanywhere`. Empty Inventory and WEF cron settings default to daily at midnight in the scheduler time zone. Explicit settings in the sample environment take precedence.

The FreeIPA and OpenLDAP membership report counts groups with no visible members toward its 100,000-row limit. Exceeding a limit prevents an incomplete export. The 5,000 distinct user DN limit is separate from the direct link and output row limits.
