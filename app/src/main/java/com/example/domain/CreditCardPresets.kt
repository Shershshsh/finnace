package com.example.domain

data class CreditCardPreset(
    val id: String,
    val bankName: String,
    val cardName: String,
    val badge: String,
    val graceMode: GraceMode,
    val graceDays: Int,
    val statementDay: Int = 1,
    val paymentPeriodDays: Int = 20,
    val minPaymentDay: Int = 20,
    val minPaymentPercentBps: Int = 300, // 3.00%
    val tipRu: String
)

object CreditCardPresets {

    val allPresets: List<CreditCardPreset> = listOf(
        // ОТП Банк
        CreditCardPreset(
            id = "otp_120",
            bankName = "ОТП Банк",
            cardName = "120 дней без %",
            badge = "Честный · 120 дн.",
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 20,
            minPaymentPercentBps = 300,
            tipRu = "Расчётный месяц с 1-го числа + 3 мес. на погашение. Мин. платёж 2–5% каждый месяц. Наличные и переводы вне грейса."
        ),
        // Сбер
        CreditCardPreset(
            id = "sber_120",
            bankName = "Сбер",
            cardName = "СберКарта 120 дней",
            badge = "Честный · 120 дн.",
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 25,
            minPaymentPercentBps = 300,
            tipRu = "Выписка 1-го числа каждого месяца + 3 мес. на возврат долга. Мин. платёж ~3%. Снятие и переводы не входят в грейс."
        ),
        // Т-Банк
        CreditCardPreset(
            id = "tbank_platinum_55",
            bankName = "Т-Банк",
            cardName = "Платинум (55 дней)",
            badge = "Честный · 55 дн.",
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 55,
            statementDay = 1,
            paymentPeriodDays = 25,
            minPaymentPercentBps = 600,
            tipRu = "Классический честный грейс: ~30 дней трат + 25 дней после выписки. Укажите свой день выписки из приложения Т-Банка."
        ),
        CreditCardPreset(
            id = "tbank_balance_120",
            bankName = "Т-Банк",
            cardName = "Платинум (Перевод баланса)",
            badge = "От операции · 120 дн.",
            graceMode = GraceMode.PURCHASE_BASED,
            graceDays = 120,
            minPaymentDay = 20,
            minPaymentPercentBps = 600,
            tipRu = "Режим на 120 дней для рефинансирования других кредиток (с подпиской Pro до 180 дн.). Обязателен ежемесячный мин. платёж."
        ),
        // ВТБ
        CreditCardPreset(
            id = "vtb_110",
            bankName = "ВТБ",
            cardName = "Карта возможностей 110",
            badge = "С 1-го числа · 110 дн.",
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 110,
            statementDay = 1,
            paymentPeriodDays = 20,
            minPaymentPercentBps = 300,
            tipRu = "Отсчёт стартует с 1-го числа месяца первой покупки (нечестный старт). Мин. платёж ~3% ежемесячно до 20-го числа."
        ),
        CreditCardPreset(
            id = "vtb_200_promo",
            bankName = "ВТБ",
            cardName = "Карта возможностей 200 (промо)",
            badge = "Промо · 200 дн.",
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 200,
            statementDay = 1,
            paymentPeriodDays = 20,
            minPaymentPercentBps = 300,
            tipRu = "Приветственный период 200 дней действует на покупки в первые 30 дней после открытия. Далее переходит на 110 дней."
        ),
        // Альфа-Банк
        CreditCardPreset(
            id = "alfa_60",
            bankName = "Альфа-Банк",
            cardName = "60 дней без %",
            badge = "От покупки · 60 дн.",
            graceMode = GraceMode.PURCHASE_BASED,
            graceDays = 60,
            minPaymentDay = 20,
            minPaymentPercentBps = 500,
            tipRu = "Отсчёт 60 дней начинается с даты первой покупки. После полного погашения цикл запускается заново. Мин. платёж 3–10%."
        ),
        CreditCardPreset(
            id = "alfa_365",
            bankName = "Альфа-Банк",
            cardName = "365 дней без %",
            badge = "От покупки · 365 дн.",
            graceMode = GraceMode.PURCHASE_BASED,
            graceDays = 365,
            minPaymentDay = 20,
            minPaymentPercentBps = 300,
            tipRu = "Год без % только на покупки первых 30 дней, с 31-го дня — 60 дней. Пропуск даже 1 мин. платежа сжигает весь грейс!"
        ),
        // Газпромбанк
        CreditCardPreset(
            id = "gpb_180",
            bankName = "Газпромбанк",
            cardName = "180 дней без %",
            badge = "Блочный · 180 дн.",
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 180,
            statementDay = 1,
            paymentPeriodDays = 20,
            minPaymentPercentBps = 300,
            tipRu = "2 расчётных месяца на покупки + 4 месяца на возврат (до 180 дн.). Обязательный ежемесячный платёж 3% (мин. 500 ₽)."
        ),
        // Яндекс Банк
        CreditCardPreset(
            id = "yandex_credit_120",
            bankName = "Яндекс Банк",
            cardName = "Кредитная / Супер Сплит",
            badge = "От покупки · 120 дн.",
            graceMode = GraceMode.PURCHASE_BASED,
            graceDays = 120,
            minPaymentDay = 15,
            minPaymentPercentBps = 500,
            tipRu = "Индивидуальный грейс (обычно 60–182 дн.) или график платежей Супер Сплита. Скорректируйте срок под ваш тариф в приложении."
        ),
        // Финуслуги
        CreditCardPreset(
            id = "finuslugi_partner",
            bankName = "Финуслуги",
            cardName = "Партнёрская кредитка",
            badge = "Настраиваемый · 120 дн.",
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 20,
            minPaymentPercentBps = 300,
            tipRu = "Финуслуги — маркетплейс Мосбиржи. Выберите базовый шаблон и уточните срок грейса банка-эмитента вручную."
        ),
        // Озон Банк
        CreditCardPreset(
            id = "ozon_140",
            bankName = "Озон Банк",
            cardName = "Ozon Кредитная 140 дней",
            badge = "По выписке · 140 дн.",
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 140,
            statementDay = 1,
            paymentPeriodDays = 20,
            minPaymentPercentBps = 300,
            tipRu = "Льготный период до 140 дней на покупки вне маркетплейса. Обязателен ежемесячный минимальный платёж."
        ),
        CreditCardPreset(
            id = "ozon_rassrochka",
            bankName = "Озон Банк",
            cardName = "Ozon Рассрочка (60 дн.)",
            badge = "От покупки · 60 дн.",
            graceMode = GraceMode.PURCHASE_BASED,
            graceDays = 60,
            minPaymentDay = 15,
            minPaymentPercentBps = 500,
            tipRu = "Беспроцентная рассрочка на покупки на Ozon. Укажите дату заказа и реальный срок рассрочки."
        ),
        // ВБ Банк
        CreditCardPreset(
            id = "wb_cash",
            bankName = "ВБ Банк",
            cardName = "WB Кэш",
            badge = "До конца мес. · 0%",
            graceMode = GraceMode.CALENDAR_MONTH_END,
            graceDays = 31,
            statementDay = 1,
            paymentPeriodDays = 0,
            minPaymentDay = 31,
            minPaymentPercentBps = 1000,
            tipRu = "Грейс до последнего дня календарного месяца: 0% при полном погашении в срок. При непогашении — комиссия 50 ₽ за каждую 1 000 ₽ долга, обязательный платёж до 10%. По акции переводы и снятие 0 ₽."
        ),
        // РСХБ
        CreditCardPreset(
            id = "rshb_svoya_115",
            bankName = "РСХБ",
            cardName = "Своя карта 115 дней",
            badge = "Честный · 115 дн.",
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 115,
            statementDay = 1,
            paymentPeriodDays = 25,
            minPaymentPercentBps = 300,
            tipRu = "Честный грейс по календарному месяцу: до 115 дней для покупок 1-го числа. Мин. платёж 3%. Наличные вне грейса."
        ),
        // ПСБ
        CreditCardPreset(
            id = "psb_180",
            bankName = "ПСБ",
            cardName = "180 дней без %",
            badge = "Линейный · 180 дн.",
            graceMode = GraceMode.PURCHASE_BASED,
            graceDays = 180,
            minPaymentDay = 20,
            minPaymentPercentBps = 300,
            tipRu = "Линейный коридор 180 дней от первой покупки. Новый грейс откроется только после полного обнуления долга. Мин. платёж 3%."
        )
    )

    fun forBank(bankName: String): List<CreditCardPreset> {
        return allPresets.filter { it.bankName.equals(bankName, ignoreCase = true) }
    }
}
