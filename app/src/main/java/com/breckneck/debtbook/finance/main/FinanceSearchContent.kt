package com.breckneck.debtbook.finance.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun SearchWords(words: List<String>, modifier: Modifier = Modifier, onClick: (String) -> Unit) {
    val colors = bubbleColors()
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        words.forEach { word ->
            BubbleButton(
                onClick = { onClick(word) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.mint, contentColor = colors.onMint),
            ) {
                Text(word, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun HighlightedComment(comment: String, query: String) {
    val colors = bubbleColors()
    val text = remember(comment, query, colors) {
        val term = query.foldYo()
        val source = comment.foldYo()
        val mark = SpanStyle(background = colors.selectedTab, color = colors.onSelectedTab, fontWeight = FontWeight.Bold)
        buildAnnotatedString {
            append(comment)
            var offset = source.indexOf(term, ignoreCase = true)
            while (offset >= 0 && term.isNotEmpty()) {
                val end = offset + term.length
                addStyle(mark, offset, end)
                offset = source.indexOf(term, startIndex = end, ignoreCase = true)
            }
        }
    }
    Text(text, fontWeight = FontWeight.Medium)
}
