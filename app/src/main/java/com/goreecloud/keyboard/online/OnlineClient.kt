package com.goreecloud.keyboard.online

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import org.json.JSONArray
import org.json.JSONObject

/** A reason that can be shown as it is. It never holds an address, a key or what was asked. */
internal class OnlineProblem(message: String) : Exception(message)

/**
 * Keyboard's only way to the internet. It asks one address per call, always encrypted, follows no detour to another address,
 * reads a limited amount and logs nothing. Never call it on the main thread, and only after [OnlineRules] allowed it.
 */
internal class OnlineClient {
    @Volatile private var live: HttpsURLConnection? = null
    @Volatile private var stopped = false
    fun stop() { stopped = true; runCatching { live?.disconnect() } }

    private fun <T> call(address: String, secret: String?, body: ByteArray?, wait: Int, accept: String, read: (InputStream) -> T): T {
        val url = URL(address)
        if (url.protocol != "https") throw OnlineProblem("Only encrypted addresses are used.")
        try {
            val link = url.openConnection() as HttpsURLConnection
            live = link
            if (stopped) throw OnlineProblem("Stopped.")
            link.instanceFollowRedirects = false
            link.useCaches = false
            link.connectTimeout = 10_000
            link.readTimeout = wait
            link.setRequestProperty("Accept", accept)
            link.setRequestProperty("User-Agent", "GoreeCloud-Keyboard")
            if (secret != null) link.setRequestProperty("Authorization", "Bearer $secret")
            if (body != null) {
                link.requestMethod = "POST"
                link.doOutput = true
                link.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                link.setFixedLengthStreamingMode(body.size)
                link.outputStream.use { it.write(body) }
            }
            when (val code = link.responseCode) {
                HttpURLConnection.HTTP_OK -> return link.inputStream.use(read)
                401, 403 -> throw OnlineProblem(if (secret == null) "The page did not answer." else "The key or token was refused. Check it in settings.")
                402 -> throw OnlineProblem("OpenRouter says that there is no credit left.")
                404 -> throw OnlineProblem(if (secret == null) "Nothing was found." else "That address or model does not exist.")
                408, 429, 502, 503, 504 -> throw OnlineProblem("It is busy right now. Try again in a moment.")
                in 300..399 -> throw OnlineProblem("The address leads somewhere else, so it was not used.")
                else -> throw OnlineProblem("It did not work (answer $code).")
            }
        } catch (e: OnlineProblem) { throw e
        } catch (e: SSLException) { throw OnlineProblem("The connection is not safe, so nothing was sent.")
        } catch (e: UnknownHostException) { throw OnlineProblem("No connection, or the address does not exist.")
        } catch (e: SocketTimeoutException) { throw OnlineProblem("No answer came in time.")
        } catch (e: IOException) { throw OnlineProblem(if (stopped) "Stopped." else "The connection was lost.")
        } catch (e: org.json.JSONException) { throw OnlineProblem("The answer could not be read.")
        } finally { runCatching { live?.disconnect() }; live = null }
    }

    private fun bounded(input: InputStream, most: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val part = ByteArray(16_384)
        while (true) {
            val n = input.read(part)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > most) throw OnlineProblem("The answer is too large.")
            out.write(part, 0, n)
        }
    }

    private fun root(access: OnlineAccess) = if (access.use == Answerer.SERVER) access.server else OnlineRules.OPENROUTER
    private fun secret(access: OnlineAccess) = if (access.use == Answerer.SERVER) access.token else access.key

    /** Checks the address and the key without asking a question. OpenRouter charges nothing for this. */
    fun test(access: OnlineAccess): String = call(root(access) + "/v1/key", secret(access), null, 15_000, "application/json") { input ->
        val data = JSONObject(bounded(input, 64_000).toString(Charsets.UTF_8)).optJSONObject("data") ?: throw OnlineProblem("This address is not an AI server.")
        if (access.use == Answerer.SERVER && data.optString("service") != "goreecloud-ai") throw OnlineProblem("This address is not a GoreeCloud AI server.")
        "It works."
    }

    /** Asks one question. [part] gets the answer so far while it arrives. */
    fun ask(access: OnlineAccess, order: String, text: String, part: (String) -> Unit): String {
        val request = JSONObject().put("stream", true).put("max_tokens", 2_000).put("messages", JSONArray()
            .put(JSONObject().put("role", "system").put("content", order))
            .put(JSONObject().put("role", "user").put("content", OnlineRules.question(text))))
        val model = access.model.ifEmpty { if (access.use == Answerer.OPENROUTER) OnlineRules.OPENROUTER_MODEL else "" }
        if (model.isNotEmpty()) request.put("model", model)
        return call(root(access) + "/v1/chat/completions", secret(access), request.toString().toByteArray(), 90_000, "text/event-stream") { input ->
            val answer = StringBuilder()
            var size = 0
            var done = false
            input.bufferedReader(Charsets.UTF_8).use { lines ->
                while (!done) {
                    val line = lines.readLine() ?: break
                    size += line.length
                    if (size > 1_000_000) throw OnlineProblem("The answer is too large.")
                    if (!line.startsWith("data:")) continue
                    val data = line.substring(5).trim()
                    if (data == "[DONE]") { done = true; continue }
                    val item = JSONObject(data)
                    if (item.has("error")) throw OnlineProblem("The answer stopped in the middle. Try again.")
                    val choice = item.optJSONArray("choices")?.optJSONObject(0) ?: continue
                    val piece = choice.optJSONObject("delta")?.let { if (it.isNull("content")) "" else it.optString("content") }.orEmpty()
                    if (piece.isNotEmpty()) { answer.append(piece); part(answer.toString()) }
                }
            }
            // Half an answer is never offered as a whole one.
            if (!done) throw OnlineProblem("The answer stopped in the middle. Try again.")
            OnlineRules.clean(answer.toString()).ifEmpty { throw OnlineProblem("The answer was empty. Try again.") }
        }
    }

    /** What an English word means, from Wiktionary. Only the word itself is sent. */
    fun meaning(word: String): String = call(OnlineRules.WIKTIONARY + "/api/rest_v1/page/definition/" + java.net.URLEncoder.encode(word, "UTF-8"), null, null, 15_000, "application/json") { input ->
        val uses = JSONObject(bounded(input, 600_000).toString(Charsets.UTF_8)).optJSONArray("en") ?: throw OnlineProblem("Nothing was found.")
        val lines = ArrayList<String>()
        for (i in 0 until minOf(uses.length(), 4)) {
            val use = uses.getJSONObject(i)
            val all = use.optJSONArray("definitions") ?: continue
            val texts = (0 until all.length()).map { OnlineRules.plain(all.getJSONObject(it).optString("definition")) }.filter { it.isNotEmpty() }.take(2)
            if (texts.isNotEmpty()) lines += use.optString("partOfSpeech") + ": " + texts.joinToString(" • ")
        }
        lines.joinToString("\n").take(1_200).ifEmpty { throw OnlineProblem("Nothing was found.") }
    }

    fun download(address: String, most: Int): ByteArray = call(address, null, null, 30_000, "*/*") { bounded(it, most) }
}
