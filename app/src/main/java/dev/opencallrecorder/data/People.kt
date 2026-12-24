package dev.opencallrecorder.data

import org.json.JSONArray
import org.json.JSONObject

/** Someone the user chose to record. Known by name, because internet calls come without a number. */
data class Person(val name: String, val numbers: List<String>) {
    /** Internet calls from people who are not in the contacts show a number where the name would be. */
    fun isOnCall(number: String?, name: String?): Boolean =
        name != null && tidy(name).equals(tidy(this.name), ignoreCase = true) ||
            listOfNotNull(number, name).any { given -> numbers.any { sameNumber(it, given) } }

    companion object {
        /** Apps wrap names in invisible characters that set the text direction. */
        private fun tidy(name: String) = name.filterNot { Character.getType(it) == Character.FORMAT.toInt() }.trim()

        /** The same number can be written with or without its country code, so compare the end of it. */
        fun sameNumber(a: String, b: String): Boolean {
            val first = a.filter(Char::isDigit)
            val second = b.filter(Char::isDigit)
            val length = minOf(first.length, second.length, 9)
            return if (length < 7) first.isNotEmpty() && first == second else first.takeLast(length) == second.takeLast(length)
        }

        fun toJson(people: List<Person>): String = JSONArray(
            people.map { JSONObject().put("name", it.name).put("numbers", JSONArray(it.numbers)) },
        ).toString()

        fun fromJson(text: String): List<Person> {
            val all = JSONArray(text)
            return (0 until all.length()).map(all::getJSONObject).map { person ->
                val numbers = person.getJSONArray("numbers")
                Person(person.getString("name"), (0 until numbers.length()).map(numbers::getString))
            }
        }
    }
}
