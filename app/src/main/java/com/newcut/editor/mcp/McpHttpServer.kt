package com.newcut.editor.mcp

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.header
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

/**
 * Lightweight Ktor CIO HTTP server exposing Newcut's MCP JSON-RPC endpoint on localhost (or LAN).
 */
class McpHttpServer(
    private val toolsHandler: NewcutMcpTools
) {
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun start(port: Int, allowLan: Boolean, authToken: String) {
        stop()
        val host = if (allowLan) "0.0.0.0" else "127.0.0.1"
        server = embeddedServer(CIO, host = host, port = port) {
            install(ContentNegotiation) {
                json(json)
            }
            routing {
                get("/health") {
                    call.respondText(
                        """{"app":"Newcut","mcpVersion":"2024-11-05","status":"ok"}""",
                        ContentType.Application.Json
                    )
                }

                post("/mcp") {
                    val authHeader = call.request.header(HttpHeaders.Authorization)
                    if (authHeader != "Bearer $authToken") {
                        call.respond(
                            HttpStatusCode.Unauthorized,
                            JsonRpcResponse(
                                id = null,
                                error = JsonRpcError(-32001, "Unauthorized: invalid or missing Bearer token")
                            )
                        )
                        return@post
                    }

                    val body = call.receiveText()
                    val request = runCatching { json.decodeFromString<JsonRpcRequest>(body) }.getOrElse { err ->
                        call.respond(
                            HttpStatusCode.BadRequest,
                            JsonRpcResponse(
                                id = null,
                                error = JsonRpcError(-32700, "Parse error: ${err.message}")
                            )
                        )
                        return@post
                    }

                    val response = toolsHandler.handleRequest(request)
                    if (request.id == null) {
                        call.respond(HttpStatusCode.Accepted)
                    } else {
                        call.respondText(
                            json.encodeToString(response),
                            ContentType.Application.Json,
                            HttpStatusCode.OK
                        )
                    }
                }
            }
        }.start(wait = false)
    }

    @Synchronized
    fun stop() {
        server?.stop(500L, 1500L, TimeUnit.MILLISECONDS)
        server = null
    }
}
