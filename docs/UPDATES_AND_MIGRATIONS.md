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

### Постоянный ключ подписи в GitHub Actions (обязательно для публичного репозитория)

Workflow **никогда не генерирует случайные одноразовые ключи** для релизов и не зависит от `debug.keystore.base64` (который AI Studio не пушит на GitHub). Каждый релиз собирается командой `:app:assembleRelease` и подписывается одним постоянным ключом `my-upload-key.jks` (алиас `upload`) из зашифрованных **GitHub Secrets**:

1. **Один раз сгенерируйте постоянный ключ локально на компьютере** *(никогда не загружайте сам файл `.jks` в публичный репозиторий — сохраните резервную копию локально в надёжном месте!)*:
   ```bash
   keytool -genkeypair -v -keystore my-upload-key.jks -alias upload \
     -keyalg RSA -keysize 2048 -validity 10000
   ```
   *(Укажите пароль хранилища и запомните его; если спросит отдельный пароль для ключа `upload` — можно нажать Enter, чтобы он совпадал с паролем хранилища.)*
2. **Закодируйте `my-upload-key.jks` в одну строку Base64**:
   - **Linux:**
     ```bash
     base64 -w 0 my-upload-key.jks
     ```
   - **macOS:**
     ```bash
     base64 -i my-upload-key.jks | tr -d '\n'
     ```
   - **Windows (PowerShell):**
     ```powershell
     [Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks"))
     ```
3. **Добавьте секреты в GitHub → `Settings → Secrets and variables → Actions → New repository secret`**:
   - `RELEASE_KEYSTORE_BASE64` — вся строка Base64 из шага 2 (без пробелов и переносов);
   - `STORE_PASSWORD` — пароль хранилища `my-upload-key.jks`;
   - `KEY_PASSWORD` — пароль ключа `upload` (если совпадает с паролем хранилища — укажите тот же);
   - `APPMETRICA_API_KEY` — *(опционально)* ваш ключ Yandex AppMetrica;
   - `EXPECTED_CERT_SHA256` — *(опционально, в Secrets или Variables)* эталонный SHA-256 вашего ключа, чтобы жёстко зафиксировать подпись.
4. **Автоматическая защита от смены ключа (SHA-256 Continuity Guard)**:
   - После сборки workflow извлекает реальный SHA-256 прямо из итогового APK (`apksigner verify --print-certs`) и сравнивает его с `EXPECTED_CERT_SHA256` и с отпечатком прошлого `release`-релиза на GitHub.
   - Если секреты не заданы или ключ неожиданно изменился, сборка **останавливается с ошибкой до публикации релиза** (намеренная ротация разрешается только вручную через `allow_signature_rotation = true` в `workflow_dispatch`).
   - Временные файлы `my-upload-key.jks`, `debug.keystore` и `.env` гарантированно удаляются шагом `if: always()`.

> **Один финальный перенос со старой сборки (из AI Studio или прежнего debug-релиза):**
> Сохраните резервную копию в приложении (**Настройки → Сохранить (JSON)**) → удалите старое приложение → установите новый `finnace-vX.Y.Z-release.apk` → нажмите **Восстановить**. Все последующие релизы будут подписаны тем же ключом и будут обновляться поверх прямо внутри приложения в 1 нажатие!

### Пошаговый выпуск нового релиза

1. Убедитесь, что в GitHub Secrets добавлены `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD` и `KEY_PASSWORD`, а тесты проходят (`./gradlew :app:testDebugUnitTest`).
2. Запушьте изменения в GitHub (релиз соберётся автоматически на `main`/`master` или на тег `v*`), либо запустите workflow вручную в **Actions → Android Build & Seamless Release APK → Run workflow**.
3. Через 2–4 минуты в разделе **Releases** появится новый `finnace-vX.Y.Z-release.apk` с опубликованным SHA-256 сертификата.
4. Откройте **finnace** на телефоне:
   - Приложение заранее сверит SHA-256 релиза с установленным ключом (ещё до скачивания APK) и предложит нажать **«Обновить сейчас»** — установка пройдёт поверх текущей версии с сохранением всех данных и напоминаний.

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
