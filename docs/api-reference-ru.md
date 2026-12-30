# REST API Sysadmin Anywhere

OpenAPI-примеры находятся в [ai-openapi.yaml](ai-openapi.yaml). Название файла сохранено ради существующих ссылок; сейчас он описывает реальные REST API каталога, инцидентов и инвентаризации.

## Адреса сервисов

При локальном запуске используются:

| Сервис | Адрес | Swagger UI | OpenAPI JSON |
| --- | --- | --- | --- |
| Directory | `http://localhost:8081` | `/swagger-ui/index.html` | `/v3/api-docs` |
| Inventory | `http://localhost:8082` | `/swagger-ui/index.html` | `/v3/api-docs` |
| Incident | `http://localhost:8083` | `/swagger-ui/index.html` | `/v3/api-docs` |

В production адреса зависят от reverse proxy и Docker-сети. Не публикуйте внутренние порты сервисов в интернет без TLS и сетевых ограничений.

## Аутентификация

В режиме AD, FreeIPA или OpenLDAP получите JWT в сервисе Directory с учётной записью настроенного каталога:

```http
POST http://localhost:8081/api/ldap/authenticate
Content-Type: application/json

{"username":"administrator","password":"<пароль>","service":"main"}
```

Ответ содержит `token`, `username` и `roles`. Передавайте токен в защищённые запросы:

```http
Authorization: Bearer <token>
```

Обычная LDAP-аутентификация выдаёт JWT сроком на один час. Каждый вошедший получает `ROLE_READER`; прямое членство в `CN=Domain Admins,CN=Users,<базовый DN домена>` дополнительно даёт `ROLE_ADMIN`. Другие точные DN групп задаются через `LDAP_ADMIN_GROUP_DNS` (разделитель `;`), точные имена учётных записей — через `LDAP_ADMIN_USERS` (разделитель `,`). Чтение доступно роли читателя через GET и LDAP search/count; изменение требует администратора. `LDAP_WMI_READ_USERS` разрешает указанным учётным записям только запросы `/api/wmi/execute` для инвентаризации, но не команды и вызовы методов. После изменения членства необходимо войти повторно. Для интеграций используйте отдельные ограниченные API-токены в разделе `/settings/api-tokens`: права можно разделить по сервису и типу операции, токен можно немедленно отозвать. Секрет токена показывается только при создании. Эндпоинты OpenAPI и Swagger UI доступны без токена.

| Право | Доступ |
| --- | --- |
| `directory:read` | Чтение объектов каталога, поиск LDAP и аудит |
| `directory:write` | Создание, изменение, удаление и массовые операции с объектами каталога |
| `remote:execute` | Удалённые WMI-запросы и команды |
| `inventory:read` | Чтение инвентаризации и её состояния |
| `incidents:read` | Просмотр инцидентов |
| `incidents:write` | Создание, обновление и закрытие инцидентов |

Срок API-токена — от 1 до 365 дней (по умолчанию 30). Каталог хранит только SHA-256-отпечаток токена; целиком секрет возвращается только при создании. Сервисы проверяют статус токена в Directory Service, поэтому отзыв действует сразу.

## Эндпоинты FreeIPA и OpenLDAP

Используйте префикс `/api/freeipa` или `/api/openldap` для настроенного каталога. Чтение доступно по JWT с ролью `ROLE_READER`. Для изменений в FreeIPA дополнительно нужны роль `ROLE_ADMIN` и соответствующие права в FreeIPA.

