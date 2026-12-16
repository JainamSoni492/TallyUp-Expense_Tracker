package com.example.tallyup.data

object Seed {
    private val expense = listOf(
        Triple("Food", "restaurant", 0xFFEA580CL),
        Triple("Groceries", "cart", 0xFF16A34AL),
        Triple("Transport", "car", 0xFF2563EBL),
        Triple("Shopping", "bag", 0xFFDB2777L),
        Triple("Bills", "receipt", 0xFFCA8A04L),
        Triple("Rent", "home", 0xFF7C3AEDL),
        Triple("Health", "health", 0xFFDC2626L),
        Triple("Entertainment", "movie", 0xFF0891B2L),
        Triple("Travel", "flight", 0xFF0F766EL),
        Triple("Education", "school", 0xFF475569L),
        Triple("Other", "more", 0xFF64748BL)
    )

    private val income = listOf(
        Triple("Salary", "work", 0xFF16A34AL),
        Triple("Freelance", "laptop", 0xFF2563EBL),
        Triple("Gift", "gift", 0xFFDB2777L),
        Triple("Interest", "savings", 0xFFCA8A04L),
        Triple("Other income", "more", 0xFF64748BL)
    )

    /** Inserts starter categories and a Cash account on first run. */
    suspend fun ensure(db: AppDatabase) {
        if (db.categories().count() == 0) {
            val all = expense.map { (n, i, c) -> Category(name = n, iconKey = i, color = c, isIncome = false) } +
                income.map { (n, i, c) -> Category(name = n, iconKey = i, color = c, isIncome = true) }
            db.categories().insertAll(all)
        }
        if (db.accounts().count() == 0) {
            db.accounts().insert(
                Account(
                    name = "Cash",
                    type = "CASH",
                    color = 0xFF0F766EL,
                    iconKey = "wallet",
                    initialBalance = 0.0
                )
            )
        }
    }

    /** Makes sure the single "Me" person exists (fresh installs; upgraded databases get it from the migration). */
    suspend fun ensureSelf(db: AppDatabase) {
        if (db.tools().selfPerson() == null) {
            db.tools().insertPerson(Person(uid = newUid(), name = "Me", isSelf = true))
        }
    }
}
