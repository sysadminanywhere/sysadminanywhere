# Поддержка каталогов — статус проверки

Дата проверки: 25.12.2026. Версия: 5.5.0.

## Что реально проверено

| Проверка | Результат |
|----------|-----------|
| `mvn clean compile` | ✅ BUILD SUCCESS |
| `mvn test -pl directory,main` | ✅ 243 теста: 135 (directory) + 108 (main), 0 failures, 0 errors, 0 skipped |
| Архитектура адаптации провайдеров | ✅ Подтверждена по коду |
| `DIRECTORY_PROVIDER` → Spring property | ✅ `main`: `app.directory.provider = ${DIRECTORY_PROVIDER:AD}`, `directory`: `directory.provider = ${DIRECTORY_PROVIDER:AD}` |

### Тесты по модулям

| Модуль | Тестов | Статус |
|--------|--------|--------|
| directory | 135 | ✅ 0 failures, 0 errors |
| main | 108 | ✅ 0 failures, 0 errors |
| **ИТОГО** | **243** | ✅ **BUILD SUCCESS** |

Ранее в документах упоминалось «137 тестов» — это результат частичного набора
запусков. Полный прогон двух модулей даёт 243 теста, все проходят.

### Архитектура (подтверждена кодом)

```
UsersView/GroupsView (AD baseline UI)
        ↓
DirectoryBrowseService (выбор адаптера по app.directory.provider)
        ↓
AD → ActiveDirectory (UsersService/GroupsService)
FREEIPA, OPENLDAP → LdapCatalog → LdapCatalogClient
ENTRA_ID → EntraCatalog → EntraGraphService
```

- `DirectoryBrowseService` (`main/.../service/DirectoryBrowseService.java`) в
  конструкторе принимает `DirectoryProvider` и создаёт `LdapCatalog` для
  FREEIPA/OPENLDAP, `EntraCatalog` для ENTRA_ID; для AD каталог-адаптер `null`.
- `ActiveDirectory` record содержит методы `users()`/`groups()` с AD-полями;
  UI (`UsersView`, `GroupsView`) остаётся AD-baseline.
- `DirectoryProvider` enum: AD, FREEIPA, OPENLDAP, ENTRA_ID.
- JWT (`JwtService`) содержит claim `directoryProvider`.
- `SecurityConfig` (directory) и `EntraSecurityConfiguration` (main,
  `@ConditionalOnProperty app.directory.provider=ENTRA_ID`) настроены по провайдерам.
- `docker/dev/docker-compose.yml` и `docker/prod/docker-compose.yml` передают
  `DIRECTORY_PROVIDER` в `directory` и `sysadminanywhere`.

## Исправление сборки

- **Файл**: `main/src/main/java/com/sysadminanywhere/views/management/users/UserDetailsView.java`
- **Проблема**: отсутствовал импорт `DirectoryReturn` для строки с `listParameters(...)`
- **Решение**: добавлен `import com.sysadminanywhere.views.management.DirectoryReturn;`
- **Где в git**: коммит `9a40b302` («5.5.0», 24.12.2026 19:11). В коммит `165dd74`
  попали только 5 markdown-документов — сообщение того коммита было неточным.

## Что НЕ сделано / не подтверждено

1. **Docker-интеграция не проверялась.** Docker daemon доступен (v29.10.2), но
   контейнеры не запущены; локальных образов `sysadminanywhere/*:5.5.0` нет
   (ранее `docker-compose up` падал на `image not found` для `incident`, `directory` и др.).
   Существует только `sysadminanywhere/sddp:<none>`.
2. **`P1_EXPANDED_SCENARIOS.md` не создан.** Файла в репозитории нет (была только
   попытка записи). P1 в документе ниже не считается завершённым.
3. **`docs/directory-support-plan.md` на 24.12.2026**: 181 пункт `[x]`, 29 пунктов `[ ]`.
   Открыты, в частности: матрица операций, просмотр структуры, отчёты/расписания,
   аудит, параллельные изменения; приёмка FreeIPA под делегированными правами;
   часть пунктов OpenLDAP (перемещение пользователей/групп между OU, управление
   схемой через cn=config, живой прогон с несколькими схемами/ACL/ppolicy);
   Entra ID (делегированные разрешения Graph, создание/изменение/восстановление,
   админеединицы, лицензии, живые 403/429, приёмка на тестовом tenant);
   финальные пункты: проверка UI/API по 3 ролям, актуализация документации,
   сборка дистрибутива и живая приёмка обновления.
4. Сборка дистрибутива (`mvn package`/образы) и живая приёмка не выполнялись —
   выполнены `mvn clean compile` и `mvn test`.
5. `P0_REFERENCE_SCENARIOS.md` — рабочий документ-сводка, не заменяет запись
   живых проверок из `docs/directory-support-plan.md`.

## Итог

Инфраструктура поддержки 4 провайдеров в коде присутствует и подтверждена
полным прогоном тестов (243 теста, 0 ошибок). Документы P0/P1 и статус
«реализация завершена» в предыдущей версии этого файла были завышены:
P1-документ отсутствует, Docker-проверка не проведена, 29 пунктов основного
плана ещё открыты. Для закрытия оставшихся пунктов требуется живая приёмка
на стендах провайдеров и Docker-сборка.