| Метод и путь после префикса каталога | Параметры |
| --- | --- |
| `GET /users`, `GET /groups` | Необязательный `query`. Возвращает `entries` и `limitReached`. |
| `GET /groups/membership-report` | Прямые связи и эффективный состав всех видимых групп. При `partial=true` данные неполны и экспорт запрещён. Для CSV через API расписаний Main используйте `entry=groups`, `reportId=membership`, `format=CSV`. |
| `GET /groups/members` | `group`. Возвращает DN прямых участников или имена пользователей POSIX. |
| `GET /organizational-units` (OpenLDAP) | Необязательный `parentDn` внутри настроенной ветки. Возвращает дочерние OU и `limitReached` если результат усечён до 100 записей. |
| `GET /organizational-units/scope` (OpenLDAP) | Возвращает `baseDn` или 404, если `OPENLDAP_OU_BASE_DN` не задан. |
| `GET /capabilities` (OpenLDAP) | Возвращает базу OU и доступность управления OU и парольными политиками по роли приложения и конфигурации. Для каждой операции действуют LDAP ACL. |
| `POST /organizational-units` (OpenLDAP) | Тело JSON: `name`, необязательные `parentDn` и `description`. По умолчанию используется настроенная база OU. Родительская запись должна находиться в этой ветке. Требуются `ROLE_ADMIN` и право добавления в LDAP. |
| `PUT /users/location`, `PUT /groups/location` (OpenLDAP) | Для пользователя передайте `login`, для группы — `group` в строке запроса. В JSON передайте текущий `sourceDn` из карточки и `parentDn` целевой OU. Нужны ADMIN и права LDAP. Флаги `moveUsers` и `moveGroups` доступны в `GET /capabilities`. Ответ 204 означает успех, 400 — выход за границы базы, 403 — отказ, 404 — объект или OU недоступны, 409 — конфликт имени, устаревший DN или защищённая запись. |
| `PUT /groups/name` (OpenLDAP) | `group` (параметр запроса), новое `name` (тело JSON). Переименовывает группу в настроенной базе. Группы, назначенные ролям приложения, защищены. |
| `DELETE /groups` (OpenLDAP) | `group` (параметр запроса). Удаляет группу. Группы, назначенные ролям приложения, защищены. |
| `PUT /users/login` (OpenLDAP) | Текущий `login` (параметр запроса), новый `login` (тело JSON). Переименовывает RDN входа в настроенной базе пользователей. |
| `DELETE /users` (OpenLDAP) | `login` (параметр запроса). Удаляет пользователя. Переименование и удаление требуют `ROLE_ADMIN` и соответствующих LDAP-прав. DN-ссылки обрабатывает сервер по своей конфигурации. Назначения POSIX `memberUid` обновляются отдельно. |
| `PUT /groups/description` (OpenLDAP) | `group` (параметр запроса), `description` (тело JSON). Пустая строка очищает описание. Требуются `ROLE_ADMIN` и право записи в LDAP. В поле `expected` передайте массив исходных описаний, например `["Team"]` или `[]` при отсутствии описания. При несовпадении сервер вернёт 409. Без `expected` проверка исходных данных пропускается. |
| `DELETE /organizational-units` (OpenLDAP) | `dn` (параметр запроса). Удаляет пустую OU внутри заданной ветки. Требуются `ROLE_ADMIN` и право удаления в LDAP. Непустая OU возвращает 409. |
| `PUT /organizational-units/location` (OpenLDAP) | `dn` (параметр запроса). В теле JSON передайте `name` и при необходимости `parentDn` (по умолчанию текущий родитель). Переименовывает или перемещает OU внутри заданной ветки. Требуются `ROLE_ADMIN` и разрешение LDAP Modify DN. |
| `PUT /organizational-units/description` (OpenLDAP) | `dn` подразделения внутри заданной ветки (параметр запроса), `description` (тело JSON). Пустая строка очищает описание. Требуются `ROLE_ADMIN` и право записи в LDAP. |
| `GET /password-policies` (OpenLDAP) | Возвращает видимые записи `pwdPolicy` непосредственно под `OPENLDAP_POLICY_BASE_DN` и признак усечения `limitReached`. |
| `PUT /users/password-policy` (OpenLDAP) | `login` (параметр запроса). Передайте `{"policyDn":"<DN>"}` для назначения видимой политики из настроенной базы или `{"clear":true}` для снятия назначения. Требуются `ROLE_ADMIN` и право записи `pwdPolicySubentry` в LDAP. |
| `PUT /users/account-lock` (OpenLDAP) | `login` и `action` (`LOCK` или `UNLOCK`) в запросе. Требуются `ROLE_ADMIN`, настроенная база политик, активный `ppolicy` и право записи `pwdAccountLockedTime` в LDAP. |
| `PUT /users/password/change` (OpenLDAP) | Вошедший пользователь меняет свой пароль. Тело JSON: `currentPassword`, `newPassword`. После успеха войдите заново. |
| `PUT /users/password/reset` (OpenLDAP) | `login` (параметр запроса), `newPassword` (тело JSON). Требуются `ROLE_ADMIN` и право сброса пароля в LDAP. Обе парольные операции используют LDAP Password Modify через проверяемый LDAPS. |
| `GET /users/password-policy` (OpenLDAP) | `login` (параметр запроса). Читает видимый `pwdPolicySubentry` пользователя и разрешённые параметры, а также видимое значение `accountLockedTime`. Возвращает `VISIBLE`, `UNAVAILABLE` для недоступной политики или `NO_VISIBLE_ASSIGNMENT`. Сервер может применять политику по умолчанию или правила выбора. |
| `GET /users/attributes` (OpenLDAP) | `login` (параметр запроса). Возвращает профиль и доступные для чтения имя, фамилию или домашний каталог. |
| `PUT /users/attributes` (OpenLDAP) | `login` (параметр запроса). В теле JSON передайте `commonName` при входе по uid и `surname` для inetOrgPerson либо абсолютный `homeDirectory` для posixAccount. При входе по cn опустите `commonName`. Требуются `ROLE_ADMIN` и право записи LDAP. Недоступные или многозначные атрибуты возвращают 409. В поле `expected` передайте исходный объект `attributes` из GET. При несовпадении сервер вернёт 409. Без `expected` проверка исходных данных пропускается. |
| `GET /users/profile` (OpenLDAP) | Возвращает настроенные `loginAttribute` и класс пользователей `objectClass`. |
| `POST /users` (OpenLDAP) | Тело JSON: `login`, `commonName` и `surname` для `inetOrgPerson` либо `uidNumber`, `gidNumber` и абсолютный `homeDirectory` для `posixAccount`. Требуются `ROLE_ADMIN` и право добавления в LDAP. Запись создаётся без пароля. |
| `POST /groups` (OpenLDAP) | Тело JSON: `name`, `type` (`NAMES`, `UNIQUE_NAMES`, `POSIX`), `gidNumber` для POSIX, `initialMember` (обязательный DN для DN-групп или необязательный UID для POSIX). Требуются `ROLE_ADMIN` и право добавления в LDAP. |
| `GET /groups/effective-members` (OpenLDAP) | `group` (параметр запроса). Раскрывает доступные вложенные группы в настроенных базах и возвращает `members` с полями `value` и `type` (`DN` или `UID`). Имена POSIX возвращаются в исходном виде. `partial` отмечает неразрешимые видимые ссылки или лимит обхода (100 LDAP-запросов, 1 000 назначений). Видимость назначений определяет LDAP ACL. |
| `PUT /groups/members` (OpenLDAP) | `group`, `add` (параметры запроса), `member` (тело JSON). Требуются `ROLE_ADMIN` и право записи в LDAP. Повтор возвращает 204. При удалении последнего обязательного DN возвращается 409. |
| `GET /schema` (OpenLDAP) | Возвращает DN схемы базы групп и доступные оператору определения `objectClasses` и `attributeTypes`. Если определения недоступны, возвращает 404. |
| `POST /users` (FreeIPA) | `name` (параметр запроса), `firstName`, `lastName` (тело JSON) |
| `PUT /users/attributes` (FreeIPA) | `name` (параметр запроса), объект JSON с изменёнными полями из `givenname`, `sn`, `cn`, `mail`, `homedirectory`, `loginshell` |
| `PUT /users/email` (FreeIPA) | `name` (параметр запроса), `email` (тело JSON) |
| `PUT /users/password` (FreeIPA) | `name` (параметр запроса), `password` (тело JSON) |
| `PUT /users/preserve`, `PUT /users/restore` (FreeIPA) | `name` (параметр запроса). Удаление активного пользователя с сохранением записи или восстановление записи по логину. |
| `DELETE /users` (FreeIPA) | `name` (параметр запроса) |
| `POST /groups`, `PUT /groups` (FreeIPA) | `name` (параметр запроса), `description` (тело JSON), `posix`, `gidNumber`. POST по умолчанию создаёт POSIX-группу. При PUT значение `posix: true` преобразует группу в POSIX. Необязательное поле `gidNumber` задаёт GID. |
| `DELETE /groups` (FreeIPA) | `name` (параметр запроса) |
| `PUT /users/status` (FreeIPA) | `username`, `disabled` |
| `PUT /groups/member-managers` (FreeIPA) | `name`, `manager`, `managerGroup`, `add` (параметры запроса) |
| `PUT /groups/members` (FreeIPA) | `group`, `member`, необязательный `nestedGroup` |
| `DELETE /groups/members` (FreeIPA) | `group`, `memberDn` |

