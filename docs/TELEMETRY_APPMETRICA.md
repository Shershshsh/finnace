# Справочник телеметрии и удалённого дебаггинга (Yandex AppMetrica)

В **finnace** внедрена полная фоновая телеметрия на базе **Yandex AppMetrica SDK 8.6.0** (`io.appmetrica.analytics:analytics:8.6.0`). Приложение логирует каждое пользовательское действие, состояние расчётов, диффы редактирования операций, срабатывание будильников, процесс обновлений и любые пойманные/непойманные исключения.

Встроенный экран логов в Настройках намеренно отсутствует — вся диагностика уходит в фоне в консоль AppMetrica (а в debug-сборках дополнительно дублируется в Logcat под тегом `FinnaceTelemetry`).

---

## 1. Подключение и конфигурация SDK

- **Инициализация**: `FinnaceApplication.onCreate()`.
- **Ключ API**: читается из `BuildConfig.APPMETRICA_API_KEY` (задаётся через панель **Secrets** в AI Studio или **GitHub Secrets** при сборке CI). Если ключ пустой или заглушка `YOUR_APPMETRICA_API_KEY` (а также в Robolectric-тестах), SDK безопасно не активируется и приложение работает без ошибок.
- **Параметры SDK**:
  - `withCrashReporting(true)` — автоматический сбор Java/Kotlin-крашей;
  - `withNativeCrashReporting(true)` — сбор нативных крашей;
  - `withAnrMonitoring(true)` — детектор зависаний UI-потока (ANR);
  - `withSessionTimeout(30)` — тайм-аут сессии 30 сек;
  - `withDispatchPeriodSeconds(15)` и `withMaxReportsCount(10)` — быстрая отправка пачек событий для оперативного дебаггинга;
  - `withLocationTracking(false)` — геолокация отключена;
  - `enableActivityAutoTracking(this)` — автоматический учёт сессий;
  - При критичных действиях (запись/правка/удаление операций, сохранение карт/вкладов, бэкап, ошибки, `ON_STOP`) вызывается `AppMetrica.sendEventsBuffer()` для немедленной выгрузки.

---

## 2. Error Environment (контекст каждого краша и ошибки)

Через `AppTelemetry.updateEnvironment(...)` к любому крашу или пойманной ошибке автоматически прикрепляется актуальный снимок состояния приложения:

| Ключ | Описание |
| --- | --- |
| `version_name`, `version_code`, `debug_build` | Версия сборки и режим debug/release |
| `device_model`, `android_sdk` | Модель устройства и версия Android API |
| `active_tab` | Текущая открытая вкладка (`overview`, `carousel`, `analytics`, `accounts`) |
| `last_event` | Имя последнего отправленного события перед сбоем |
| `today_date` | Актуальная расчётная дата (`DD.MM.YYYY`) |
| `accounts_count`, `cards_count`, `overdue_cards_count`, `deposits_count`, `tx_count` | Количество сущностей в БД |
| `own_funds_rub`, `total_debt_rub` | Суммы собственных средств и кредитного долга в рублях |
| `crash_thread` | Имя потока при неперехваченном исключении |

---

## 3. Каталог событий AppMetrica

### Жизненный цикл и навигация
| Событие | Основные параметры | Когда отправляется |
| --- | --- | --- |
| `app_launch` | `appmetrica_active`, `version_name`, `version_code`, `debug_build`, `sdk_int`, `device` | Старт `FinnaceApplication` |
| `app_state_snapshot` | `today`, `active_accounts`, `archived_accounts`, `credit_cards`, `overdue_cards`, `active_deposits`, `transactions`, `own_funds_rub`, `total_deposits_rub`, `total_debt_rub`, `net_worth_rub`, `schedule_events` | Первый снимок состояния БД после запуска |
| `app_lifecycle_resume` / `app_lifecycle_stop` | `active_tab` | Возврат в приложение / сворачивание (с немедленным flush) |
| `app_midnight_date_rollover` | `previous_date`, `new_date` | Смена календарной даты при возврате после полуночи |
| `tab_selected` | `from_tab`, `to_tab`, `source` | Переключение нижней панели / NavigationRail |
| `back_pressed_to_overview` | `from_tab` | Возврат системной кнопкой «Назад» на Обзор |
| `app_updated_in_place` | `version_name`, `version_code`, `cards_count`, `active_deposits_count`, `credit_reminders_enabled`, `deposit_reminders_enabled` | Фоновое восстановление будильников сразу после бесшовного обновления APK |
| `device_boot_rescheduled` | Те же параметры | Автовосстановление будильников после перезагрузки телефона |

