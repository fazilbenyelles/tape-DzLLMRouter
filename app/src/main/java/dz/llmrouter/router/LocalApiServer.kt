package dz.llmrouter.router

import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject

class LocalApiServer(
    port: Int = 3001,
    private val engine: FailoverEngine
) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        return when (session.uri) {
            "/v1/models" -> newFixedLengthResponse(
                Response.Status.OK,
                "application/json",
                """{"object":"list","data":[{"id":"auto","object":"model"}]}"""
            )
            "/v1/chat/completions" -> {
                val files = HashMap<String, String>()
                session.parseBody(files)
                val body = files["postData"] ?: return newFixedLengthResponse(
                    Response.Status.BAD_REQUEST, "application/json", """{"error":"empty body"}"""
                )
                val json = JSONObject(body)
                val arr = json.getJSONArray("messages")
                val messages = (0 until arr.length()).map {
                    val m = arr.getJSONObject(it)
                    m.getString("role") to m.getString("content")
                }
                val res = engine.ask(messages)
                if (res.error != null) {
                    newFixedLengthResponse(
                        Response.Status.INTERNAL_ERROR, "application/json",
                        """{"error":"${res.error}"}"""
                    )
                } else {
                    val out = JSONObject().apply {
                        put("object", "chat.completion")
                        put("model", res.model)
                        put("choices", org.json.JSONArray().put(JSONObject().apply {
                            put("index", 0)
                            put("message", JSONObject().apply {
                                put("role", "assistant")
                                put("content", res.answer)
                            })
                            put("finish_reason", "stop")
                        }))
                    }
                    newFixedLengthResponse(Response.Status.OK, "application/json", out.toString())
                }
            }
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
        }
    }
}
