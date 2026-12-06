package dev.koshkavach.app

import io.smallrye.common.annotation.NonBlocking
import jakarta.inject.Singleton
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.core.HttpHeaders
import jakarta.ws.rs.core.Response

@Path("/")
@Singleton
class WebResource {
    private val assets = mapOf(
        "index.html" to load("web/index.html", "text/html; charset=utf-8"),
        "styles.css" to load("web/styles.css", "text/css; charset=utf-8"),
        "app.js" to load("web/app.js", "application/javascript; charset=utf-8")
    )

    @GET
    @NonBlocking
    fun index(): Response = asset("index.html")

    @GET
    @Path("/index.html")
    @NonBlocking
    fun indexHtml(): Response = asset("index.html")

    @GET
    @Path("/styles.css")
    @NonBlocking
    fun styles(): Response = asset("styles.css")

    @GET
    @Path("/app.js")
    @NonBlocking
    fun appJs(): Response = asset("app.js")

    private fun asset(name: String): Response {
        val item = assets[name] ?: return Response.status(Response.Status.NOT_FOUND).build()
        return Response.ok(item.bytes, item.contentType)
            .header(HttpHeaders.CACHE_CONTROL, "no-cache")
            .build()
    }

    private fun load(path: String, contentType: String): Asset {
        val bytes = Thread.currentThread().contextClassLoader.getResourceAsStream(path)?.use { it.readAllBytes() }
            ?: error("missing web resource: $path")
        return Asset(bytes, contentType)
    }

    private class Asset(val bytes: ByteArray, val contentType: String)
}
