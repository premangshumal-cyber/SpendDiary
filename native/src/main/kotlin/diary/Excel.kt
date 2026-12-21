package diary

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Inline strings avoid both a global string table and formula evaluation.
object Excel {
    private const val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val pkg = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val mime = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    private val escapePattern = Regex("_x[0-9a-fA-F]{4}_|[\\x00-\\x08\\x0B-\\x0D\\x0E-\\x1F\\uFFFE\\uFFFF]")
    private fun xml(s: String) = escapePattern.replace(s) {
        if (it.value.length > 1) "_x005F_" + it.value.drop(1)
        else "_x" + it.value[0].code.toString(16).padStart(4,'0') + "_"
    }.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")

    fun write(output: OutputStream, summary: Summary, expenses: Sequence<Expense>) {
        // Excel guarantees 15 decimal digits. Fail before rounding a total.
        if (summary.total > 999_999_999_999_999L) throw TooLarge()
        ZipOutputStream(output.buffered()).use { zip ->
            val w = zip.bufferedWriter()
            fun part(path: String, body: String) {
                w.flush()
                zip.putNextEntry(ZipEntry(path))
                w.write("""<?xml version="1.0" encoding="UTF-8"?>""")
                w.write(body)
            }
            part("[Content_Types].xml","""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="$mime.sheet.main+xml"/>
                <Override PartName="/xl/styles.xml" ContentType="$mime.styles+xml"/>
                <Override PartName="/xl/worksheets/sheet1.xml" ContentType="$mime.worksheet+xml"/>
                <Override PartName="/xl/worksheets/sheet2.xml" ContentType="$mime.worksheet+xml"/></Types>""")
            part("_rels/.rels","""<Relationships xmlns="$pkg"><Relationship Id="r1" Type="$rel/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            part("xl/workbook.xml","""<workbook xmlns="$main" xmlns:r="$rel"><sheets>
                <sheet name="Expenses" sheetId="1" r:id="r1"/>
                <sheet name="Monthly totals" sheetId="2" r:id="r2"/></sheets></workbook>""")
            part("xl/_rels/workbook.xml.rels","""<Relationships xmlns="$pkg">
                <Relationship Id="r1" Type="$rel/worksheet" Target="worksheets/sheet1.xml"/>
                <Relationship Id="r2" Type="$rel/worksheet" Target="worksheets/sheet2.xml"/>
                <Relationship Id="r3" Type="$rel/styles" Target="styles.xml"/></Relationships>""")
            part("xl/styles.xml","""<styleSheet xmlns="$main">
                <fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>
                <fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>
                <borders count="1"><border/></borders>
                <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                <cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                <xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs>
                <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""")
            var index = 0
            fun sheet(n: Int, vararg widths: Int) {
                index = 0
                part("xl/worksheets/sheet$n.xml","""<worksheet xmlns="$main"><cols>""")
                widths.forEachIndexed { i,width ->
                    w.write("""<col min="${i+1}" max="${i+1}" width="$width" customWidth="1"/>""")
                }
                w.write("</cols><sheetData>")
            }
            fun row(vararg cells: Any?) {
                if (++index > 1_048_576) throw TooLarge()
                w.write("""<row r="$index">""")
                cells.forEachIndexed { i,v ->
                    val p = ('A'+i).toString()+index
                    when (v) {
                        is String -> w.write("""<c r="$p" t="inlineStr"><is><t xml:space="preserve">${xml(v)}</t></is></c>""")
                        is Long -> w.write("""<c r="$p" s="1" t="n"><v>${v/100}.${(v%100).toString().padStart(2,'0')}</v></c>""")
                        null -> Unit
                        else -> error("Unexpected cell")
                    }
                }
                w.write("</row>")
            }
            sheet(1,14,16,25,18,16,48)
            row("Date","Category","Type","Amount","Paid by","Note")
            var sum = 0L
            for (e in expenses) {
                row(e.date,e.category,e.type,e.paise,e.payment,e.note)
                sum = Math.addExact(sum,e.paise)
            }
            check(sum == summary.total)
            w.write("</sheetData></worksheet>")
            sheet(2,18,18,4,18,18)
            row("Category","Amount",null,"Paid by","Amount")
            val methods = payments.keys.toList()
            types.keys.forEachIndexed { i,c ->
                val p = methods.getOrNull(i)
                row(c, summary.categories[c], null, p, p?.let { summary.methods[it] })
            }
            row("Total",sum,null,"Total",sum)
            w.write("</sheetData></worksheet>")
            w.flush()
        }
    }
}
