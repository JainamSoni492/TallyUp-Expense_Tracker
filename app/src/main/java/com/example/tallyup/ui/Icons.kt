package com.example.tallyup.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.vector.ImageVector

object AppIcons {
    val all: Map<String, ImageVector> = linkedMapOf(
        "restaurant" to Icons.Filled.Restaurant,
        "cart" to Icons.Filled.ShoppingCart,
        "car" to Icons.Filled.DirectionsCar,
        "bag" to Icons.Filled.ShoppingBag,
        "receipt" to Icons.Filled.Receipt,
        "home" to Icons.Filled.Home,
        "health" to Icons.Filled.LocalHospital,
        "movie" to Icons.Filled.Movie,
        "flight" to Icons.Filled.Flight,
        "school" to Icons.Filled.School,
        "work" to Icons.Filled.Work,
        "laptop" to Icons.Filled.Laptop,
        "gift" to Icons.Filled.CardGiftcard,
        "savings" to Icons.Filled.Savings,
        "coffee" to Icons.Filled.LocalCafe,
        "music" to Icons.Filled.MusicNote,
        "game" to Icons.Filled.SportsEsports,
        "fuel" to Icons.Filled.LocalGasStation,
        "wifi" to Icons.Filled.Wifi,
        "phone" to Icons.Filled.PhoneAndroid,
        "fitness" to Icons.Filled.FitnessCenter,
        "pets" to Icons.Filled.Pets,
        "child" to Icons.Filled.ChildCare,
        "build" to Icons.Filled.Build,
        "wallet" to Icons.Filled.AccountBalanceWallet,
        "bank" to Icons.Filled.AccountBalance,
        "card" to Icons.Filled.CreditCard,
        "more" to Icons.Filled.MoreHoriz
    )

    /**
     * Resolves any stored icon key: an original built-in key, an "mdi:" library key, or (for anything unknown,
     * blank or removed) the generic category icon. Never throws and never returns null.
     */
    fun get(key: String): ImageVector = all[key] ?: IconLibrary.vector(key) ?: Icons.Filled.Category
}

object Palette {
    val colors: List<Long> = listOf(
        0xFF0F766EL, 0xFF2563EBL, 0xFF7C3AEDL, 0xFFDB2777L, 0xFFDC2626L,
        0xFFEA580CL, 0xFFCA8A04L, 0xFF16A34AL, 0xFF0891B2L, 0xFF475569L
    )
}

/** key, label, default icon key */
val AccountTypes: List<Triple<String, String, String>> = listOf(
    Triple("CASH", "Cash", "wallet"),
    Triple("BANK", "Bank", "bank"),
    Triple("CARD", "Card", "card"),
    Triple("WALLET", "Wallet", "phone")
)

fun accountTypeLabel(type: String): String =
    AccountTypes.firstOrNull { it.first == type }?.second ?: "Account"

fun accountTypeIcon(type: String): String =
    AccountTypes.firstOrNull { it.first == type }?.third ?: "wallet"

val Frequencies: List<Pair<String, String>> = listOf(
    "DAILY" to "Daily",
    "WEEKLY" to "Weekly",
    "MONTHLY" to "Monthly",
    "YEARLY" to "Yearly"
)

fun frequencyLabel(key: String): String =
    Frequencies.firstOrNull { it.first == key }?.second ?: key
