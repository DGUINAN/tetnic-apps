package io.vogsphere.tetnic.wallet.wallet

import org.json.JSONObject

/**
 * Jag chat (plan §3, 2026-12-06). A chat screen calling /helper/message.json with the phone's admin session;
 * render text/QUESTION/CHOICES; ignore page FILL/POINT directives on the phone.
 *
 * The phone ignores FILL/POINT directives — those are for the web portal, not the phone.
 */
object JagChat {

    /** A parsed Jag reply. */
    data class Reply(
        val text: String,
        val question: String?,
        val choices: List<String>,
        val ignoredDirectives: List<String>,
    )

    /** Parse a /helper/message.json response. */
    fun parseReply(json: String): Reply {
        val obj = JSONObject(json)
        val text = obj.optString("text", "")
        val question = obj.optString("question", null)
        val choices = mutableListOf<String>()
        val choicesArr = obj.optJSONArray("choices")
        if (choicesArr != null) {
            for (i in 0 until choicesArr.length()) {
                choices.add(choicesArr.getString(i))
            }
        }
        val ignoredDirectives = mutableListOf<String>()
        val actionsArr = obj.optJSONArray("actions")
        if (actionsArr != null) {
            for (i in 0 until actionsArr.length()) {
                val action = actionsArr.getJSONObject(i)
                val type = action.optString("type", "")
                // Phone ignores FILL/POINT directives — those are for the web portal
                if (type == "fill" || type == "point") {
                    ignoredDirectives.add(type)
                }
            }
        }
        return Reply(text, question, choices, ignoredDirectives)
    }

    /** POST /helper/message.json body. */
    fun requestBody(message: String, page: String? = null): JSONObject =
        JSONObject().apply {
            put("message", message)
            if (page != null) put("page", page)
        }
}
