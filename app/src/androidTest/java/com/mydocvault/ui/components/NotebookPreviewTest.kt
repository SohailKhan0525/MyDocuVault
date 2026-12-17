package com.mydocvault.ui.components

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookPreviewTest {
    @Test fun displayMarkdownCodeAndTextOutputOnly() {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File.createTempFile("notebook", ".ipynb", cache)
        try {
            file.writeText("""{"cells":[
                {"cell_type":"markdown","source":["# My ","notebook"]},
                {"cell_type":"code","source":"print(42)","outputs":[
                    {"data":{"text/plain":["42"],"text/html":"<script>bad()</script>"}}
                ]}
            ]}""")
            val article = requireNotNull(readDocument(file, "ipynb").article)
            assertTrue(article.contains("<h1>My notebook</h1>"))
            assertTrue(article.contains("print(42)"))
            assertTrue(article.contains("<pre>42</pre>"))
            assertFalse(article.contains("bad()"))
        } finally {
            file.delete()
        }
    }
}
