package diary

import androidx.room.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

val types = linkedMapOf(
    "Food" to listOf("Breakfast","Lunch","Dinner","Snacks","Tea / Coffee","Groceries"),
    "Travel" to listOf("Bus","Metro","Train","Auto","Cab","Flight"),
    "Shopping" to listOf("Clothes","Electronics","Home","Personal care","Gifts","Online"),
    "Bills" to listOf("Rent","Electricity","Water","Gas","Internet","Subscription"),
    "Recharge" to listOf("Mobile","DTH","Data pack","Metro card","FASTag","Wallet"),
    "Health" to listOf("Doctor","Medicine","Tests","Fitness","Insurance","Hospital"),
    "Education" to listOf("Fees","Books","Stationery","Course","Exam","Printing"),
    "Other" to listOf("Family","Donation","Entertainment","Repairs","Fine","Miscellaneous")
)
val payments = linkedMapOf("Saving" to "UPI · bank", "Credit Card" to "UPI · card", "Cash" to "Notes, coins")
private val amountPattern = Regex("""[0-9]{1,9}(\.[0-9]{0,2})?""")
private val idPattern = Regex("[A-Za-z0-9_-]{1,80}")
const val MAX_SAFE = 9_007_199_254_740_991L

fun paise(s: String): Long {
    if (!amountPattern.matches(s)) return 0
    return s.substringBefore('.').toLong() * 100 + s.substringAfter('.', "").padEnd(2,'0').toLong()
}

fun press(value: String, key: String): String = when (key) {
    "Delete" -> value.dropLast(1)
    "." -> if ('.' in value) value else value.ifEmpty { "0" } + "."
    else -> ((if (value == "0") "" else value) + key).takeIf(amountPattern::matches) ?: value
}

fun amount(value: Long, group: Boolean = true): String {
    val n = (value / 100).toString()
    val whole = if (!group || n.length <= 3) n else
        n.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + n.takeLast(3)
    return whole + if (value % 100 == 0L) "" else "." + (value % 100).toString().padStart(2,'0')
}
fun money(value: Long) = "₹" + amount(value)
fun dayTitle(day: LocalDate, today: LocalDate, header: Boolean = false): String {
    if (!header && day == today) return "Today"
    if (!header && day == today.minusDays(1)) return "Yesterday"
    val pattern = if (day.year == today.year) "d MMM" else "d MMM yyyy"
    return (if (day == today) "Today, " else "") + day.format(DateTimeFormatter.ofPattern(pattern, Locale.UK))
}

@Entity(indices = [Index("date","created","id")])
data class Expense(
    @PrimaryKey val id: String, val date: String, val category: String,
    val type: String, val paise: Long, val payment: String, val note: String,
    val created: Long, val updated: Long
) {
    fun checked() = apply {
        require(idPattern.matches(id))
        val day = LocalDate.parse(date)
        require(day.year in 1000..9999 && day.toString() == date)
        require(category in types && payment in payments)
        require(type.length <= 60 && note.length <= 500)
        require(type.toByteArray().decodeToString() == type && note.toByteArray().decodeToString() == note)
        require(paise in 1..99_999_999_999L && created in 1..MAX_SAFE && updated in created..MAX_SAFE)
    }
    fun title() = category + if (type.isEmpty()) "" else " › $type"
    fun edit() = Draft("edit", id, date, category, type, amount(paise,false), payment, note, created, updated)
}

@Entity
data class Draft(
    @PrimaryKey val slot: String = "new", val id: String = UUID.randomUUID().toString(),
    val date: String? = null, val category: String = "", val type: String = "",
    val input: String = "", val payment: String = "", val note: String = "",
    val created: Long = 0, val revision: Long = 0
) {
    fun pick(name: String) = if (name == category) this else copy(category = name, type = "")
    fun expense(today: LocalDate, now: Long): Expense {
        val day = date ?: today.toString()
        require(day <= today.toString())
        return Expense(id, day, category, type, paise(input), payment, note.trim(),
            if (revision == 0L) now else created, maxOf(now, Math.addExact(revision,1))).checked()
    }
}

data class Bucket(val category: String, val payment: String, val subtotal: Long)
class Summary(val month: String, buckets: List<Bucket>, val recent: List<Expense>) {
    private fun List<Bucket>.sum() = fold(0L) { n, b -> Math.addExact(n,b.subtotal) }
    val total = buckets.sum()
    val categories = types.keys.associateWith { c -> buckets.filter { it.category == c }.sum() }
    val methods = payments.keys.associateWith { p -> buckets.filter { it.payment == p }.sum() }
    val ranked = categories.filterValues { it > 0 }.entries.sortedByDescending { it.value }
}
