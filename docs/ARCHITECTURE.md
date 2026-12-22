# Архитектура и доменная логика finnace

Документ описывает внутреннее устройство приложения **finnace**, схему локальной базы данных, денежную математику, конечный автомат расчёта беспроцентных периодов и механизмы обеспечения целостности данных.

---

## 1. Общая архитектура (MVVM + Clean Data Layer)

```
┌─────────────────────────────────────────────────────────────────────────┐
│                             UI Layer (Compose)                          │
│  MainActivity (NavigationBar / NavigationRail + Snackbar Undo)          │
│   ├── OverviewScreen          (Баланс, банки, поиск, лента операций)    │
│   ├── CarouselScreen          (Кредитки, 90-дн. график, вклады)         │
│   ├── AnalyticsScreen         (Периоды, донат, drill-down, банки)       │
│   ├── AccountsSettingsScreen  (Счета, категории, уведомления, апдейты)  │
│   └── Bottom Sheets / Dialogs (QuickTransaction, CreditCardQuiz,        │
│                                DepositEditor, AccountEditor,            │
│                                UpdateAndBackupCard, DatePickerDialog)   │
└───────────────────────────────────┬─────────────────────────────────────┘
                                    │ StateFlow<BalanceUiState> /
                                    │ StateFlow<AppUpdateState> /
                                    │ SharedFlow<UiMessage>
                                    ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                          BalanceViewModel                               │
│  • Реактивно объединяет потоки Room + DataStore + todayFlow + period    │
│  • Пересчитывает капитал, статусы грейса, вклады, аналитику             │
│  • Управляет проверкой обновлений GitHub и SAF JSON бэкапом             │
│  • Перехватывает ошибки корутин через safeLaunch -> AppTelemetry        │
└───────────────┬─────────────────────────────────────┬───────────────────┘
                │                                     │
                ▼                                     ▼
┌─────────────────────────────────────┐ ┌─────────────────────────────────┐
│        FinanceRepository            │ │     Domain & Infrastructure     │
│  • Атомарные database.withTransaction│ │  • MoneyFormatter (копейки)     │
│  • Синхронизация долга и лимита     │ │  • GracePeriodCalculator        │
│  • Точный откат мин. платежа/грейса │ │  • CreditCardPresets (12 банков)│
│  • Экспорт/импорт BackupCodec (JSON)│ │  • DepositCalculator (365/366)  │
│  • Перепланировка будильников       │ │  • GitHubReleaseChecker         │
└───────────────┬─────────────────────┘ │  • KeyDateAlarmScheduler        │
                │                       │  • PackageUpdateAndBootReceiver │
                ▼                       │  • AppTelemetry (AppMetrica)    │
┌─────────────────────────────────────┐ └─────────────────────────────────┘
│  Room SQLite (balance_finance.db)   │
│  + Jetpack DataStore Preferences    │
└─────────────────────────────────────┘
```

---

## 2. База данных Room (схема v2)

Файл БД: `balance_finance.db`. Экспорт схем включён (`exportSchema = true`, каталог `app/schemas/`).
**Инвариант:** `fallbackToDestructiveMigration()` **запрещён**. Любое изменение сущностей обязано сопровождаться инкрементом `version` и явной `Migration(old, new)`.

### Таблицы

1. **`accounts` (`AccountEntity`)**
   - `id`, `name`, `bankName`, `type` (`DEBIT`, `CASH`, `SAVINGS`, `CREDIT`), `balanceKopecks`, `colorHex`, `isArchived`, `createdAt`.
   - Для кредитных карт `balanceKopecks` хранит **доступный остаток** (`(creditLimitKopecks - currentDebtKopecks).coerceAtLeast(0L)`).
   - Архивация счёта удалённой кредитки («сироты») защищена от повторного восстановления.

2. **`categories` (`CategoryEntity`)**
   - `id`, `name`, `type` (`EXPENSE` / `INCOME`), `iconKey`, `colorHex`, `isCustom`.
   - При первом запуске (`ensureInitialized`) сидируются базовые категории.
   - При удалении пользовательской категории (`deleteCustomCategory`) в одной транзакции выполняется `UPDATE transactions SET categoryId = NULL WHERE categoryId = :id`, поэтому старые операции не теряются и в аналитике аккуратно объединяются в одну группу «Без категории».

3. **`transactions` (`TransactionEntity`)**
   - Базовые поля: `id`, `type` (`EXPENSE`, `INCOME`, `TRANSFER`), `amountKopecks`, `accountId`, `targetAccountId`, `categoryId`, `timestampMillis`, `note`.
   - Поля точного отката кредитной карты (добавлены в `MIGRATION_1_2`):
     - `prevCardAccountId: Long?`
     - `prevCardGraceChanged: Boolean`
     - `prevCardGraceStartEpochDay: Long?`
     - `prevCardMinPayChanged: Boolean`
     - `prevCardMinPayEpochDay: Long?`
   - Благодаря этим 5 колонкам отмена (Undo) или редактирование операции по кредитке **переживает перезапуск приложения** и восстанавливает точное предыдущее состояние `graceStartEpochDay` и `lastMinPaymentEpochDay` (вплоть до `null`).

4. **`credit_cards` (`CreditCardEntity`)**
   - Связана 1-к-1 со счётом типа `CREDIT` через `accountId`.
   - Хранит `bankName`, `cardName`, `creditLimitKopecks`, `currentDebtKopecks`, `graceMode`, `graceDays`, `statementDay`, `paymentPeriodDays`, `graceStartEpochDay`, `minPaymentDay`, `minPaymentPercentBps`, `remindersEnabled`, `lastMinPaymentEpochDay`, `colorHex`.

