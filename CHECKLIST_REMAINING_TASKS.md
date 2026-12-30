# Чек-лист оставшихся задач по реализации поддержки каталогов

## Общая инфраструктура ✅

- [x] **DirectoryProvider enum поддерживается**: В коде есть `com.sysadminanywhere.common.directory.DirectoryProvider` с вариантами AD, FREEIPA, OPENLDAP, ENTRA_ID
- [x] **Spring property `app.directory.provider`**: Используется во всех модулях для смены провайдера
- [x] **JwtService с provider claim**: Токены содержат `directoryProvider` claim, `parseAndValidate()` корректно парсит провайдера
- [x] **SecurityConfig разбирает провайдера**: Different security rules for AD, FREEIPA, OPENLDAP, ENTRA_ID
- [x] **MainLayout, UsersView, GroupsView**: Используют `directoryProvider` для отображения разного UI

**Статус**: Инфраструктура полностью готова. Можно тестировать с любым провайдером.

---

## Этап 1: Запуск существующих тестов с разными провайдерами

### 1.1 CatalogViewTest - проверка выбору провайдера
**Файл**: `main\src\test\java\com\sysadminanywhere\views\management\CatalogViewTest.java`
- [ ] Запустить с `DirectoryProvider.AD` (по умолчанию)
- [ ] Запустить с `DirectoryProvider.FREEIPA`
- [ ] Запустить с `DirectoryProvider.OPENLDAP`
- [ ] Запустить с `DirectoryProvider.ENTRA_ID`

**Что проверяет**:
- Выбор адаптера (строка 62: `@EnumSource(DirectoryProvider.class)`)
- Доступ к меню и карточкам в RU/EN
- Возврат к одноимённому пользователю Graph по ID
- Очистка состава при отказе чтения второй группы LDAP

**Ожидаемый результат**: Тесты должны проходить для всех провайдеров, с учетом различий в API

---

### 1.2 DirectoryBrowseServiceTest - базовый сервис
**Файл**: `main\src\test\java\com\sysadminanywhere\service\DirectoryBrowseServiceTest.java`
- [ ] СоздатьDirectoryBrowseService с `DirectoryProvider.ENTRA_ID`
- [ ] СоздатьDirectoryBrowseService с `DirectoryProvider.FREEIPA`
- [ ] СоздатьDirectoryBrowseService с `DirectoryProvider.OPENLDAP`
- [ ] СоздатьDirectoryBrowseService с `DirectoryProvider.AD`

**Что проверяет**: Базовые операции прохода по каталогу

**Ожидаемый результат**: Сервис инициализируется для всех провайдеров

---

### 1.3 JwtServiceTest - проверка токенов с provider
**Файл**: `directory\src\test\java\com\sysadminanywhere\directory\service\JwtServiceTest.java`
- [ ] Тест: `assertEquals(DirectoryProvider.AD, principal.provider())` - AD токен
- [ ] Тест: `freeIpaTokenIdentifiesItsDirectoryProviderAndRoles` - FreeIPA токен
- [ ] Проверить: FREEIPA и OPENLDAP токены корректно идентифицируют провайдера и роли

**Ожидаемый результат**: JWT токены содержат правильный `directoryProvider` claim

---

## Этап 2: FreeIPA проверки (по пункту 92 плана)

### 2.1 FreeIpaAdminServiceTest - администерство FreeIPA
**Файл**: `directory\src\test\java\com\sysadminanywhere\directory\service\FreeIpaAdminServiceTest.java`
- [ ] Создать профиль с `DirectoryProvider.FREEIPA, "dc=example,dc=test", true, true`
- [ ] Проверить операции админа: создание, изменение, членство
- [ ] Проверить под ролью READER и ADMIN

**Что нужно добавить** (по плану пункта 92):
- [ ] Проверить под каждой ролью (читатель, оператор с делегированными правами, администратор)
- [ ] Проверить отказ читателю прямым вызовом API
- [ ] Проверить частичный отказ делегированному оператору
- [ ] Проверить сохранение вложенных связей
- [ ] Проверить итоговый состав и восстановление исходных групп

---

### 2.2 FreeIPA: массовое изменение членства
**API endpoints** (из плана от 13.12.2026):
- [ ] `PUT /api/freeipa/groups/user-members?group=test&login=user&add=true`
- [ ] Каждый запрос обрабатывает одного пользователя с правами текущего оператора
- [ ] FreeIPA тип участника фиксирован как user
- [ ] OpenLDAP разрешает имя пользователя в настроенной базе

**Что проверить**:
- [ ] Админ может отметить записи, выбрать добавление в группу или удаление
- [ ] В Entra ID эти команды скрыты (уже учтено в плане)
- [ ] Общий отчёт показывает результат для каждой записи
- [ ] Повтор с подтверждением доступен для явных отказов 400, 403, 404 и 409
- [ ] Потеря ответа, истечение сеанса и ограничение частоты останавливают отправку
- [ ] Успешные, неопределённые и пропущенные операции в повтор не включаются

