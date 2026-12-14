package cn.funthrive.gravbit.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ArchiveSearchResultTest {
    @Test
    fun searchSiteIconSurvivesLocalAndHistoryArchives() {
        val siteIcon = "https://assets.example.com/icons/site.png"
        val session = requireNotNull(Archive.fromJson(
            """
            {"id":"search","messages":[{"id":1,"role":"ASSISTANT","fragments":[
              {"type":"TOOL_SEARCH","results":[
                {"url":"https://example.com/new","title":"New","site_icon":"$siteIcon"},
                {"url":"https://example.com/old","title":"Old"}
              ]}
            ]}]}
            """.trimIndent(),
        ))

        val decoded = listOf(
            session,
            requireNotNull(Archive.fromJson(Archive.toJson(session, localState = true), localState = true)),
            requireNotNull(Archive.fromJson(HistoryArchive.sessionToArchiveJson(session))),
        )
        for (archived in decoded) {
            val results = archived.messages.single().fragments.filterIsInstance<Fragment.ToolSearch>().single().results
            assertEquals(listOf(siteIcon, null), results.map { it.siteIcon })
        }
    }
}
