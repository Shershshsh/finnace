package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.Work
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.local.AccountType

object CategoryIcons {
    fun forKey(key: String): ImageVector = when (key) {
        "shopping_cart" -> Icons.Outlined.ShoppingCart
        "restaurant" -> Icons.Outlined.Restaurant
        "directions_car" -> Icons.Outlined.DirectionsCar
        "home" -> Icons.Outlined.Home
        "medical_services" -> Icons.Outlined.MedicalServices
        "wifi" -> Icons.Outlined.Wifi
        "shopping_bag" -> Icons.Outlined.ShoppingBag
        "sports_esports" -> Icons.Outlined.SportsEsports
        "flight" -> Icons.Outlined.Flight
        "payments" -> Icons.Outlined.Payments
        "redeem" -> Icons.Outlined.Redeem
        "savings" -> Icons.Outlined.Savings
        "work" -> Icons.Outlined.Work
        "card_giftcard" -> Icons.Outlined.CardGiftcard
        "transfer" -> Icons.Outlined.SwapHoriz
        else -> Icons.Outlined.Category
    }

    fun forAccountType(type: String): ImageVector = when (type) {
        AccountType.DEBIT -> Icons.Outlined.CreditCard
        AccountType.CASH -> Icons.Outlined.AccountBalanceWallet
        AccountType.SAVINGS -> Icons.Outlined.Savings
        AccountType.CREDIT -> Icons.Outlined.CreditCard
        else -> Icons.Outlined.AccountBalance
    }

    val selectableKeys: List<Pair<String, String>> = listOf(
        "shopping_cart" to "Покупки",
        "restaurant" to "Еда",
        "directions_car" to "Транспорт",
        "home" to "Дом",
        "medical_services" to "Здоровье",
        "wifi" to "Связь",
        "shopping_bag" to "Шопинг",
        "sports_esports" to "Досуг",
        "flight" to "Поездки",
        "payments" to "Доход",
        "savings" to "Накопления",
        "work" to "Работа",
        "card_giftcard" to "Подарок",
        "category" to "Другое"
    )
}
