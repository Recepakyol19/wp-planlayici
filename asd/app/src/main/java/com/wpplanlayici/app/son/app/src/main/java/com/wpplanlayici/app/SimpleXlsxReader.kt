package com.wpplanlayici.app

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

object SimpleXlsxReader {

    fun readMatrix(inputStream: InputStream): List<List<String>> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name
                    if (name == "xl/sharedStrings.xml" || name.startsWith("xl/worksheets/sheet")) {
                        entries[name] = readAllBytes(zis)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()

        val sheetBytes = entries["xl/worksheets/sheet1.xml"]
            ?: entries.entries
                .filter { it.key.matches(Regex("^xl/worksheets/sheet\\d+\\.xml$", RegexOption.IGNORE_CASE)) }
                .sortedBy { it.key }
                .firstOrNull()?.value
            ?: throw IllegalArgumentException("Excel dosyasında okunabilir çalışma sayfası bulunamadı.")

        return parseSheet(sheetBytes, sharedStrings)
    }

    private fun readAllBytes(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var currentText = StringBuilder()
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            inSi = true
                            currentText = StringBuilder()
                        }
                        "t" -> if (inSi) {
                            currentText.append(parser.nextText())
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "si" && inSi) {
                        result.add(currentText.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseSheet(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow: MutableList<String>? = null
        var fallbackCol = 0
        var currentCol = 0
        var currentCellType: String? = null
        var cellValue = StringBuilder()
        var inCell = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> {
                            currentRow = mutableListOf()
                            fallbackCol = 0
                        }
                        "c" -> {
                            inCell = true
                            cellValue = StringBuilder()
                            currentCellType = parser.getAttributeValue(null, "t")
                            val ref = parser.getAttributeValue(null, "r") ?: ""
                            currentCol = colRefToIndex(ref, fallbackCol)
                            fallbackCol = currentCol + 1
                        }
                        "v" -> if (inCell) {
                            val raw = parser.nextText()
                            if (currentCellType == "s") {
                                val idx = raw.trim().toIntOrNull()
                                if (idx != null && idx in sharedStrings.indices) {
                                    cellValue.append(sharedStrings[idx])
                                }
                            } else {
                                cellValue.append(raw)
                            }
                        }
                        "t" -> if (inCell && currentCellType == "inlineStr") {
                            cellValue.append(parser.nextText())
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "c" -> {
                            val row = currentRow
                            if (inCell && row != null) {
                                while (row.size <= currentCol) row.add("")
                                row[currentCol] = cellValue.toString().trim()
                            }
                            inCell = false
                        }
                        "row" -> {
                            val row = currentRow
                            if (row != null && row.any { it.isNotBlank() }) {
                                rows.add(row)
                            }
                            currentRow = null
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun colRefToIndex(ref: String, fallback: Int): Int {
        val letters = ref.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return fallback
        var idx = 0
        for (ch in letters) {
            idx = idx * 26 + (ch.code - 'A'.code + 1)
        }
        return (idx - 1).coerceAtLeast(0)
    }
}
