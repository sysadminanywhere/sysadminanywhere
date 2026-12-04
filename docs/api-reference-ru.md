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
| `GET /groups/members` | `group`. Возвращает DN прямых участников или имена пользователей POSIX. |
| `GET /users/profile` (OpenLDAP) | Возвращает настроенные `loginAttribute` и класс пользователей `objectClass`. |
| `POST /users` (OpenLDAP) | Тело JSON: `login`, `commonName` и `surname` для `inetOrgPerson` либо `uidNumber`, `gidNumber` и абсолютный `homeDirectory` для `posixAccount`. Требуются `ROLE_ADMIN` и право добавления в LDAP. Запись создаётся без пароля. |
| `POST /groups` (OpenLDAP) | Тело JSON: `name`, `type` (`NAMES`, `UNIQUE_NAMES`, `POSIX`), `gidNumber` для POSIX, `initialMember` (обязательный DN для DN-групп или необязательный UID для POSIX). Требуются `ROLE_ADMIN` и право добавления в LDAP. |
| `PUT /groups/members` (OpenLDAP) | `group`, `add` (параметры запроса), `member` (тело JSON). Требуются `ROLE_ADMIN` и право записи в LDAP. Повтор возвращает 204. При удалении последнего обязательного DN возвращается 409. |
| `GET /schema` (OpenLDAP) | Возвращает DN схемы базы групп и доступные оператору определения `objectClasses` и `attributeTypes`. Если определения недоступны, возвращает 404. |
| `POST /users` (FreeIPA) | `name` (параметр запроса), `firstName`, `lastName` (тело JSON) |
| `PUT /users/email` (FreeIPA) | `name` (параметр запроса), `email` (тело JSON) |
| `PUT /users/password` (FreeIPA) | `name` (параметр запроса), `password` (тело JSON) |
| `DELETE /users` (FreeIPA) | `name` (параметр запроса) |
| `POST /groups`, `PUT /groups` (FreeIPA) | `name` (параметр запроса), `description` (тело JSON) |
| `DELETE /groups` (FreeIPA) | `name` (параметр запроса) |
| `PUT /users/status` (FreeIPA) | `username`, `disabled` |
| `PUT /groups/members` (FreeIPA) | `group`, `member`, необязательный `nestedGroup` |
| `DELETE /groups/members` (FreeIPA) | `group`, `memberDn` |

В режиме Microsoft Entra ID пользователи входят через основное приложение и просматривают каталог с делегированным доступом к Microsoft Graph. Вход через LDAP API в этом режиме недоступен. Примеры ниже относятся к Active Directory.

## Active Directory Group Policy

`GET /api/ldap/group-policies`. Возвращает список объектов GPO и их метаданные из AD. Требуется роль `ROLE_ADMIN`.

`GET /api/ldap/group-policies/links` возвращает прямые привязки. `GET /api/ldap/group-policies/inheritance?targetDn=...` возвращает ссылки, допущенные по наследованию в цепочке домена и OU. Поле `order` содержит позицию в `gPLink` исходного контейнера. Расчёт применимости по сайту, правам и WMI выполняется отдельно. Обе операции требуют `ROLE_ADMIN`.

`GET /api/ldap/group-policies/target?targetDn=...` возвращает привязки контейнера и `revision`. Для `PUT /api/ldap/group-policies/target/link` передайте `targetDn`, `policyDn`, `remove`, `order`, `enabled` и `enforced` как параметры запроса, а `revision` из ответа GET как поле JSON. При HTTP 409 загрузите контейнер заново. Для `PUT /api/ldap/group-policies/name` передайте `policyDn` как параметр запроса и `displayName` в JSON. Запись требует роли администратора приложения и соответствующих прав в AD.

`PUT /api/ldap/group-policies/sections?policyDn=...` принимает JSON с исходным `flags` и значениями `userEnabled`, `computerEnabled`. `PUT /api/ldap/group-policies/target/inheritance?targetDn=...` принимает исходное `options` (поле `inheritanceOptions` из ответа GET, включая null) и `blocked`. `GET /api/ldap/group-policies/sysvol?policyDn=...` возвращает состояние шаблона и версии AD и SYSVOL. Требуется роль `ROLE_ADMIN`.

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
