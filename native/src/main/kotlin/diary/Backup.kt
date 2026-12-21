package diary

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.io.*
import java.nio.charset.StandardCharsets

const val FILE_LIMIT = 100 * 1024 * 1024

// Bound both the file and individual tokens before the parser allocates a String.
private class Limited(input: InputStream) : FilterInputStream(input) {
    private var bytes = 0
    private var token = 0
    private var quoted = false
    private var escape = false
    private fun inspect(b: Int) {
        require(++bytes <= FILE_LIMIT)
        if (escape) escape = false
        else if (quoted && b == 92) escape = true
        else if (b == 34) quoted = !quoted
        if (!quoted && (b <= 32 || b == 44 || b == 58 || b == 34)) token = 0
        require(++token <= 4096)
    }
    override fun read(): Int = super.read().also { if (it >= 0) inspect(it) }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = super.read(b,off,len)
        for (i in off until off+count) inspect(b[i].toInt() and 255)
        return count
    }
}

class TooLarge : IOException()
class LimitedOutput(out: OutputStream) : FilterOutputStream(out) {
    private var remaining = FILE_LIMIT
    override fun write(b: Int) {
        if (--remaining < 0) throw TooLarge()
        out.write(b)
    }
    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len > remaining) throw TooLarge()
        remaining -= len
        out.write(b,off,len)
    }
}

object Backup {
    private fun JsonReader.string(): String {
        require(peek() == JsonToken.STRING)
        return nextString()
    }
    private fun JsonReader.integer(): Long {
        require(peek() == JsonToken.NUMBER)
        return nextString().toLong()
    }
    private inline fun JsonReader.fields(read: (String) -> Unit) {
        beginObject()
        val names = mutableSetOf<String>()
        while (hasNext()) {
            val field = nextName()
            require(names.add(field))
            read(field)
        }
        endObject()
    }

    fun read(input: InputStream, consume: (List<Expense>) -> Unit) {
        JsonReader(InputStreamReader(Limited(input), StandardCharsets.UTF_8.newDecoder())).use { r ->
            r.strictness = Strictness.STRICT
            var app = false
            var version = false
            var entries = false
            r.fields {
                when (it) {
                    "app" -> app = r.string() == "SpendDiary"
                    "version" -> version = r.integer() == 1L
                    "entries" -> {
                        entries = true
                        r.beginArray()
                        val batch = ArrayList<Expense>(256)
                        while (r.hasNext()) {
                            batch.add(row(r))
                            if (batch.size == 256) {
                                consume(batch.toList())
                                batch.clear()
                            }
                        }
                        r.endArray()
                        if (batch.isNotEmpty()) consume(batch)
                    }
                    else -> error("Unsupported field")
                }
            }
            require(app && version && entries && r.peek() == JsonToken.END_DOCUMENT)
        }
    }

    fun row(r: JsonReader): Expense {
        val text = mutableMapOf<String,String>()
        val numbers = mutableMapOf<String,Long>()
        r.fields {
            when (it) {
                "id","date","category","type","payment","note" -> text[it] = r.string()
                "paise","created","updated" -> numbers[it] = r.integer()
                else -> error("Unsupported field")
            }
        }
        return Expense(text.getValue("id"),text.getValue("date"),text.getValue("category"),
            text.getValue("type"),numbers.getValue("paise"),text.getValue("payment"),
            text.getValue("note"),numbers.getValue("created"),numbers.getValue("updated")).checked()
    }

    fun write(out: OutputStream, rows: Sequence<Expense>) {
        JsonWriter(LimitedOutput(out).bufferedWriter()).use { w ->
            w.beginObject().name("app").value("SpendDiary").name("version").value(1L)
            w.name("entries").beginArray()
            for (e in rows) {
                e.checked()
                w.beginObject().name("id").value(e.id).name("date").value(e.date)
                    .name("category").value(e.category).name("type").value(e.type)
                    .name("paise").value(e.paise).name("payment").value(e.payment)
                    .name("note").value(e.note).name("created").value(e.created)
                    .name("updated").value(e.updated).endObject()
            }
            w.endArray().endObject()
        }
    }
}
