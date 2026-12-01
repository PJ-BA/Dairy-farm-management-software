package com.example.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val farmName: String = "My Dairy Farm",
    val farmJoinCode: String = "",
    val currencySymbol: String = "₹",
    val defaultMilkPrice: Double = 60.0,
    val feedingRemindersEnabled: Boolean = true,
    val lowStockAlertsEnabled: Boolean = true,
    val productionDropAlertsEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class FarmRole(
    val title: String,
    val subtitle: String,
    val canAccessMilk: Boolean,
    val canAccessFeeding: Boolean,
    val canAccessFinance: Boolean,
    val canManageFarmSettings: Boolean
) {
    ADMIN(
        title = "Farm Admin",
        subtitle = "Full access to Milk, Feeding, Finance & Settings",
        canAccessMilk = true,
        canAccessFeeding = true,
        canAccessFinance = true,
        canManageFarmSettings = true
    ),
    CATTLE_HANDLER(
        title = "Cattle Handler",
        subtitle = "Manage cattle herd & daily milk production",
        canAccessMilk = true,
        canAccessFeeding = false,
        canAccessFinance = false,
        canManageFarmSettings = false
    ),
    INVENTORY_MANAGER(
        title = "Inventory Manager",
        subtitle = "Manage feed stock, schedules & reminders",
        canAccessMilk = false,
        canAccessFeeding = true,
        canAccessFinance = false,
        canManageFarmSettings = false
    ),
    AUDITOR(
        title = "Farm Auditor",
        subtitle = "Manage income, expenses, P&L & reports",
        canAccessMilk = false,
        canAccessFeeding = false,
        canAccessFinance = true,
        canManageFarmSettings = false
    );

    companion object {
        fun fromString(value: String): FarmRole =
            entries.firstOrNull { it.name == value } ?: ADMIN
    }
}

@IgnoreExtraProperties
data class StaffProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val role: String = FarmRole.ADMIN.name,
    val pinCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val farmRole: FarmRole
        get() = FarmRole.fromString(role)
}

@IgnoreExtraProperties
data class Cattle(
    @DocumentId val id: String = "",
    val userId: String = "",
    val tagNumber: String = "",
    val name: String = "",
    val species: String = "Cow",
    val breed: String = "",
    val registrationDate: String = "",
    @get:PropertyName("isActive")
    @set:PropertyName("isActive")
    var isActive: Boolean = true,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class MilkRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val cattleId: String = "",
    val cattleTag: String = "",
    val cattleName: String = "",
    val date: String = "",
    val morningLitres: Double = 0.0,
    val eveningLitres: Double = 0.0,
    val totalLitres: Double = 0.0,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class FeedItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = "Concentrate",
    val quantity: Double = 0.0,
    val unit: String = "kg",
    val costPerUnit: Double = 0.0,
    val minStockLevel: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isLowStock: Boolean
        get() = quantity <= minStockLevel
}

@IgnoreExtraProperties
data class FeedingSchedule(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val targetGroup: String = "",
    val feedId: String = "",
    val feedName: String = "",
    val quantity: Double = 0.0,
    val unit: String = "kg",
    val feedingTime: String = "06:00",
    @get:PropertyName("isActive")
    @set:PropertyName("isActive")
    var isActive: Boolean = true,
    val lastCompletedDate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class FeedingRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val scheduleId: String = "",
    val scheduleTitle: String = "",
    val feedId: String = "",
    val feedName: String = "",
    val quantityConsumed: Double = 0.0,
    val unit: String = "kg",
    val date: String = "",
    val time: String = "",
    val status: String = "Completed",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class FarmTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val date: String = "",
    val type: String = "Income",
    val category: String = "Milk Sales",
    val description: String = "",
    val amount: Double = 0.0,
    val quantityLitres: Double = 0.0,
    val pricePerLitre: Double = 0.0,
    val paymentMethod: String = "Cash",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

object FarmConstants {
    val SPECIES_OPTIONS = listOf("Cow", "Buffalo")
    val BREED_SUGGESTIONS = listOf("Holstein", "Jersey", "Gir", "Sahiwal", "Murrah", "Crossbred")
    val FEED_CATEGORIES = listOf(
        "Green Fodder",
        "Dry Fodder",
        "Concentrate",
        "Silage",
        "Mineral Mix",
        "Supplements"
    )
    val FEED_UNITS = listOf("kg", "grams", "bales", "litres")
    val INCOME_CATEGORIES = listOf("Milk Sales", "Cattle Sale", "Manure / Compost", "Dairy Products", "Other Income")
    val EXPENSE_CATEGORIES = listOf(
        "Cattle Feed",
        "Medicines & Vet",
        "Labour",
        "Transportation",
        "Equipment & Maintenance",
        "Electricity & Water",
        "Other Miscellaneous"
    )
    val PAYMENT_METHODS = listOf("Cash", "UPI", "Bank Transfer", "Card")
    val CURRENCY_OPTIONS = listOf("₹", "$", "€", "£")
}