В режиме Microsoft Entra ID пользователи входят через основное приложение и просматривают каталог с делегированным доступом к Microsoft Graph. Вход через LDAP API в этом режиме недоступен. Примеры ниже относятся к Active Directory.

## Active Directory Group Policy

`GET /api/ldap/group-policies`. Возвращает список объектов GPO и их метаданные из AD. Требуется роль `ROLE_ADMIN`.

`GET /api/ldap/group-policies/links` возвращает прямые привязки. `GET /api/ldap/group-policies/inheritance?targetDn=...` возвращает ссылки, допущенные по наследованию в цепочке домена и OU. Поле `order` содержит позицию в `gPLink` исходного контейнера. Расчёт применимости по сайту, правам и WMI выполняется отдельно. Обе операции требуют `ROLE_ADMIN`.

`GET /api/ldap/group-policies/inheritance/report?targetDn=...` возвращает DN цели и те же ссылки с видимым названием, состояниями пользовательской и компьютерной частей и их версиями в AD. Передайте `siteDn`, чтобы включить ссылки выбранного сайта AD. Блокировка наследования исключает обычные ссылки сайта и сохраняет включённые принудительные ссылки. Недоступные данные возвращаются как `null`. Диалог наследования экспортирует строки в CSV. Требуется `ROLE_ADMIN`.

