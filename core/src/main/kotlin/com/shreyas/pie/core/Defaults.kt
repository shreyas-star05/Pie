package com.shreyas.pie.core

/** What a new phone starts with. Everyone gets the same names, so the Sheet adds up neatly across the family. */
object Defaults {
    val EXPENSE = listOf(
        Category("Groceries", "🛒"),
        Category("Veg & Fruits", "🥬"),
        Category("Milk", "🥛"),
        Category("Eating out", "🍽️"),
        Category("Fuel", "⛽"),
        Category("Travel", "🚕"),
        Category("Bills", "💡"),
        Category("Recharge", "📱"),
        Category("Rent & EMI", "🏠"),
        Category("Medical", "💊"),
        Category("Shopping", "🛍️"),
        Category("Home", "🧹"),
        Category("Gifts & Pooja", "🎁"),
        Category("Education", "📚"),
        Category("Invest & SIP", "📈"),
        Category("Other", "🧾"),
    )

    val INCOME = listOf(
        Category("Salary", "💼"),
        Category("Pension", "🏦"),
        Category("Consulting", "🤝"),
        Category("Interest", "💰"),
        Category("Rent received", "🏘️"),
        Category("Gift", "🎁"),
        Category("Refund", "↩️"),
        Category("Other", "🧾"),
    )

    val PAID_VIA = listOf("UPI", "Cash", "Card", "Bank")

    /** Picks offered when adding a category (any emoji can also be typed). */
    val EMOJIS = listOf(
        "🛒", "🥬", "🥛", "🍽️", "☕", "⛽", "🚕", "🚗", "✈️", "💡", "📱", "🏠",
        "💊", "🏥", "🛍️", "👕", "💇", "🧹", "🔧", "🎁", "🙏", "📚", "🧒", "🐶",
        "🎬", "🏋️", "📦", "📈", "💼", "💰", "🏦", "🧾",
    )

    const val NAME_MAX = 24
    const val NOTE_MAX = 120
    const val CATEGORY_MAX = 24
    const val PAID_VIA_MAX = 20
}
