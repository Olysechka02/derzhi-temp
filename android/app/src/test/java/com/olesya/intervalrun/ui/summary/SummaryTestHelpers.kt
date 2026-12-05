package com.olesya.intervalrun.ui.summary

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode

/** Раскрывает «Подробнее» на итоге со списком [listTag] (LazyColumn). */
fun ComposeContentTestRule.openMore(listTag: String) {
    onNodeWithTag(listTag).performScrollToNode(hasTestTag(SUMMARY_MORE_TAG))
    onNodeWithTag(SUMMARY_MORE_TAG).performClick()
}

/** Раскрывает «Подробнее» на итоге с обычной прокруткой (степпер). */
fun ComposeContentTestRule.openMore() {
    onNodeWithTag(SUMMARY_MORE_TAG).performScrollTo().performClick()
}