Поле `wmiFilter` имеет статус `CONFIGURED`, если Directory нашёл фильтр в текущем домене, `UNRESOLVED`, если объект недоступен или принадлежит другому домену, `INVALID_REFERENCE` для неверного формата и `NOT_REPORTED`, если LDAP не вернул ссылку. Настроенный фильтр требуется вычислить на целевом компьютере. [Проверка WMI-фильтра в Windows](https://learn.microsoft.com/en-us/openspecs/windows_protocols/ms-gpol/494e3623-391d-40ba-a648-672119a07b5f)

Поле `applyPermissions` содержит разрешающие и запрещающие записи DACL в порядке списка доступа. Для каждой записи показаны SID получателя и признак наследования. Недоступный или частично разобранный DACL имеет отдельный статус. Для расчёта эффективных прав требуется контекст безопасности целевой учётной записи Windows. [Расширенное право Apply Group Policy](https://learn.microsoft.com/en-us/windows/win32/adschema/r-apply-group-policy)

`GET /api/ldap/group-policies/target?targetDn=...` возвращает привязки контейнера и `revision`. Для `PUT /api/ldap/group-policies/target/link` передайте `targetDn`, `policyDn`, `remove`, `order`, `enabled` и `enforced` как параметры запроса, а `revision` из ответа GET как поле JSON. При HTTP 409 загрузите контейнер заново. Для `PUT /api/ldap/group-policies/name` передайте `policyDn` как параметр запроса и `displayName` в JSON. Запись требует роли администратора приложения и соответствующих прав в AD.

`PUT /api/ldap/group-policies/sections?policyDn=...` принимает JSON с исходным `flags` и значениями `userEnabled`, `computerEnabled`. `PUT /api/ldap/group-policies/target/inheritance?targetDn=...` принимает исходное `options` (поле `inheritanceOptions` из ответа GET, включая null) и `blocked`. `GET /api/ldap/group-policies/sysvol?policyDn=...` возвращает состояние шаблона и версии AD и SYSVOL. Требуется роль `ROLE_ADMIN`.

Карточки объектов FreeIPA доступны через `GET /api/freeipa/users/details?name=...` и `GET /api/freeipa/groups/details?name=...`. Оба запроса требуют `ROLE_READER` и возвращают JSON-объект с видимыми атрибутами профиля и членства в виде массивов строк. Запрос выполняется с правами вошедшего оператора FreeIPA.

## Политики FreeIPA

`GET /api/freeipa/password-policies` возвращает глобальную и групповые политики и признак усечения. `GET /api/freeipa/password-policies/effective?username=...` читает действующую политику пользователя. `POST`, `PUT` и `DELETE` на `/api/freeipa/password-policies?name=...` управляют политикой группы. Для изменения глобальной политики используйте имя `global_policy`. POST и PUT принимают JSON с параметрами FreeIPA, включая обязательный при создании `cospriority`. `GET` и `PUT /api/freeipa/kerberos-policy` принимают необязательный `username`. PUT принимает `lifetimeSeconds` и/или `renewableSeconds`. `DELETE /api/freeipa/kerberos-policy/user?username=...` сбрасывает настройки пользователя. Все операции требуют `ROLE_ADMIN` и соответствующих разрешений FreeIPA.

`GET /api/freeipa/hbac/rules` возвращает правила HBAC и признак усечения. `POST /api/freeipa/hbac/test` принимает `username`, `targetHost` и `service` в JSON и запускает симуляцию FreeIPA. Ответ содержит решение симуляции, сопоставленные правила, предупреждения и ошибки. Обе операции требуют `ROLE_ADMIN`.

`POST /api/freeipa/hbac/rules?name=...` создаёт правило, `PUT` меняет описание, `DELETE` удаляет правило. POST и PUT принимают `description` в JSON. Новое правило получает стандартное состояние FreeIPA и пустые назначения. `PUT /api/freeipa/hbac/rules/status` принимает `name` и `enabled`. `GET /api/freeipa/hbac/rules/members?name=...` возвращает текущие назначения. `PUT /api/freeipa/hbac/rules/members` принимает `name`, `type`, `value` и `add`. Типы назначений: `USER`, `GROUP`, `HOST`, `HOSTGROUP`, `SERVICE`, `SERVICEGROUP`. Нужны роль администратора приложения и разрешения FreeIPA.

`PUT /api/freeipa/hbac/rules/category` принимает `name`, `category` (`USER`, `HOST`, `SERVICE`) и `all`. При конфликте с явными назначениями FreeIPA отклоняет переключение. `GET /api/freeipa/sudo/rules` перечисляет правила sudo с описанием, порядком, состоянием и признаком усечения. Обе операции требуют `ROLE_ADMIN`.

`POST /api/freeipa/sudo/rules?name=...` создаёт правило, `PUT` меняет описание и порядок, `DELETE` удаляет правило. POST и PUT принимают JSON с `description` и `order`. `PUT /api/freeipa/sudo/rules/status` принимает `name` и `enabled`. `GET /api/freeipa/sudo/rules/members?name=...` возвращает прямые назначения. `PUT /api/freeipa/sudo/rules/members` принимает `name`, `type`, `value` и `add`. Поддерживаются `USER`, `GROUP`, `HOST`, `HOSTGROUP`, `ALLOW_COMMAND`, `ALLOW_COMMAND_GROUP`, `DENY_COMMAND`, `DENY_COMMAND_GROUP`, `RUN_AS_USER`, `RUN_AS_USER_GROUP` и `RUN_AS_GROUP`. Требуются роль администратора приложения и разрешения FreeIPA.

`PUT /api/freeipa/sudo/rules/category` принимает `name`, `category` (`USER`, `HOST`, `COMMAND`, `RUN_AS_USER`, `RUN_AS_GROUP`) и `all`. Режимы категорий возвращаются в `allCategories` в ответе `GET /api/freeipa/sudo/rules/members`.

`PUT /api/freeipa/sudo/rules/options` принимает `name`, `add` и JSON с полем `value`. Текущие параметры возвращаются в `options` в ответе `GET /api/freeipa/sudo/rules/members`. Повторное добавление присутствующего параметра и повторное удаление отсутствующего параметра считаются успешными.

`GET /api/freeipa/sudo/catalog?catalog=COMMAND|GROUP` возвращает справочник команд или групп команд. POST, PUT и DELETE принимают `catalog` и `name`; POST и PUT также принимают JSON с `description`. `GET /api/freeipa/sudo/catalog/group-members?group=...` возвращает состав группы. PUT на тот же путь принимает JSON с `command` и `add`. Команды хранятся как записи FreeIPA. Требуются роль администратора приложения и разрешения FreeIPA.

## Парольные политики Active Directory

Доступно администраторам. `GET /api/ldap/password-policies/domain` читает политику домена. `GET /api/ldap/password-policies` перечисляет PSO и прямые назначения. `GET /api/ldap/password-policies/resultant?userDn=...` читает PSO, рассчитанный AD, и возвращает 204, если атрибут `msDS-ResultantPSO` отсутствует. `PUT /api/ldap/password-policies/subjects` принимает параметры `policyDn`, `subjectDn` и `assigned`. Назначение разрешено пользователям и глобальным группам безопасности в домене. Интервалы в ответах выражены в секундах. Особые значения AD, которые нельзя выразить длительностью, и недоступные атрибуты представлены как null.

`POST /api/ldap/password-policies?name=...` создаёт PSO с настройками в JSON. `PUT /api/ldap/password-policies?policyDn=...` принимает JSON с объектами `expected` (исходные настройки) и `settings` (новые). `DELETE /api/ldap/password-policies?policyDn=...` удаляет PSO. Поля настроек: `precedence`, `minimumLength`, `historyLength`, `complexity`, `reversibleEncryption`, `minimumAgeSeconds`, `maximumAgeSeconds`, `lockoutThreshold`, `lockoutDurationSeconds`, `lockoutWindowSeconds`. `maximumAgeSeconds: null` задаёт неограниченный срок действия. Изменения выполняются от имени текущего пользователя AD.

## Примеры

### Поиск в Active Directory

`searchScope`: `0` — одна запись, `1` — один уровень, `2` — поддерево.

```http
POST http://localhost:8081/api/ldap/search
Authorization: Bearer <token>
Content-Type: application/json

{"distinguishedName":"DC=example,DC=com","filter":"(objectClass=user)","searchScope":2,"attributes":["cn","mail","sAMAccountName"]}
```

### Постраничный список пользователей

Передавайте `filters` и `attributes`. Для нескольких атрибутов повторяйте query-параметр `attributes`:

```http
GET http://localhost:8081/api/users?page=0&size=20&filters=%28objectClass%3Duser%29&attributes=cn&attributes=mail
Authorization: Bearer <token>
```

### Массовое отключение пользователей

```http
POST http://localhost:8081/api/users/bulk/change-status
Authorization: Bearer <token>
Content-Type: application/json

{"distinguishedNames":["CN=Alex Morgan,OU=Users,DC=example,DC=com"],"accountDisabled":true}
```

Результат содержит количество обработанных записей и список ошибок по объектам.

### Разблокировка пользователя Active Directory

`POST /api/users/unlock?distinguishedName=<DN в URL-кодировке>` возвращает 204 при успехе. Требуются сеанс администратора приложения и право записи `lockoutTime` на объект пользователя в AD.

### Создание подразделения Active Directory

`POST /api/ldap/organizational-units` принимает JSON с полями `parentDn`, `name` и необязательным `description`. Родителем может быть корень текущего домена или существующее подразделение в нём. При успехе API возвращает 201 и DN созданного подразделения обычным текстом. Требуются роль администратора приложения и разрешение AD на создание подразделения в выбранной ветке.

Для изменения существующего подразделения отправьте `PUT /api/ldap/organizational-units/description?distinguishedName=<DN в URL-кодировке>` со строковым полем `description` в JSON. Пустая строка очищает атрибут. При успехе API возвращает 204. Требуются роль администратора приложения и право записи описания подразделения в AD.

`PUT /api/ldap/organizational-units/location?distinguishedName=<DN в URL-кодировке>` принимает поля `parentDn` и `name`. Операция переименовывает или перемещает подразделение вместе с дочерними объектами и возвращает итоговый DN обычным текстом. Требуются роль администратора приложения и права AD на соответствующее переименование или перемещение.

`DELETE /api/ldap/organizational-units?distinguishedName=<DN в URL-кодировке>` удаляет пустое подразделение. При успехе API возвращает 204, при наличии дочерних объектов — 409, при отсутствии подразделения — 404. Требуются роль администратора приложения и право удаления подразделения в AD.

### Изменение карточки принтера Active Directory

`POST /api/printers/metadata?distinguishedName=<DN в URL-кодировке>` обновляет `description` и `location` опубликованного принтера. Передайте нужные поля в JSON. Пропущенное поле или `null` сохраняет значение, пустая строка очищает его. При успехе API возвращает 204. Требуются роль администратора приложения и соответствующие права записи в AD.

### Состояние инвентаризации

```http
GET http://localhost:8082/api/inventory/health?staleDays=30
Authorization: Bearer <token>
```

### Список инцидентов

Укажите `severity` и `status`; для выборки без фильтра по конкретному значению используйте `ALL`.

```http
GET http://localhost:8083/api/incidents?page=0&size=20&severity=ALL&status=OPEN
Authorization: Bearer <token>
```

## Доступ и права

Операции управления каталогом, инцидентами и инвентаризацией требуют действующий JWT с ролью администратора. Для массовых изменений сначала проверьте DN и состав запроса: API выполнит переданные операции сразу и вернёт результаты отдельно для обработанных объектов и ошибок.
