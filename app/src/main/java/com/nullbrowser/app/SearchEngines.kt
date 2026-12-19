package com.nullbrowser.app

data class SearchEngine(val id: String, val name: String, val searchUrl: String)

object SearchEngines {
    const val DEFAULT_ID = "ddg"

    val ALL = listOf(
        SearchEngine("ddg", "DuckDuckGo", "https://duckduckgo.com/?q=%s"),
        SearchEngine("google", "Google", "https://www.google.com/search?q=%s"),
        SearchEngine("bing", "Bing", "https://www.bing.com/search?q=%s"),
        SearchEngine("brave", "Brave Search", "https://search.brave.com/search?q=%s"),
        SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s"),
        SearchEngine("qwant", "Qwant", "https://www.qwant.com/?q=%s"),
        SearchEngine("ecosia", "Ecosia", "https://www.ecosia.org/search?q=%s"),
        SearchEngine("yahoo", "Yahoo", "https://search.yahoo.com/search?p=%s"),
        SearchEngine("searx", "SearXNG", "https://searx.be/search?q=%s"),
        SearchEngine("perplexity", "Perplexity", "https://www.perplexity.ai/search?q=%s"),
    )

    fun byId(id: String): SearchEngine = ALL.firstOrNull { it.id == id } ?: ALL.first()

    fun nameOf(id: String): String = byId(id).name
}
