package com.smartisan.music.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** 专辑页网格视图必须与列表视图使用同一排序口径（首字母 A→Z，'#' 置尾）。 */
class SectionLetterSortTest {
    @Test
    fun gridOrderMatchesListOrder() {
        val albums = listOf("Zebra", "Banana", "123 合集", "Apple", "apple2")
        val gridOrder = sortSectionLetterItems(albums) { it }
        val listOrder =
            buildSectionLetterRows(albums) { it }
                .filterIsInstance<SectionLetterRow.Item<String>>()
                .map { it.value }
        assertEquals(listOrder, gridOrder)
        assertEquals(listOf("Apple", "apple2", "Banana", "Zebra", "123 合集"), gridOrder)
    }
}