---

### 2.3 FreeIPA: пагинация и поиск
**Из плана от 13.12.2026**:
- [ ] Directory принимает параметр `limit` от 1 до 1000, по умолчанию 100
- [ ] При увеличенном лимите сервис запрашивает LDAP-страницы по 100 в рамках одного соединения
- [ ] При отсутствии поддержки постраничного запроса используется обычный ответ сервера
- [ ] Признак `limitReached` учитывает серверный лимит, переполнение, отсутствие прогресса и предел в 20 запросов
- [ ] В интерфейсе поиск загружает до 1000 записей
- [ ] Представление хранит отдельные результаты для списка и прямых участников
- [ ] Кнопки перехода показывают по 100 строк без повторного обращения к каталогу
- [ ] Переход очищает выбор, повторный поиск обновляет данные
- [ ] Для состава группы используется уже полученный список участников

**Что проверить**:
- [ ] Лимит 1000 записей в поиске
- [ ] Предупреждение о неполной выдаче при достижении лимита
- [ ] Кнопки пагинации (по 100 строк)
- [ ] Смена состава между запросами
- [ ] Серверные ограничения (лимит 20 запросов)

---

## Этап 3: OpenLDAP проверки

### 3.1 OpenLdapProfileTest - профиль OpenLDAP
**Файл**: `directory\src\test\java\com\sysadminanywhere\directory\service\OpenLdapProfileTest.java`
- [ ] Создать профиль с вариантами: `uid`, `cn`, `inetOrgPerson`, `posixAccount`
- [ ] Проверить DN с запятой, несовпадение cn и uid
- [ ] Недоступный и многозначный uid
- [ ] Удаление одной прямой связи uniqueMember
- [ ] Конфликт схемы 409

**Что проверить** (по плану):
- [ ] Различать блокировку и отключение
- [ ] Строить поля по схеме и доступным возможностям
- [ ] Проверить DN и OU после переноса
- [ ] member, uniqueMember и memberUid
- [ ] Последний участник
- [ ] ACL и ppolicy
- [ ] Различать схемы групп, отсутствие ppolicy и частичные ACL

---

### 3.2 OpenLdapMembershipServiceTest - членство
**Файл**: `directory\src\test\java\com\sysadminanywhere\directory\service\OpenLdapMembershipServiceTest.java`
- [ ] Тесты с `DirectoryProvider.OPENLDAP`
- [ ] Проверить profile с `inetOrgPerson` и `posixAccount`
- [ ] Проверить member/uniqueMember/memberUid

---

### 3.3 BulkMoveTest - массовый перенос
**Файл**: `directory\src\test\java\com\sysadminanywhere\directory\service\BulkMoveTest.java`
- [ ] Тест с `DirectoryProvider.OPENLDAP` (и FreeIPA, AD)
- [ ] mock(FreeIpaProfile.class), mock(OpenLdapProfile.class), DirectoryProvider.OPENLDAP
- [ ] Проверить: DN с запятой, несовпадение cn и uid, недоступный и многозначный uid
- [ ] Удаление одной прямой связи uniqueMember
- [ ] Конфликт схемы 409

---

## Этап 4: Entra ID проверки

### 4.1 EntraSecurityConfiguration - настройка
**Файл**: `main\src\main\java\com\sysadminanywhere\config\EntraSecurityConfiguration.java`
- [ ] Условие: `@ConditionalOnProperty(name = "app.directory.provider", havingValue = "ENTRA_ID")`
- [ ] Требуется: `ENTRA_CLIENT_SECRET` в локальном окружении Main
- [ ] Настройка: `ENTRA_TENANT_ID`, `ENTRA_CLIENT_ID`, `ENTRA_REDIRECT_URI`
- [ ] Роли: `SysadminAnywhere.Reader`, `SysadminAnywhere.Admin`

**Что нужно сделать** (по плану пункта 166):
- [ ] Получить/test Microsoft Entra ID tenant
- [ ] Добавить `ENTRA_CLIENT_SECRET` в docker-compose/env файл
- [ ] Настроить redirect URI: `http://localhost:8080/login/oauth2/code/entra`
- [ ] Добавить роль `SysadminAnywhere.Reader`
- [ ] Проверить компонентные проверки: вход, чтение пользователей/групп
- [ ] Проверить обработку ошибок: 401, 403, 429 с Retry-After
- [ ] Проверить: пагинация, отказ в согласии, 403 и 429 с Retry-After на тестовом tenant

---

### 4.1 EntraGraphService - Graph API операции
**Файл**: `main\src\main\java\com\sysadminanywhere\service\EntraGraphService.java`
- [ ] Условие: `@ConditionalOnProperty(name = "app.directory.provider", havingValue = "ENTRA_ID")`
- [ ] Чтение карточек и разрешённых изменений
- [ ] Проверка 401, 403 и 429 с Retry-After
- [ ] Пagination (пагинация)
- [ ] Чтение лицензий, ролей и источника синхронизации (по плану - "в эту проверку не входит")
- [ ] Для применимых объектов: восстановление, административные единицы, роли и лицензии

