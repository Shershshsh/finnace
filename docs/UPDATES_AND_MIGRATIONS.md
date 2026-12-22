# Бесшовные обновления, миграции БД и релизы через GitHub Actions

Это руководство описывает, как гарантировать **100% бесшовное обновление finnace поверх установленной версии** без удаления приложения и без потери единой копейки, операции, карты, вклада или напоминания.

---

## 1. Четыре золотых правила бесшовного обновления Android

Чтобы Android установил новый APK **поверх** старого с сохранением всей базы `balance_finance.db` и настроек `DataStore`, должны одновременно соблюдаться 4 условия:

| # | Правило | Текущее значение в finnace | Что случится при нарушении |
| --- | --- | --- | --- |
| 1 | **Неизменный `applicationId`** | `com.aistudio.balance.krmxvp` (`app/build.gradle.kts`) | Android установит второе отдельное приложение с пустой базой |
| 2 | **Один и тот же сертификат подписи** | `debug.keystore` (из `debug.keystore.base64`) **или** один постоянный `my-upload-key.jks` | Ошибка `Пакет конфликтует с существующим` (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`) |
| 3 | **Строго растущий `versionCode`** | По умолчанию `2` (`1.1.0`), в CI считается автоматически из тега (`v1.2.0 → 10200`) | Ошибка понижения версии (`INSTALL_FAILED_VERSION_DOWNGRADE`) |
| 4 | **Неразрушающая миграция Room** | `version = 2` + `MIGRATION_1_2`, `fallbackToDestructiveMigration()` **запрещён** | Краш при первом открытии новой версии или полная потеря БД |

---

## 2. Как устроено сохранение всех данных при обновлении

1. **База данных Room (`balance_finance.db`)**:
   - В `AppDatabase.kt` подключены все последовательные миграции (`.addMigrations(MIGRATION_1_2, ...)`).
   - Включён экспорт JSON-схем (`exportSchema = true` → `app/schemas/`), чтобы любая будущая правка таблиц фиксировалась в истории.
   - `fallbackToDestructiveMigration()` **отсутствует намеренно** — лучше поймать забытую миграцию тестом до релиза, чем стереть данные пользователя.
2. **Настройки DataStore (`balance_preferences`)**:
   - Новые ключи всегда читаются со значением по умолчанию (`?: default`), старые ключи не переименовываются без совместимого чтения.
3. **Уведомления и будильники (`AlarmManager`)**:
   - Android **всегда сбрасывает** запланированные будильники при замене APK и перезагрузке телефона.
   - В `AndroidManifest.xml` зарегистрирован `PackageUpdateAndBootReceiver` на системные события `ACTION_MY_PACKAGE_REPLACED` и `ACTION_BOOT_COMPLETED`. Сразу после установки новой версии поверх он в фоне читает актуальные карты/вклады из Room и заново выставляет все напоминания, отправляя событие `app_updated_in_place` в AppMetrica.
4. **Резервное копирование Android Auto Backup & Device Transfer**:
   - Файлы `backup_rules.xml` и `data_extraction_rules.xml` явно включают `balance_finance.db` (+ `-wal`/`-shm`) и `datastore/balance_preferences.preferences_pb`, исключая временный реестр `finnace_alarm_registry.xml`.
5. **Локальный JSON-бэкап (страховка и перенос на новый смартфон)**:
   - В разделе **Счета и настройки → Обновления и резервная копия** доступны кнопки **«Сохранить»** и **«Восстановить»**.
   - Работает через стандартный системный выбор файла (Storage Access Framework) без каких-либо разрешений на доступ к памяти.
   - Файл `finnace-backup-YYYY-MM-DD.json` имеет поле `schemaVersion = 2` и хранит все 5 таблиц (включая rollback-поля кредитных карт) и настройки напоминаний. Восстановление идёт атомарно внутри одной `database.withTransaction`.

---

## 3. Автоматическая сборка APK и релизы в GitHub Actions

В проекте уже настроен готовый пайплайн: **`.github/workflows/android-release-apk.yml`**.

### Как он работает

- **На каждый push в `main`/`master`**:
  1. Прогоняет полный набор тестов (`./gradlew :app:testDebugUnitTest`).
  2. Собирает подписанный APK и сохраняет его в артефакты сборки на 30 дней.
- **На push тега `v*` (например `v1.2.0`) или ручной запуск `workflow_dispatch`**:
  1. Автоматически вычисляет монотонный `versionCode` из семантической версии (`major * 10000 + minor * 100 + patch`, например `v1.2.0 → 10200`, `v1.2.1 → 10201`, `v2.0.0 → 20000`).
  2. Автоматически подставляет в `.env`:
     - `APPMETRICA_API_KEY` из GitHub Secrets;
     - `GITHUB_REPO` = текущий репозиторий (`${{ github.repository }}`), чтобы приложение сразу знало, откуда проверять следующие обновления.
  3. Прогоняет **все** тесты — если хоть один тест упал, релиз не публикуется.
  4. Собирает подписанный APK и публикует **GitHub Release** с автоматическим changelog и прикреплённым файлом `.apk`.

### Выбор ключа подписи в GitHub Actions (важно!)

Workflow поддерживает два режима без изменения `app/build.gradle.kts`:

1. **Режим по умолчанию (совместим с AI Studio «из коробки»):**
   - Если в GitHub Secrets **не заданы** секреты release-ключа, workflow декодирует `debug.keystore.base64` из репозитория в `debug.keystore` и собирает `assembleDebug`.
   - Подпись APK совпадает **байт-в-байт** с APK, собранным в AI Studio! Вы можете устанавливать сборки из AI Studio и из GitHub Releases друг поверх друга без переустановки.
2. **Постоянный Production Release Keystore (для долгосрочных личных релизов):**
   - Сгенерируйте один раз свой `.jks` ключ:
     ```bash
     keytool -genkey -v -keystore my-upload-key.jks -alias upload \
       -keyalg RSA -keysize 2048 -validity 10000
     ```
   - Закодируйте его в Base64 (без переносов строк):
     ```bash
     base64 -w 0 my-upload-key.jks
     ```
   - Добавьте в **GitHub → Settings → Secrets and variables → Actions** секреты:
     - `RELEASE_KEYSTORE_BASE64` — содержимое Base64;
     - `STORE_PASSWORD` — пароль хранилища;
     - `KEY_PASSWORD` — пароль ключа (алиас должен быть `upload`, как в `signingConfigs.release`);
     - `APPMETRICA_API_KEY` — ваш ключ Yandex AppMetrica.
   - > **Внимание при переходе с debug-подписи на release-подпись:** переход между *разными* сертификатами подписи делается ровно 1 раз через JSON-бэкап: сохраните JSON в старом приложении → удалите debug-версию → установите release-APK → восстановите JSON. Все последующие release-версии будут обновляться поверх полностью бесшовно.

### Пошаговый выпуск нового релиза

1. Убедитесь, что при изменении таблиц Room добавлена миграция и пройдены тесты (`./gradlew :app:testDebugUnitTest`).
2. Запушьте изменения в GitHub и создайте тег:
   ```bash
   git tag v1.2.0
   git push origin v1.2.0
   ```
   *(Либо в веб-интерфейсе GitHub откройте **Actions → Android Build & Seamless Release APK → Run workflow**, укажите `version_name`, например `1.2.0`, и нажмите **Run workflow**).*
3. Через 2–4 минуты в разделе **Releases** появится новый релиз с прикреплённым APK.
4. Откройте **finnace** на телефоне:
   - При запуске (если репозиторий указан) появится уведомление о новой версии, либо перейдите в **Счета и настройки → Проверить обновления**.
   - Если в сборке не был задан `GITHUB_REPO`, один раз нажмите иконку карандаша в карточке обновлений и введите `ваш_логин/имя_репозитория`.
   - Нажмите **«Скачать APK»** → откройте скачанный файл → **«Обновить»**. Все данные и напоминания сохранятся автоматически.

---

## 4. Чек-лист добавления новой миграции Room (на будущее)

Если в будущей версии вы добавляете колонку или таблицу в `Entities.kt`:

1. **Увеличьте `version` в `AppDatabase.kt`** (например, с `2` до `3`).
2. **Напишите `MIGRATION_2_3` в `AppDatabase.kt`**:
   ```kotlin
   val MIGRATION_2_3 = object : Migration(2, 3) {
       override fun migrate(db: SupportSQLiteDatabase) {
           db.execSQL("ALTER TABLE accounts ADD COLUMN myNewCol TEXT NOT NULL DEFAULT ''")
       }
   }
   ```
   и добавьте её в `.addMigrations(MIGRATION_1_2, MIGRATION_2_3)`.
   - Для `NOT NULL` колонок **всегда** указывайте `DEFAULT`!
   - Никогда не удаляйте старые объекты `MIGRATION_1_2` — пользователи могут прыгать через несколько версий сразу (например, `1 → 3`), и Room применит цепочку `1 → 2 → 3` автоматически.
3. **Обновите `BackupCodec.kt`**:
   - Поднимите `CURRENT_SCHEMA_VERSION` при добавлении новых полей, но обязательно читайте старые копии через `opt...` с безопасными значениями по умолчанию!
4. **Напишите Robolectric-тест миграции** в `FinanceRepositoryRobolectricTest.kt` (по образцу `migration1To2_preservesExistingTransactionsAndAddsRollbackColumns`): создайте таблицу старой версии, вставьте реальную строку, прогоните `MIGRATION_X_Y.migrate(db)` и проверьте сохранность данных и новых колонок.
5. **Прогоните тесты**: `./gradlew :app:testDebugUnitTest --stacktrace`.
