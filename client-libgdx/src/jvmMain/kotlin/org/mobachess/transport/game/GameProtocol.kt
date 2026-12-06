package org.mobachess.transport.game

import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import com.badlogic.gdx.utils.JsonWriter
import java.io.StringWriter
import java.util.UUID

data class GameServerMessage(val type: String, val requestId: String?, val matchId: String?, val version: Long?, val payload: JsonValue)
object GameProtocol {
    fun decode(text: String): GameServerMessage {
        val json = JsonReader().parse(text)
        require(json.getInt("protocol_version") == 1) { "Unsupported protocol version" }
        return GameServerMessage(json.getString("type"), json.getString("request_id", null),
            json.getString("match_id", null), json.get("state_version")?.takeUnless { it.isNull }?.asLong(), json.get("payload"))
    }
    fun encode(type: String, requestId: String = UUID.randomUUID().toString(), matchId: String? = null,
               expectedVersion: Long? = null, payload: Map<String, Any> = emptyMap()): String {
        val output = StringWriter()
        val writer = JsonWriter(output).apply { setOutputType(JsonWriter.OutputType.json) }
        fun writeValue(value: Any) {
            if (value is Map<*, *>) {
                writer.`object`()
                value.forEach { (key, item) -> writer.name(key.toString()); writeValue(requireNotNull(item)) }
                writer.pop()
            } else writer.value(value)
        }
        writer.`object`().set("protocol_version", 1).set("type", type).set("request_id", requestId)
        matchId?.let { writer.set("match_id", it) }
        expectedVersion?.let { writer.set("expected_version", it) }
        writer.name("payload"); writeValue(payload); writer.pop(); writer.close()
        return output.toString()
    }
}