---

### 4.3 MainLayout Entra ID handling
**Файл**: `main\src\main\java\com\sysadminanywhere\views\MainLayout.java`
- [ ] Строка 162: `if (directoryProvider != DirectoryProvider.AD)`
- [ ] Строка 289: `if (directoryProvider == DirectoryProvider.ENTRA_ID)`
- [ ] Строка 298: `if (directoryProvider != DirectoryProvider.AD`
- [ ] Строка 305: `if (directoryProvider == DirectoryProvider.AD && ("management/freeipa".equals(path)`
- [ ] Строка 331: `boolean sharedCatalog = directoryProvider != DirectoryProvider.AD`
- [ ] Строка 339: `if (directoryProvider == DirectoryProvider.AD && !tourChecked && !signIn)`

**Что сделать**: Убедиться, что Entra ID маршруты работают корректно в MainLayout

---

## Этап 5: Отчёты и аудит

### 5.1 Остаточные пункты из общих разделов

**Матрица операций** (пункт 20 плана):
- [ ] Создать таблицу `провайдер × объект × действие × роль`
- [ ] Для каждой строки указать: доступный API, ограничение схемы или прав, тест
- [ ] Проверить прямые ссылки и отсутствие переключения на AD при ошибке выбранного каталога

**Карточки, пагинация, поиск** (пункт 23):
- [ ] Унифицировать пагинацию (лимиты 1-1000)
- [ ] По умолчанию limit=100
- [ ] При увеличенном лимите запрашивать LDAP-страницы по 100 в рамках одного соединения
- [ ] При отсутствии поддержки постраничного запроса - обычный ответ сервера
- [ ] Признак `limitReached` учитывает серверный лимит, переполнение, отсутствие прогресса и предел в 20 запросов
- [ ] В интерфейсе поиск загружает до 1000 записей
- [ ] Представление хранит отдельные результаты для списка и прямых участников
- [ ] Кнопки перехода показывают по 100 строк без повторного обращения к каталогу
- [ ] Переход очищает выбор, повторный поиск обновляет данные
- [ ] Для состава группы используется уже полученный список участников

**Просмотр структуры** (пункт 24):
- [ ] AD: дерево контейнеров, домены, OU
- [ ] FreeIPA: иерархия, хосты, HBAC, sudo, политики паролей
- [ ] OpenLDAP: DN, OU, схемы, member, uniqueMember, memberUid, ACL, ppolicy
- [ ] Entra ID: административные единицы, динамические группы, ограничения

**Отчёты и расписания** (пункт 25):
- [ ] Добавить доступные типы объектов, фильтры, сравнение, экспорт
- [ ] Привязать фоновые задания к отдельным полномочиям провайдера
- [ ] Аудит изменений с оператором, идентификатором объекта и результатом
- [ ] Исключить пароли, токены и секреты из логов

**Параллельные изменения** (пункт 27):
- [ ] Проверить повторные записи, частичные отказы, удаление, восстановление
- [ ] AD: после нового входа Directory открывает LDAP-соединение заново
- [ ] AD: удаление и повторное создание оператора с тем же логином больше не требует перезапуска Directory
- [ ] Massive disable/enable: без права записи объекты отклоняются, после выдачи права меняется только бит ACCOUNTDISABLE
- [ ] Массовое изменение состояния: проверяет исходное значение userAccountControl в том же LDAP-запросе, что и запись
- [ ] При отказе отдельный DN попадает в список ошибок, остальные обрабатываются дальше

---

## 📊 Приоритетный порядок выполнения

### Неделя 1: Запуск тестов и валидация инфраструктуры
1. Запустить CatalogViewTest с Different providers
2. Проверить JwtServiceTest - парсинг токенов
3. Верифицировать SecurityConfig с разными провайдерами

### Неделя 2: FreeIPA проверки
1. FreeIpaAdminServiceTest - администрирование
2. Massive membership change - bulk operations
3. Pagination and search - лимиты 1-1000

### Неделя 3: OpenLDAP проверки
1. OpenLdapProfileTest - профиль и атрибуты
2. OpenLdapMembershipServiceTest - членство
3. BulkMoveTest - массовый перенос

### Неделя 4: Entra ID проверки
1. Настройка тестового tenant
2. EntraSecurityConfiguration - OAuth2
3. EntraGraphService - Graph API операции

### Неделя 5: Отчёты и аудит
1. Матрица операций - документация
2. Отчёты и экспорт CSV
3. Аудит изменений без секретов

### Неделя 6: Финальная приёмка
1. Браузерные тесты Playwright на всех 4 провайдерах
2. Сравнение экранов с эталоном AD
3. Закрытие сценариев и обновление документации

---
Последнее обновление: 24.12.2026
Инфраструктура готова, остались задачи проверки и тестирования