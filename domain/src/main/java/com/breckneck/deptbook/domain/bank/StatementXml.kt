package com.breckneck.deptbook.domain.bank

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/** Always parse the prechecked character stream, never let an encoding declaration
 * reinterpret bytes. Reject the entire DTD syntax, even on Android's older SAX. */
internal fun readStatementXml(
    text: String,
    work: StatementWork,
    start: (String, Attributes) -> Unit = { _, _ -> },
    chars: (String) -> Unit = {},
    end: (String) -> Unit = {},
) {
    require("<!" !in text && '\u0000' !in text)
    val handler = object : DefaultHandler() {
        var depth = 0
        var tags = 0
        override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            throw SAXException("Unsupported entity")

        override fun startElement(uri: String?, localName: String, qName: String, attributes: Attributes) {
            checkLimit(++depth <= 60 && ++tags <= 1_500_000 && attributes.length <= 128)
            if (tags % 512 == 0) work.check()
            start(localName, attributes)
        }

        override fun characters(ch: CharArray, offset: Int, length: Int) {
            chars(String(ch, offset, length))
        }

        override fun endElement(uri: String?, localName: String, qName: String?) {
            end(localName)
            depth--
        }
    }
    SAXParserFactory.newInstance().apply { isNamespaceAware = true }
        .newSAXParser().parse(InputSource(StringReader(text)), handler)
}
