package ai.zcode.remote.ui.main

import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Link
import org.commonmark.node.Text
import org.commonmark.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateNotesLinksTest {
    private fun checkNotes(source: String, expectedText: String, vararg expectedLinks: String) {
        val root = Parser.builder().build().parse(source)
        root.accept(UpdateNotesLinks)
        val text = StringBuilder()
        val links = mutableListOf<String>()
        root.accept(object : AbstractVisitor() {
            override fun visit(node: Text) { text.append(node.literal) }
            override fun visit(node: Link) {
                links.add(node.destination)
                super.visit(node)
            }
        })
        assertEquals(expectedText, text.toString())
        assertEquals(expectedLinks.toList(), links)
    }

    @Test fun keepsStandardLinksAndCollapsesOnlyMatchingWrappers() {
        val url = "https://example.org/a_(b)?x=1&y=2"
        checkNotes(
            "感谢 [[**作者**]($url)]($url)，见 [说明]($url \"标题\") 和 [记录][ref]。\n\n[ref]: $url",
            "感谢 作者，见 说明 和 记录。", url, url, url
        )
        checkNotes("[[作者]($url)](https://other.org)", "[作者](https://other.org)", url)
    }

    @Test fun recoversEscapedWebLinksButLeavesCodeAndOtherSchemesAlone() {
        checkNotes(
            """[甲]\(http\://a.org)和[乙]\(https\://b.org\)，[文件]\(file\:///a)""",
            "甲和乙，[文件](file:///a)", "http://a.org", "https://b.org"
        )
        checkNotes("`[例]\\(https\\://example.org)`\n\n```md\n[[例](https://a.org)](https://a.org)\n```", "")
    }
}
