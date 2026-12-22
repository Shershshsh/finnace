package com.example.domain

import com.example.data.local.CategoryEntity

data class BankPreset(
    val bankName: String,
    val shortCode: String,
    val colorHex: Long
)

object BankPresets {
    val russianBanks = listOf(
        BankPreset("ОТП Банк", "ОТП", 0xFF65A30DL),
        BankPreset("Сбер", "СБ", 0xFF16A34AL),
        BankPreset("Т-Банк", "Т", 0xFFEAB308L),
        BankPreset("ВТБ", "ВТБ", 0xFF2563EBL),
        BankPreset("Альфа-Банк", "А", 0xFFE11D48L),
        BankPreset("Газпромбанк", "ГПБ", 0xFF1D4ED8L),
        BankPreset("Яндекс Банк", "Я", 0xFFF97316L),
        BankPreset("Финуслуги", "ФУ", 0xFF0EA5E9L),
        BankPreset("Озон Банк", "OZ", 0xFF0284C7L),
        BankPreset("ВБ Банк", "WB", 0xFFA855F7L),
        BankPreset("РСХБ", "РСХ", 0xFF15803DL),
        BankPreset("ПСБ", "ПСБ", 0xFFEA580CL),
        BankPreset("Наличные", "₽", 0xFFEC4899L),
        BankPreset("Другой банк", "Б", 0xFF8B5CF6L)
    )

    fun colorForBank(bankName: String): Long {
        return russianBanks.firstOrNull {
            it.bankName.equals(bankName, ignoreCase = true)
        }?.colorHex ?: 0xFF475569L
    }

    fun shortCodeForBank(bankName: String): String {
        return russianBanks.firstOrNull {
            it.bankName.equals(bankName, ignoreCase = true)
        }?.shortCode ?: bankName.trim().take(2).uppercase().ifEmpty { "₽" }
    }

    fun defaultCategories(): List<CategoryEntity> = listOf(
        // Expense categories
        CategoryEntity(name = "Продукты", type = "EXPENSE", iconKey = "shopping_cart", colorHex = 0xFFEC4899L, isCustom = false),
        CategoryEntity(name = "Кафе и еда", type = "EXPENSE", iconKey = "restaurant", colorHex = 0xFFF472B6L, isCustom = false),
        CategoryEntity(name = "Транспорт", type = "EXPENSE", iconKey = "directions_car", colorHex = 0xFFA855F7L, isCustom = false),
        CategoryEntity(name = "Дом и ЖКХ", type = "EXPENSE", iconKey = "home", colorHex = 0xFFC084FCL, isCustom = false),
        CategoryEntity(name = "Здоровье", type = "EXPENSE", iconKey = "medical_services", colorHex = 0xFFE11D48L, isCustom = false),
        CategoryEntity(name = "Связь и подписки", type = "EXPENSE", iconKey = "wifi", colorHex = 0xFF8B5CF6L, isCustom = false),
        CategoryEntity(name = "Покупки", type = "EXPENSE", iconKey = "shopping_bag", colorHex = 0xFFDB2777L, isCustom = false),
        CategoryEntity(name = "Развлечения", type = "EXPENSE", iconKey = "sports_esports", colorHex = 0xFFF59E0BL, isCustom = false),
        CategoryEntity(name = "Путешествия", type = "EXPENSE", iconKey = "flight", colorHex = 0xFFFB7185L, isCustom = false),
        CategoryEntity(name = "Прочее", type = "EXPENSE", iconKey = "category", colorHex = 0xFFA78BFAL, isCustom = false),
        // Income categories
        CategoryEntity(name = "Зарплата", type = "INCOME", iconKey = "payments", colorHex = 0xFF1F9D7AL, isCustom = false),
        CategoryEntity(name = "Кэшбэк", type = "INCOME", iconKey = "redeem", colorHex = 0xFFEC4899L, isCustom = false),
        CategoryEntity(name = "Проценты", type = "INCOME", iconKey = "savings", colorHex = 0xFFA855F7L, isCustom = false),
        CategoryEntity(name = "Подработка", type = "INCOME", iconKey = "work", colorHex = 0xFFF472B6L, isCustom = false),
        CategoryEntity(name = "Подарок / Прочее", type = "INCOME", iconKey = "card_giftcard", colorHex = 0xFFC084FCL, isCustom = false)
    )
}
