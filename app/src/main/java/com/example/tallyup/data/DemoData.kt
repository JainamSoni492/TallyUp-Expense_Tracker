package com.example.tallyup.data

/**
 * What the app shows when it was not opened with a fingerprint: someone who only just started using it.
 * One cash account, one small income and three small expenses. Change the numbers below to taste.
 * These rows carry the id prefix "demo-" so their dates can be moved forward and they look recent.
 */
object DemoData {
    private const val DAY = 24L * 60 * 60 * 1000
    private const val HOUR = 60L * 60 * 1000

    private data class Row(val id: String, val title: String, val amount: Double, val income: Boolean, val category: String, val agoMs: Long)

    private val rows = listOf(
        Row("demo-1", "Cash from home", 50.0, true, "Other income", 2 * DAY + 3 * HOUR),
        Row("demo-2", "Tea", 10.0, false, "Food", 2 * DAY - 1 * HOUR),
        Row("demo-3", "Biscuits", 12.0, false, "Groceries", 1 * DAY + 5 * HOUR),
        Row("demo-4", "Auto", 20.0, false, "Transport", 1 * DAY - 2 * HOUR)
    )

    suspend fun ensure(db: AppDatabase) {
        Seed.ensure(db)
        Seed.ensureSelf(db)
        val now = System.currentTimeMillis()
        val newest = db.txns().newestDemoDate()
        if (newest != null) {
            // Already made earlier: move the dates forward so the newest one is never older than about two days.
            val age = now - newest
            if (age > 2 * DAY) db.txns().shiftDemoDates((age / DAY - 1) * DAY)
            return
        }
        val account = db.accounts().all().firstOrNull() ?: return
        val cats = db.categories().all()
        for (r in rows) {
            val cat = cats.firstOrNull { it.name == r.category && it.isIncome == r.income }
                ?: cats.firstOrNull { it.isIncome == r.income } ?: continue
            db.txns().insert(
                Txn(
                    title = r.title, amount = r.amount, isIncome = r.income, accountId = account.id,
                    categoryId = cat.id, date = now - r.agoMs, externalId = r.id
                )
            )
        }
    }
}