5. **`deposits` (`DepositEntity`)**
   - `bankName`, `title`, `ownerLabel`, `principalKopecks`, `annualRateBps` (базисные пункты: `2150 = 21,50%`), `startEpochDay`, `endEpochDay`, `payoutMode` (`END_OF_TERM`, `MONTHLY_CAPITALIZATION`, `MONTHLY_PAYOUT`), `note`, флаги напоминаний (`notify7Days`, `notify3Days`, `notify1Day`, `notifyOnDay`), `isClosed`.

---

## 3. Денежная математика (`MoneyFormatter`)

- **Никаких `Float`/`Double` для хранения сумм**: все балансы, операции, лимиты, долги и тела вкладов хранятся в `Long` в **копейках** (`1 ₽ = 100L`).
- **Парсер калькулятора (`evaluateExpressionToKopecks`)**:
  - Поддерживает цепочки `+` и `-` (например, `1250,50+340-100`).
  - В строгом режиме (`allowTrailingOperator = false`) запрещает висящие операторы (`500+`), переполнения и нулевые/отрицательные суммы при записи операции.
  - В режиме предпросмотра (`allowTrailingOperator = true`) плавно показывает промежуточный итог во время ввода.
- **Отрицательные балансы**: `kopecksToEditableString` сохраняет знак `"-"` для овердрафтов (`-50050L -> "-500,50"`), обеспечивая точный round-trip при редактировании счёта.

---

## 4. Логика кредитной карусели (`GracePeriodCalculator`)

### Два режима беспроцентного периода

| Режим | Как работает в банках | Примеры банков |
| --- | --- | --- |
| **`STATEMENT_BASED`** (от даты выписки) | В `statementDay` каждого месяца формируется выписка, затем даётся `paymentPeriodDays` на внесение минимального платежа. Общий грейс считается от начала расчётного цикла (`graceStartEpochDay + graceDays`). | Сбер (120 дн.), Т-Банк Платинум (55 дн.), ОТП (120 дн.), ВТБ (110/200 дн.), Газпромбанк, РСХБ, ПСБ |
| **`PURCHASE_BASED`** (от даты покупки) | Отсчёт начинается непосредственно со дня первой покупки (`graceStartEpochDay`). Ежемесячный минимальный платёж — в фиксированный день месяца `minPaymentDay`, начиная со следующего месяца после старта грейса. | Альфа-Банк (60/365 дн.), Яндекс Банк Сплит/Карта, Озон Банк, ВБ Банк, Финуслуги |

### Ключевые инварианты, проверенные тестами

1. **Никакой фантомной просрочки при добавлении карты с долгом**: при сохранении новой карты (или изменении графика грейса) `computeInitialSettledMinPaymentEpochDay` автоматически засчитывает уже прошедшие до `today` месяцы, оставляя активным ближайший будущий платёж.
2. **Автозачёт минимального платежа**: при переводе (`TRANSFER`) или прямом пополнении (`INCOME`) кредитной карты на сумму `>= minPaymentAmountKopecks` `lastMinPaymentEpochDay` автоматически сдвигается, переводя график на следующий месяц.
3. **Задние даты трат**: если пользователь добавляет забытый расход на кредитку с датой раньше текущего `graceStartEpochDay`, начало грейса автоматически сдвигается назад (с записью исходного значения в rollback-колонки).
4. **Полное погашение**: при снижении `currentDebtKopecks` до `0` автоматически сбрасываются `graceStartEpochDay = null` и `lastMinPaymentEpochDay = null`.
5. **Точный откат при Undo и редактировании**: удаление платежа или уменьшение суммы ниже минимального платежа восстанавливает точные предыдущие значения `graceStartEpochDay` и `lastMinPaymentEpochDay`.

---

## 5. Расчёт вкладов (`DepositCalculator`)

- Расчёт идёт по реальному календарю (`CalendarDate`), с учётом високосных лет: каждый день года делится на фактическое число дней этого года (`365` или `366`).
- Для режима `MONTHLY_CAPITALIZATION` начисление выполняется по реальным календарным месяцам (с корректным клэмпингом 31-го числа на 28/29 февраля и 30-дневные месяцы), а не приближённым делением на 30 дней.
- Просроченные более чем на 30 дней закрытые/истёкшие вклады автоматически исключаются из 90-дневного календаря предстоящих событий.

---

## 6. Аналитика и смена дат (`BalanceViewModel`)

- `todayFlow` обновляется при каждом `ON_RESUME` (`refreshToday()`): если приложение было открыто через полночь, все сроки грейса, просрочки и заголовки пересчитываются автоматически.
- `computeMaxAnalyticsOffset` динамически вычисляет максимальное смещение вперёд: если есть операции с будущей датой, стрелка «Вперёд» в аналитике автоматически разблокируется.
- В `buildCategoryBreakdown` группировка идёт по фактически существующей категории `catMap[tx.categoryId]?.id`, поэтому удалённые и пустые категории не дублируются в списке и корректно раскрываются в drill-down.

---

## 7. Напоминания (`KeyDateAlarmScheduler` & `PackageUpdateAndBootReceiver`)

- Все активные `requestCode` будильников хранятся в `finnace_alarm_registry` (`SharedPreferences`). Перед каждой перепланировкой старые будильники активно отменяются, поэтому удалённая карта или закрытый вклад никогда не пришлют ложное уведомление.
- `PackageUpdateAndBootReceiver` подписан на `ACTION_MY_PACKAGE_REPLACED` и `ACTION_BOOT_COMPLETED`, чтобы после обновления приложения поверх или перезагрузки смартфона все будильники немедленно восстанавливались в фоне.
