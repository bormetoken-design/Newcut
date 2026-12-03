package com.newcut.editor.mcp

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Runtime status and configuration of the built-in MCP server.
 */
data class McpServerUiState(
    val isRunning: Boolean = false,
    val port: Int = DEFAULT_PORT,
    val allowLan: Boolean = false,
    val authToken: String = "",
    val lastClientAction: String = "Idle — waiting for AI connection later"
) {
    val endpointUrl: String
        get() {
            val host = if (allowLan) "0.0.0.0" else "127.0.0.1"
            return "http://$host:$port/mcp"
        }

    companion object {
        const val DEFAULT_PORT = 8765
    }
}

@Serializable
data class JsonRpcRequest(
    val jsonrpc: String = "2.0",
    val id: JsonElement? = null,
    val method: String,
    val params: JsonObject? = null
)

@Serializable
data class JsonRpcError(
    val code: Int,
    val message: String,
    val data: JsonElement? = null
)

@Serializable
data class JsonRpcResponse(
    val jsonrpc: String = "2.0",
    val id: JsonElement? = null,
    val result: JsonElement? = null,
    val error: JsonRpcError? = null
)

data class McpToolSpec(
    val name: String,
    val description: String,
    val inputSchema: JsonObject
)
