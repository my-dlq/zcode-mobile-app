package ai.zcode.remote.ui.main

import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Image
import org.commonmark.node.Link
import org.commonmark.node.Text
import java.net.URI

/** 在 Markdown 解析后兼容从富文本复制的链接，代码块和行内代码保持原样。 */
internal object UpdateNotesLinks : AbstractVisitor() {
    private val escapedLink = Regex(
        """(?<!!)\[([^\[\]\r\n]+)]\((https?://[^\s()<>]+)\)""", RegexOption.IGNORE_CASE
    )

    override fun visit(link: Link) {
        // v0.3.7 的发布正文含 [[标题](地址)](地址)，解析器会把外层括号和地址留在相邻文本中。
        val before = link.previous as? Text ?: return
        val after = link.next as? Text ?: return
        if (!before.literal.endsWith('[') || !after.literal.startsWith("](")) return

        val url = link.destination
        val suffix = if (after.literal.startsWith("]($url)")) {
            "]($url)"
        } else {
            // GitHub 可能只对内层的中文锚点做百分号编码。路径、查询参数和实际跳转地址不变。
            val fragment = runCatching { URI(url).fragment }.getOrNull() ?: return
            "](${url.substringBefore('#')}#$fragment)"
        }
        if (!after.literal.startsWith(suffix)) return
        before.literal = before.literal.dropLast(1)
        after.literal = after.literal.drop(suffix.length)
    }

    override fun visit(image: Image) = Unit

    override fun visit(text: Text) {
        // [标题]\(https\://地址) 经 CommonMark 解除转义后仍是普通文本，只补认其中的网页链接。
        val value = text.literal
        if ("](" !in value) return
        var start = 0
        for (match in escapedLink.findAll(value)) {
            if (match.range.first > start) text.insertBefore(Text(value.substring(start, match.range.first)))
            val (label, url) = match.destructured
            text.insertBefore(Link(url, null).apply { appendChild(Text(label)) })
            start = match.range.last + 1
        }
        if (start > 0) text.literal = value.substring(start)
    }
}
