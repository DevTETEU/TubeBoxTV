package com.tubebox.tv.data

import java.text.Normalizer

/**
 * Safety filter used when Kids Mode (Modo Infantil) is enabled.
 * Blocks inappropriate, violent, horror, explicit, political, or adult-oriented content.
 */
object KidsContentFilter {

    private val BLOCKED_KEYWORDS = listOf(
        "+18", "18+", "proibido", "proibida", "proibidao", "putaria", "sexo", "sexual",
        "porn", "hentai", "onlyfans", "nsfw", "erotico", "sensual", "strip",
        "terror", "assustador", "assustadora", "creepy", "creepypasta", "gore", "sangue",
        "assassinato", "assassino", "homicidio", "crime", "true crime", "morte", "morto",
        "cadaver", "droga", "maconha", "cocaina", "crack", "trafico",
        "funk pesadao", "funk proibido", "baile funk", "explicit", "explicito",
        "palavrao", "bebeado", "bebado", "cachaca", "cerveja", "vodka", "whisky",
        "aposta", "tigrinho", "cassino", "bet ", "roleta", "tiroteio", "guerra",
        "suicidio", "diabo", "demonio", "invocacao", "macabro", "exorcismo",
        "satanas", "ocultismo", "politica", "eleicao", "congresso", "senado",
        "bolsonaro", "lula", "impeachment", "cpi ", "lavajato", "escandalo",
        "favela", "faccao", "arma ", "armas", "fuzil", "pistola", "briga de rua"
    )

    fun isSafe(title: String, uploader: String = ""): Boolean {
        val normalized = normalize("$title $uploader")
        if (normalized.isBlank()) return true
        return BLOCKED_KEYWORDS.none { normalized.contains(it) }
    }

    fun isSafeItem(item: VideoItem): Boolean {
        if (!LanguageFilter.isPortugueseCompatible(item.title, item.uploader)) return false
        return isSafe(item.title, item.uploader)
    }

    fun isSafeSearchQuery(query: String): Boolean {
        val normalized = normalize(query)
        return BLOCKED_KEYWORDS.none { normalized.contains(it) }
    }

    fun filterItems(items: List<VideoItem>): List<VideoItem> {
        return items.filter { isSafe(it.title, it.uploader) }
    }

    private fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }
}