### Операции и калькулятор
| Событие | Основные параметры | Когда отправляется |
| --- | --- | --- |
| `tx_sheet_opened` / `tx_sheet_dismissed` | `source`, `mode` (`new`/`edit`), `prefill_type`, `editing_tx_id`, `prefill_amount_rub` | Открытие и закрытие шторки операции |
| `tx_type_switched` | `type` (`EXPENSE`/`INCOME`/`TRANSFER`) | Переключение типа операции |
| `tx_date_selected` | `source` (`today`/`yesterday`/`calendar`), `date` | Выбор даты операции |
| `tx_validation_blocked` | `expression`, `evaluated_kopecks`, `has_account`, `tx_type` | Попытка сохранить невалидную операцию |
| `tx_created` | `tx_id`, `type`, `amount_rub`, `amount_kopecks`, `tx_date`, `account_id`, `account_name`, `bank`, `target_account_id`, `target_bank`, `category_id`, `category_name`, `note` | Новая операция записана в Room |
| `tx_updated` | `tx_id`, `old_*` и `new_*` (`type`, `amount_rub`, `date`, `account_id`, `target_account_id`, `category_id`, `note`) | Полный дифф до/после при редактировании операции |
| `tx_deleted` | `tx_id`, `source` (`dialog`/`snackbar_undo`), `type`, `amount_rub`, `tx_date`, `reverted_grace_start`, `reverted_min_pay` | Удаление или Undo операции |

### Кредитная карусель, вклады, счета и категории
| Событие | Основные параметры | Когда отправляется |
| --- | --- | --- |
| `account_editor_opened`, `account_created`, `account_updated`, `account_archived_toggled` | `account_id`, `name`, `bank`, `type`, `balance_rub`, `archived` | Работа со счетами и банками |
| `category_created`, `category_deleted` | `category_id`, `name`, `type`, `cleared_tx_count` | Пользовательские категории |
| `carousel_subtab_selected` | `index`, `label` (`Кредитки`/`График`/`Вклады`) | Переключение подвкладок карусели |
| `card_editor_opened`, `card_quiz_preset_applied`, `card_grace_anchor_switched` | `mode`, `bank`, `preset_name`, `grace_days`, `anchor_mode` | Работа с квизом и настройкой кредитки |
| `card_saved`, `card_deleted`, `card_min_payment_marked_manual` | `card_id`, `bank`, `card_name`, `limit_rub`, `debt_rub`, `grace_mode`, `grace_days`, `grace_start`, `grace_end`, `next_min_pay_date`, `min_pay_rub`, `urgency` | Сохранение карты и расчёт статуса грейса |
| `card_grace_started_or_shifted`, `card_min_payment_auto_credited`, `card_min_payment_reverted_on_undo`, `card_debt_paid_off_reset` | `card_id`, `card_name`, `bank`, старые/новые даты грейса и мин. платежа, суммы | Внутренние переходы автомата кредитной карты |
| `deposit_editor_opened`, `deposit_saved`, `deposit_closed_toggled`, `deposit_deleted` | `deposit_id`, `bank`, `title`, `principal_rub`, `rate_bps`, `payout_mode`, `start_date`, `end_date`, `projected_profit_rub` | Все операции по вкладам |

### Поиск, аналитика, уведомления, обновления и бэкап
| Событие | Основные параметры | Когда отправляется |
| --- | --- | --- |
| `overview_search_toggled`, `overview_filter_changed` | `visible`, `type_filter` | Поиск и фильтры на главном экране |
| `analytics_period_changed`, `analytics_period_shifted`, `analytics_category_drilldown` | `period`, `delta`, `new_offset`, `max_offset`, `category`, `amount_rub`, `tx_count` | Взаимодействие с аналитикой |
| `reminders_toggle_changed`, `notification_permission_result`, `alarms_rescheduled`, `alarm_fired`, `notification_shown`, `notification_blocked_permission` | `cancelled_count`, `scheduled_credit`, `scheduled_deposit`, `channel`, `notif_id`, `title` | Полный цикл напоминаний и будильников |
| `github_repo_updated`, `update_check_started`, `update_check_result`, `update_download_opened` | `repo`, `current_version`, `latest_version`, `status`, `has_direct_apk`, `apk_size_bytes` | Проверка и скачивание обновлений из GitHub Releases |
| `backup_exported`, `backup_restored` | `schema_version`, `accounts_count`, `categories_count`, `transactions_count`, `cards_count`, `deposits_count`, `json_bytes` | Экспорт и восстановление локального JSON-бэкапа |

---

## 4. Как расследовать баги в консоли AppMetrica

1. Откройте **Отчёты → Профили** (или **События**) и выберите нужную сессию по времени.
2. По хронологии событий видна вся цепочка действий: `app_state_snapshot` → `card_saved` (с точными рассчитанными датами `grace_end`, `next_min_pay_date`, `urgency`) → `tx_created` → `card_min_payment_auto_credited` → `tx_deleted` → `card_min_payment_reverted_on_undo`.
3. В разделе **Крэши и ошибки** каждая ошибка (`vm_*`, `alarm_sync`, `github_update_check`, `package_update_boot_receiver`) содержит прикреплённый `Error Environment` с версией приложения, последним событием и количеством записей в БД.
4. Для тестирования новых сценариев на JVM в автотестах используется `RecordingTelemetrySink` (`AppTelemetry.setSinkForTesting(...)`), позволяющий напрямую проверять наличие и полноту всех параметров событий.
