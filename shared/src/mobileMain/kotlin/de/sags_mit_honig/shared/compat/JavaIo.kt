package de.sags_mit_honig.shared.compat

// ---------------------------------------------------------------------------
// Übergangsschicht: minimale, plattformübergreifende Nachbildung der java.io-
// Klassen, die der aus der Android-App übernommene Netzwerkcode benutzt
// (Streams im Speicher, bufferedReader().readText(), DataOutputStream …).
// Neuer Code sollte stattdessen SmhApi verwenden.
// ---------------------------------------------------------------------------

open class IOException(message: String? = null, cause: Throwable? = null) : Exception(message, cause)

/** String → UTF-8-Bytes (wie String.toByteArray() auf der JVM). */
fun String.toByteArray(): ByteArray = encodeToByteArray()

abstract class InputStream : AutoCloseable {
    /** Nächstes Byte (0..255) oder -1 am Ende. */
    abstract fun read(): Int

    open fun read(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size): Int {
        if (length == 0) return 0
        var n = 0
        while (n < length) {
            val b = read()
            if (b < 0) break
            buffer[offset + n] = b.toByte()
            n++
        }
        return if (n == 0) -1 else n
    }

    open fun readBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        copyTo(out)
        return out.toByteArray()
    }

    fun copyTo(out: OutputStream): Long {
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = read(buf, 0, buf.size)
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return total
    }

    fun bufferedReader(): BufferedReader = BufferedReader(readBytes().decodeToString())
    fun reader(): BufferedReader = bufferedReader()

    override fun close() {}
}

class ByteArrayInputStream(private val data: ByteArray) : InputStream() {
    private var pos = 0
    override fun read(): Int = if (pos < data.size) data[pos++].toInt() and 0xFF else -1
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (pos >= data.size) return -1
        val n = minOf(length, data.size - pos)
        data.copyInto(buffer, offset, pos, pos + n)
        pos += n
        return n
    }
    override fun readBytes(): ByteArray = data.copyOfRange(pos, data.size).also { pos = data.size }
}

class BufferedReader(private val text: String) : AutoCloseable {
    private var lines: Iterator<String>? = null
    fun readText(): String = text
    fun readLines(): List<String> = text.lines()
    fun readLine(): String? {
        val it = lines ?: text.lineSequence().iterator().also { lines = it }
        return if (it.hasNext()) it.next() else null
    }
    override fun close() {}
}

abstract class OutputStream : AutoCloseable {
    abstract fun write(b: Int)
    open fun write(bytes: ByteArray) = write(bytes, 0, bytes.size)
    open fun write(bytes: ByteArray, offset: Int, length: Int) {
        for (i in offset until offset + length) write(bytes[i].toInt())
    }
    open fun flush() {}
    override fun close() = flush()

    fun bufferedWriter(): Writer = Writer(this)
    fun writer(): Writer = Writer(this)
}

open class ByteArrayOutputStream : OutputStream() {
    private var buf = ByteArray(1024)
    private var count = 0
    private fun ensure(extra: Int) {
        if (count + extra > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, count + extra))
    }
    override fun write(b: Int) { ensure(1); buf[count++] = b.toByte() }
    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        ensure(length); bytes.copyInto(buf, count, offset, offset + length); count += length
    }
    fun toByteArray(): ByteArray = buf.copyOf(count)
    fun size(): Int = count
    override fun toString(): String = toByteArray().decodeToString()
}

/** Schreibt Text als UTF-8 in einen OutputStream (wie bufferedWriter()). */
class Writer(private val out: OutputStream) : AutoCloseable {
    fun write(text: String) = out.write(text.encodeToByteArray())
    fun append(text: CharSequence): Writer { write(text.toString()); return this }
    fun flush() = out.flush()
    override fun close() = out.close()
}

open class FilterOutputStream(protected val out: OutputStream) : OutputStream() {
    override fun write(b: Int) = out.write(b)
    override fun write(bytes: ByteArray, offset: Int, length: Int) = out.write(bytes, offset, length)
    override fun flush() = out.flush()
}

class BufferedOutputStream(out: OutputStream) : FilterOutputStream(out)

class DataOutputStream(out: OutputStream) : FilterOutputStream(out) {
    /** Wie Java: schreibt das untere Byte jedes Zeichens (für ASCII-Header gedacht). */
    fun writeBytes(text: String) { for (c in text) out.write(c.code and 0xFF) }
}

/** Nachbildung von kotlin.text.Charsets (nur UTF-8 wird verwendet). */
object Charsets {
    const val UTF_8 = "UTF-8"
}

/** Wie String.toByteArray(Charsets.UTF_8) auf der JVM. */
fun String.toByteArray(charset: String): ByteArray = encodeToByteArray()
